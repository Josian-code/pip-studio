// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick, provide, reactive, ref } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { creativePreparationContentTypes, useCreativeWorkspaceStore } from "./creative-workspace.store";
import type { PublishCapabilityDetail } from "@/features/publish";
import { useCreativeInputRuntime } from "./useCreativeInputRuntime";
import type { AccountProfileSnapshot } from "@/features/account";
import type { CreativeBriefSnapshot } from "../api/creative-brief.api";

const mocks = vi.hoisted(() => ({
  route: { query: { launchAccountId: "12" } as Record<string, string> },
  pageAccounts: vi.fn(),
  pagePlatforms: vi.fn(),
  identity: vi.fn(),
  profile: vi.fn(),
  capability: vi.fn(),
  saveProfile: vi.fn(),
  canvases: vi.fn(),
  expansion: vi.fn(),
  beforePrepare: vi.fn(),
  subscriptions: vi.fn(),
  hotspots: vi.fn(),
  filters: vi.fn(),
  recommendSubscriptions: vi.fn(),
  recommendHotspots: vi.fn(),
}));

vi.mock("vue-router", () => ({ useRoute: () => mocks.route }));
vi.mock("@vueuse/core", () => ({
  useTimeoutPoll: () => ({ pause: vi.fn(), resume: vi.fn() }),
}));
vi.mock("@/features/account", () => ({
  pagePlatformAccounts: mocks.pageAccounts,
  pageWorkspacePlatforms: mocks.pagePlatforms,
  getPlatformAccountIdentity: mocks.identity,
  getAccountProfileSnapshot: mocks.profile,
  saveAccountProfile: mocks.saveProfile,
}));
vi.mock("@/features/publish", () => ({ getPublishCapability: mocks.capability }));
vi.mock("@/features/material", () => ({ uploadCreationFile: vi.fn() }));
vi.mock("../api/creative-brief.api", () => ({ getCreativeImageCanvases: mocks.canvases }));
vi.mock("@/features/inspiration", async () => {
  const { ref: makeRef } = await import("vue");
  return {
    listCreationSubscriptions: mocks.subscriptions,
    listCreationHotspots: mocks.hotspots,
    getHotspotFilters: mocks.filters,
    recommendCreationSubscriptions: mocks.recommendSubscriptions,
    recommendCreationHotspots: mocks.recommendHotspots,
    useSubscriptionExpansionRuntime: (context: unknown) => {
      mocks.expansion(context);
      return { candidate: makeRef(null), snapshot: makeRef(null), requestId: makeRef("") };
    },
  };
});
vi.mock("@/shared/lib/notification", () => ({
  appMessage: { error: vi.fn(), success: vi.fn(), info: vi.fn(), warning: vi.fn() },
}));

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => {
    resolve = done;
  });
  return { promise, resolve };
}

describe("creation launch account preselection", () => {
  let host: HTMLDivElement;
  let app: ReturnType<typeof createApp>;
  let pinia: ReturnType<typeof createPinia>;
  let store: ReturnType<typeof useCreativeWorkspaceStore>;
  let runtime: ReturnType<typeof useCreativeInputRuntime>;
  let identityKey: string;
  let workspaceId = ref("1");
  let permissions: string[];

  beforeEach(() => {
    vi.clearAllMocks();
    mocks.route.query = reactive({ launchAccountId: "12" });
    mocks.pagePlatforms.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.pageAccounts.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.canvases.mockResolvedValue({ options: [{ widthPx: 1024, heightPx: 1024 }] });
    mocks.subscriptions.mockResolvedValue({ items: [], hasMore: false });
    mocks.hotspots.mockResolvedValue({ items: [], hasMore: false, nextOffset: 0 });
    mocks.filters.mockResolvedValue({ channels: [{ key: "weibo", name: "微博热搜" }], industries: [{ key: "tech", name: "科技" }] });
    pinia = createPinia();
    setActivePinia(pinia);
    store = useCreativeWorkspaceStore();
    identityKey = "1:user";
    workspaceId = ref("1");
    permissions = ["content.write", "account.manage"];
    store.changeInput({ creationMode: "social" });
    host = document.createElement("div");
    document.body.append(host);
  });

  afterEach(() => {
    app?.unmount();
    host.remove();
  });

  function mount() {
    const child = defineComponent({
        setup() {
          runtime = useCreativeInputRuntime({
            workspaceId: () => workspaceId.value,
            identity: () => identityKey,
            locked: () => false,
            beforePrepare: mocks.beforePrepare,
          });
          return () => null;
        },
    });
    app = createApp(defineComponent({ setup() {
      provide("shellSession", ref({ authenticated: true, permissions }));
      return () => h(child);
    } }));
    app.use(pinia);
    app.mount(host);
  }

  it("connects both expansion sources to the Brief owner and restores an unselected subscription", () => {
    mount();
    expect(mocks.expansion).toHaveBeenCalledTimes(2);
    for (const [context] of mocks.expansion.mock.calls) expect(context.beforePrepare).toBe(mocks.beforePrepare);
    const subscription = mocks.expansion.mock.calls[0]![0];
    subscription.onRestoreSource("21", "恢复原来源");
    expect(runtime.selectedSubscription.value).toEqual({ itemId: "21", title: "恢复原来源" });
    subscription.onRestoreSource("22", "晚到的其他来源");
    expect(runtime.selectedSubscription.value?.itemId).toBe("21");
  });

  it("defaults to all hotlists without account-matched recommendations", async () => {
    mount();
    runtime.openInspiration();
    await nextTick();
    expect(runtime.inspirationNavigation.value).toEqual({ type: "hotlist", view: "hotlist" });
    expect(runtime.inspirationTab.value).toBe("hotspot");
    expect(mocks.hotspots).toHaveBeenCalledWith(expect.objectContaining({ platformId: undefined, industryKey: "", channelKey: "", offset: 0 }));
    expect(mocks.subscriptions).not.toHaveBeenCalled();
    expect(runtime.hotspotFilters.value.industries).toEqual([{ key: "tech", name: "科技" }]);
    expect(mocks.recommendSubscriptions).not.toHaveBeenCalled();
    expect(mocks.recommendHotspots).not.toHaveBeenCalled();
    await runtime.filterHotspots("industry", "tech");
    await runtime.filterHotspots("channel", "weibo");
    expect(mocks.hotspots).toHaveBeenLastCalledWith(expect.objectContaining({ industryKey: "tech", channelKey: "weibo", offset: 0 }));
    await runtime.navigateInspiration({ type: "article", view: "subscription" });
    workspaceId.value = "2";
    expect(runtime.inspirationNavigation.value).toEqual({ type: "hotlist", view: "hotlist" });
    expect(runtime.inspirationTab.value).toBe("hotspot");
  });

  it("restores an existing subscription direction instead of the hotlist default", () => {
    store.changeInput({ creationMethod: "inspiration" });
    Object.assign(mocks.route.query, {
      subscriptionExpansionWorkspaceId: "1",
      subscriptionExpansionRequestId: "restore-subscription",
      subscriptionExpansionItemId: "9223372036854775807",
    });
    mount();
    store.resetVersion++;
    expect(runtime.inspirationOpen.value).toBe(true);
    expect(runtime.inspirationTab.value).toBe("subscription");
    expect(runtime.selectedSubscription.value?.itemId).toBe("9223372036854775807");
  });

  it("shows initial hotlists even when changing the creation method refreshes platforms", async () => {
    mount();
    await nextTick();
    const hotlists = deferred<{ items: { hotspotItemId: string; title: string; source: string }[]; hasMore: boolean; nextOffset: number }>();
    mocks.hotspots.mockReturnValueOnce(hotlists.promise);
    mocks.pagePlatforms.mockClear();
    runtime.changeMethod("inspiration");
    runtime.openInspiration();
    await nextTick();
    expect(mocks.pagePlatforms).toHaveBeenCalled();
    expect(runtime.inspirationLoading.value).toBe(true);
    hotlists.resolve({ items: [{ hotspotItemId: "21", title: "打开即展示的热点", source: "热榜" }], hasMore: false, nextOffset: 1 });
    await nextTick();
    expect(runtime.hotspots.value.items.map((item) => item.hotspotItemId)).toEqual(["21"]);
    expect(mocks.hotspots).toHaveBeenCalledOnce();
  });

  it("keeps subscription loading independent and discards it after switching workspaces", async () => {
    mount();
    await nextTick();
    const subscriptions = deferred<{ items: { itemId: string; title: string }[]; hasMore: boolean }>();
    mocks.subscriptions.mockReturnValueOnce(subscriptions.promise);
    const pending = runtime.navigateInspiration({ type: "article", view: "subscription" });
    const signal = mocks.subscriptions.mock.calls[0]![1] as AbortSignal;
    await runtime.loadPlatforms();
    expect(signal.aborted).toBe(false);
    expect(runtime.inspirationLoading.value).toBe(true);
    workspaceId.value = "2";
    expect(signal.aborted).toBe(true);
    expect(runtime.inspirationLoading.value).toBe(false);
    subscriptions.resolve({ items: [{ itemId: "21", title: "旧空间订阅" }], hasMore: false });
    await pending;
    expect(runtime.inspiration.value.items).toEqual([]);
  });

  it("filters the real directory by type, subscription channel, and favorite platform", async () => {
    mount();
    await runtime.navigateInspiration({ type: "video", view: "subscription", channelId: "9223372036854775807" });
    expect(mocks.subscriptions).toHaveBeenLastCalledWith(expect.objectContaining({
      workspaceId: "1", inspirationType: "video", channelId: "9223372036854775807", cursorItemId: undefined,
    }), expect.any(AbortSignal));
    await runtime.navigateInspiration({ type: "hotlist", view: "hotlist", platformId: "91" });
    expect(mocks.hotspots).toHaveBeenLastCalledWith(expect.objectContaining({ platformId: "91", channelKey: "", offset: 0 }));
    expect(runtime.inspirationTab.value).toBe("hotspot");
    expect(mocks.recommendSubscriptions).not.toHaveBeenCalled();
    expect(mocks.recommendHotspots).not.toHaveBeenCalled();
  });

  it("ignores a late channel response and appends only unique entries with its original cursor", async () => {
    mount();
    const stale = deferred<{ items: []; hasMore: boolean }>();
    mocks.subscriptions.mockReturnValueOnce(stale.promise).mockResolvedValueOnce({
      items: [{ itemId: "22", title: "频道 B" }], hasMore: true,
      nextCursorItemId: "9223372036854775807", nextCursorFeedTime: "2026-10-26T10:00:00",
    });
    const first = runtime.navigateInspiration({ type: "article", view: "subscription", channelId: "11" });
    await runtime.navigateInspiration({ type: "article", view: "subscription", channelId: "12" });
    stale.resolve({ items: [], hasMore: false });
    await first;
    expect(runtime.inspiration.value.items.map((item) => item.itemId)).toEqual(["22"]);
    mocks.subscriptions.mockResolvedValueOnce({ items: [{ itemId: "22" }, { itemId: "23" }], hasMore: false });
    await runtime.loadInspiration(true);
    expect(mocks.subscriptions).toHaveBeenLastCalledWith(expect.objectContaining({
      channelId: "12", cursorItemId: "9223372036854775807", cursorFeedTime: "2026-10-26T10:00:00",
    }), expect.any(AbortSignal));
    expect(runtime.inspiration.value.items.map((item) => item.itemId)).toEqual(["22", "23"]);
  });

  it("verifies a launch account while the read-only account directory is loading", async () => {
    const directory = deferred<{ records: []; totalCount: number }>();
    mocks.pageAccounts.mockReturnValue(directory.promise);
    mocks.identity.mockResolvedValue({
      id: "12",
      workspaceId: "1",
      identityVersion: 3,
      name: "账号",
      platformKey: "wechat_mp",
      externalAccountId: "public-1",
    });
    mocks.profile.mockResolvedValue({ accountId: "12", workspaceId: "1", identityVersion: 3, profileVersion: 2 });
    mocks.capability.mockResolvedValue({ records: [], directoryBlockers: [], creationForms: [] });
    mount();
    await nextTick();
    expect(runtime.querying.value).toBe(true);

    runtime.openInspiration();
    await runtime.prefillLaunchAccount("12");
    expect(mocks.identity).toHaveBeenCalledWith({ workspaceId: "1", accountId: "12" }, expect.any(AbortSignal));
    expect(mocks.profile).toHaveBeenCalledOnce();
    expect(mocks.capability).toHaveBeenCalledOnce();
    expect(store.input.accountId).toBe("12");
    expect(mocks.recommendHotspots).not.toHaveBeenCalled();
    expect(mocks.recommendSubscriptions).not.toHaveBeenCalled();
    expect(runtime.selectedAccount.value).toMatchObject({ id: "12", name: "账号", platformKey: "wechat_mp" });
    expect(runtime.selectedName.value).toBe("账号");
    expect(runtime.accountSelectionError.value).toBe("");
    await nextTick();
    expect(mocks.identity).toHaveBeenCalledOnce();

    directory.resolve({ records: [], totalCount: 0 });
    await nextTick();
  });

  it("keeps the launch failure visible and lets the same account be retried", async () => {
    mocks.identity.mockRejectedValueOnce(new Error("账号画像暂不可读取"))
      .mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 3,
        name: "重试账号", platformKey: "wechat_mp", externalAccountId: "public-1" });
    mocks.profile.mockResolvedValue(accountProfile());
    mocks.capability.mockResolvedValue({ records: [], directoryBlockers: [], creationForms: [] });
    mount();
    expect(await runtime.prefillLaunchAccount("12")).toBe(false);
    expect(runtime.accountSelectionError.value).toBe("账号画像暂不可读取");
    expect(runtime.selectedAccount.value).toBeNull();
    expect(store.input.accountId).toBeNull();
    expect(runtime.inputBusy.value).toBe("");
    expect(await runtime.prefillLaunchAccount("12")).toBe(true);
    expect(runtime.accountSelectionError.value).toBe("");
    expect(runtime.selectedAccount.value?.name).toBe("重试账号");
    expect(mocks.saveProfile).not.toHaveBeenCalled();
  });

  it("clears the selected identity and ignores a late launch profile across workspaces", async () => {
    const pendingProfile = deferred<AccountProfileSnapshot>();
    mocks.identity.mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 3,
      name: "旧空间账号", platformKey: "wechat_mp", externalAccountId: "public-1" });
    mocks.profile.mockReturnValue(pendingProfile.promise);
    mount();
    const selection = runtime.prefillLaunchAccount("12");
    await nextTick();
    workspaceId.value = "2";
    await nextTick();
    pendingProfile.resolve(accountProfile());
    expect(await selection).toBe(false);
    expect(runtime.selectedAccount.value).toBeNull();
    expect(runtime.accountSelectionError.value).toBe("");
    expect(runtime.inputBusy.value).toBe("");
    expect(store.input.accountId).toBeNull();
    expect(store.profile).toBeNull();
    expect(mocks.capability).not.toHaveBeenCalled();
  });

  it("restores the account directory without changing the saved brief or adopted profile", async () => {
    const adoptedProfile = accountProfile();
    const savedBrief = {
      briefId: "31", workspaceId: "1", version: "2", schemaVersion: 1, status: "incomplete", sourceSnapshotId: null,
      preview: { input: { ...store.input, accountId: "12", contentType: "image", sceneKey: "saved-scene",
        presentationSubtype: "imageGallery", requirements: { audience: "这次的读者" } }, accountProfile: adoptedProfile },
    } as CreativeBriefSnapshot;
    store.acceptBrief(savedBrief);
    const savedInput = JSON.stringify(store.input);
    mocks.identity.mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 4,
      name: "恢复的账号", platformKey: "wechat_mp", externalAccountId: "public-1" });
    const directory = { records: [], directoryBlockers: [], creationForms: [
      { contentType: "article", productionImplemented: true, canCreate: true, blockedReasons: [] },
    ] };
    mocks.capability.mockResolvedValue(directory);
    mount();
    await vi.waitFor(() => expect(runtime.capability.value).toEqual(directory));
    expect(runtime.platformKey.value).toBe("wechat_mp");
    expect(runtime.selectedName.value).toBe("恢复的账号");
    expect(JSON.stringify(store.input)).toBe(savedInput);
    expect(store.inputDirty).toBe(false);
    expect(store.profile).toEqual(adoptedProfile);
    expect(mocks.profile).not.toHaveBeenCalled();
    expect(mocks.saveProfile).not.toHaveBeenCalled();
    runtime.changeContentType("article");
    expect(store.input.contentType).toBe("article");
  });

  it("ignores restored capability responses from the previous workspace", async () => {
    const previousCapability = deferred<unknown>();
    const currentCapability = { records: [], directoryBlockers: [], creationForms: [] };
    mocks.identity.mockImplementation(({ workspaceId: currentWorkspace, accountId }) => Promise.resolve({
      id: accountId, workspaceId: currentWorkspace, identityVersion: 3,
      name: accountId === "12" ? "旧账号" : "新账号", platformKey: accountId === "12" ? "wechat_mp" : "douyin",
      externalAccountId: "public-1",
    }));
    mocks.capability.mockImplementation(({ accountId }) => accountId === "12"
      ? previousCapability.promise : Promise.resolve(currentCapability));
    store.changeInput({ accountId: "12" });
    mount();
    await vi.waitFor(() => expect(mocks.capability).toHaveBeenCalledOnce());
    workspaceId.value = "2";
    store.changeInput({ accountId: "13" });
    await vi.waitFor(() => expect(runtime.capability.value).toEqual(currentCapability));
    previousCapability.resolve({ records: [], directoryBlockers: [], creationForms: [
      { contentType: "article", productionImplemented: true, canCreate: true, blockedReasons: [] },
    ] });
    await nextTick();
    expect(runtime.selectedAccount.value).toMatchObject({ id: "13", workspaceId: "2", name: "新账号" });
    expect(runtime.platformKey.value).toBe("douyin");
    expect(runtime.capability.value).toEqual(currentCapability);
    expect(store.input.accountId).toBe("13");
    expect(mocks.profile).not.toHaveBeenCalled();
  });

  it("switches platform immediately and clears the previous account context", async () => {
    mocks.pageAccounts.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.pagePlatforms.mockResolvedValue({ records: [{
      platformKey: "wechat_mp", name: "微信公众号", catalogAvailable: true, status: "active",
      accountCount: 1, allowAddAccount: true, allowPrepare: true, allowSubmit: true,
    }], totalCount: 1 });
    const previousProfile = accountProfile();
    store.changeInput({ creationMode: "social", accountId: "12", sceneKey: "wechat_mp.article",
      presentationSubtype: "article" });
    store.profile = previousProfile;
    mount();
    await runtime.loadPlatforms();

    await runtime.choosePlatform({ key: "wechat-official" });
    expect(runtime.platformKey.value).toBe("wechat_mp");
    expect(runtime.accountLoading.value).toBe(false);
    expect(store.input.accountId).toBeNull();
    expect(store.input.sceneKey).toBeNull();
    expect(store.profile).toBeNull();
    expect(runtime.selectedAccount.value).toBeNull();
    expect(mocks.pageAccounts).toHaveBeenLastCalledWith({
      workspaceId: "1", platformKey: "wechat_mp", page: 1, size: 20, query: "",
    }, expect.any(AbortSignal));
  });

  it("loads the complete platform catalog for the creation picker", async () => {
    mocks.pagePlatforms.mockResolvedValue({
      records: [{
        platformKey: "wechat_mp", name: "微信公众号", catalogAvailable: true, status: "active",
        accountCount: 1, allowAddAccount: true, allowPrepare: true, allowSubmit: true,
      }],
      totalCount: 1,
    });
    mount();
    await runtime.loadPlatforms();
    expect(mocks.pagePlatforms).toHaveBeenLastCalledWith({
      workspaceId: "1", page: 1, size: 100, onlyMine: false, query: "",
    }, expect.any(AbortSignal));
  });

  it("keeps current factors when browsing another platform or when the new account fails to load", async () => {
    mocks.route.query = reactive({});
    mocks.identity.mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 3, name: "原账号", platformKey: "wechat_mp" });
    mocks.profile.mockResolvedValue(accountProfile());
    mocks.capability.mockResolvedValue({ records: [], directoryBlockers: [], creationForms: [
      { contentType: "article", productionImplemented: true, canCreate: true, blockedReasons: [] },
    ] });
    mount();
    await runtime.chooseAccount({ id: "12", platformKey: "wechat_mp", platformName: "微信", externalIdentityHint: "" });
    store.changeInput({ contentType: "article", intent: "给初学者的指南", requirements: { audience: "大学生", tone: "" },
      sources: [{ kind: "link", url: "https://example.com/article" }] });
    const original = JSON.parse(JSON.stringify(store.input));
    const profile = JSON.parse(JSON.stringify(store.profile));
    await runtime.choosePlatform("douyin", true);
    expect(store.input).toEqual(original);
    expect(store.profile).toEqual(profile);
    mocks.identity.mockRejectedValueOnce(new Error("账号已删除"));
    expect(await runtime.chooseAccount({ id: "13", platformKey: "douyin", platformName: "抖音", externalIdentityHint: "" })).toBe(false);
    expect(store.input).toEqual(original);
    expect(store.profile).toEqual(profile);
    expect(runtime.selectedName.value).toBe("原账号");
  });

  it("changes account defaults without carrying over the previous account's wording", async () => {
    mocks.route.query = reactive({});
    mocks.capability.mockResolvedValue({ records: [], directoryBlockers: [], creationForms: [
      { contentType: "article", productionImplemented: true, canCreate: true, blockedReasons: [] },
    ] });
    mocks.identity.mockImplementation(({ accountId }) => Promise.resolve({ id: accountId, workspaceId: "1", identityVersion: 3,
      name: accountId === "12" ? "原账号" : "新账号", platformKey: "wechat_mp" }));
    mocks.profile.mockImplementation(({ accountId }) => Promise.resolve({ ...accountProfile(), accountId }));
    mount();
    await runtime.chooseAccount({ id: "12", platformKey: "wechat_mp", platformName: "微信", externalIdentityHint: "" });
    store.changeInput({ contentType: "article", intent: "临时主题", requirements: { audience: "大学生", tone: "",
      notes: '关注提示文案：关注原账号', requestTranscript: true, mediaPreferences: { text: { structure: "清单" } } } });
    expect(await runtime.chooseAccount({ id: "13", platformKey: "wechat_mp", platformName: "微信", externalIdentityHint: "" })).toBe(true);
    expect(store.input.accountId).toBe("13");
    expect(store.input.intent).toBe("临时主题");
    expect(store.input.requirements).toEqual({ requestTranscript: true });
    expect(store.profile?.accountId).toBe("13");
    expect(runtime.selectedName.value).toBe("新账号");
  });

  it("appends account pages without duplicating cards", async () => {
    mount();
    await runtime.loadPlatforms();
    mocks.pageAccounts.mockResolvedValueOnce({ records: [{ id: "12" }], totalCount: 3 });
    await runtime.loadAccounts(1, "wechat_mp");
    mocks.pageAccounts.mockResolvedValueOnce({ records: [{ id: "12" }, { id: "13" }], totalCount: 3 });
    await runtime.loadAccounts(2, "wechat_mp");
    expect(runtime.accounts.value.map((item) => item.id)).toEqual(["12", "13"]);
    mocks.pageAccounts.mockResolvedValueOnce({ records: [{ id: "14" }], totalCount: 1 });
    await runtime.loadAccounts(1, "wechat_mp");
    expect(runtime.accounts.value.map((item) => item.id)).toEqual(["14"]);
  });

  it("restores image specifications after a temporary switch to article without sending them with article input", async () => {
    store.changeInput({ creationMode: "general", contentType: "image", requirements: {
      widthPx: 1024, heightPx: 1536, imageCount: 4, audience: "读者",
    } });
    mount();
    runtime.changeContentType("article");
    await nextTick();
    expect(store.input.requirements).toEqual({ audience: "读者" });
    runtime.changeRequirement("audience", "新读者");
    runtime.changeContentType("image");
    expect(store.input.requirements).toEqual({ widthPx: 1024, heightPx: 1536, imageCount: 4, audience: "新读者" });
  });

  it("only relaxes known model blockers for preparation, never permissions or unknown blockers", () => {
    const directory = { creationForms: [
      { contentType: "article", productionImplemented: true, canCreate: false,
        blockedReasons: [{ code: "modelConfigurationMissing", message: "未配置" }] },
      { contentType: "image", productionImplemented: true, canCreate: false,
        blockedReasons: [{ code: "permissionMissing", message: "无权限" }] },
      { contentType: "video", productionImplemented: false, canCreate: false,
        blockedReasons: [{ code: "modelConfigurationMissing", message: "未配置" }] },
    ] } as PublishCapabilityDetail;
    expect(creativePreparationContentTypes(directory)).toEqual(["article"]);
    directory.creationForms[0]!.blockedReasons.push({ code: "unknown", message: "其他原因" });
    expect(creativePreparationContentTypes(directory)).toEqual([]);
  });

  it("uses the account platform key when selecting an account outside the platform list", async () => {
    mocks.identity.mockResolvedValue({
      id: "12", workspaceId: "1", identityVersion: 3, name: "账号", platformKey: "wechat_mp",
      externalAccountId: "public-1",
    });
    mocks.profile.mockResolvedValue(accountProfile());
    mocks.capability.mockResolvedValue({ records: [], directoryBlockers: [], creationForms: [] });
    mount();
    await runtime.loadPlatforms();
    await runtime.chooseAccount({ id: "12", platformKey: "wechat_mp", platformName: "微信公众号",
      externalIdentityHint: "***-1" });
    expect(runtime.platformKey.value).toBe("wechat_mp");
    expect(store.input.accountId).toBe("12");
  });
  it("uses an unconnected account profile and actual producer forms without a publishing scene", async () => {
    mocks.identity.mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 3, name: "仅建档的账号",
      platformKey: "douyin", externalAccountId: "", authStatus: "unconfigured", credentialConfigured: false });
    mocks.profile.mockResolvedValue(accountProfile());
    mocks.capability.mockResolvedValue({
      records: [], directoryBlockers: [{ code: "platformNotIntegrated", message: "发送待接入" }],
      creationForms: [
        { contentType: "article", productionImplemented: true, canCreate: true, blockedReasons: [] },
        { contentType: "image", productionImplemented: true, canCreate: true, blockedReasons: [] },
        { contentType: "video", productionImplemented: false, canCreate: false, blockedReasons: [] },
      ],
    });
    store.changeInput({ creationMode: "social", contentType: "image" });
    mount();
    expect(await runtime.chooseAccount({ id: "12", platformKey: "douyin", platformName: "抖音", externalIdentityHint: "" })).toBe(true);
    expect(store.input.accountId).toBe("12");
    expect(store.input.contentType).toBe("image");
    expect(store.input.sceneKey).toBeNull();
    expect(store.profile).toEqual(accountProfile());
    await vi.waitFor(() => expect(mocks.canvases).toHaveBeenCalledWith({ workspaceId: "1", accountId: "12" }, expect.any(AbortSignal)));
    runtime.changeContentType("article");
    expect(store.input.contentType).toBe("article");
    expect(store.input.sceneKey).toBeNull();
    runtime.changeContentType("video");
    expect(store.input.contentType).toBe("article");
  });
  it("贴图号入口读取公众号账号，并在选账号后选择贴图形式与场景", async () => {
    mocks.route.query = reactive({});
    const scene = { sceneKey: "wechat_mp.newspic", contentType: "image", presentationSubtype: "imageGallery", disabled: false, canCreate: true };
    mocks.capability.mockResolvedValue({ records: [scene], directoryBlockers: [],
      creationForms: [{ contentType: "image", productionImplemented: true, canCreate: true, blockedReasons: [] }] });
    mocks.identity.mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 3, name: "账号", platformKey: "wechat_mp", externalAccountId: "public-1" });
    mocks.profile.mockResolvedValue(accountProfile());
    mount();
    await nextTick();
    runtime.choosePlatform("wechat-sticker");
    await vi.waitFor(() => expect(mocks.pageAccounts).toHaveBeenCalledWith(expect.objectContaining({ platformKey: "wechat_mp" }), expect.any(AbortSignal)));
    expect(await runtime.chooseAccount({ id: "12", platformKey: "wechat_mp", platformName: "微信", externalIdentityHint: "" })).toBe(true);
    expect(store.input.contentType).toBe("image");
    expect(store.input.sceneKey).toBe("wechat_mp.newspic");
  });

  it("keeps a scene optional and never auto-picks the only matching publishing scene", async () => {
    const scene = { sceneKey: "wechat_mp.article", contentType: "article", presentationSubtype: "richArticle", disabled: false, canCreate: true };
    mocks.capability.mockResolvedValue({ records: [scene], directoryBlockers: [],
      creationForms: [{ contentType: "article", productionImplemented: true, canCreate: true, blockedReasons: [] }] });
    mocks.identity.mockResolvedValue({ id: "12", workspaceId: "1", identityVersion: 3, name: "账号", platformKey: "wechat_mp", externalAccountId: "public-1" });
    mocks.profile.mockResolvedValue(accountProfile());
    mount();
    await runtime.chooseAccount({ id: "12", platformKey: "wechat_mp", platformName: "微信", externalIdentityHint: "" });
    runtime.changeContentType("article");
    expect(store.input.sceneKey).toBeNull();
    runtime.chooseScene("wechat_mp.article");
    expect(store.input.sceneKey).toBe("wechat_mp.article");
    runtime.chooseScene("");
    expect(store.input.sceneKey).toBeNull();
    await runtime.loadScenes();
    expect(store.input.sceneKey).toBeNull();
  });

  it("discards a preselection whose route id changed before identity verification", async () => {
    const directory = deferred<{ records: []; totalCount: number }>();
    const identity = deferred<{
      id: string;
      workspaceId: string;
      identityVersion: number;
      name: string;
      platformKey: string;
      externalAccountId: string;
    }>();
    mocks.pageAccounts.mockReturnValue(directory.promise);
    mocks.identity.mockReturnValue(identity.promise);
    mount();
    await nextTick();
    const selection = runtime.prefillLaunchAccount("12");
    mocks.route.query["launchAccountId"] = "13";
    await nextTick();
    identity.resolve({
      id: "12",
      workspaceId: "1",
      identityVersion: 3,
      name: "旧账号",
      platformKey: "wechat_mp",
      externalAccountId: "public-1",
    });
    await selection;
    expect(store.input.accountId).toBeNull();
    expect(mocks.profile).not.toHaveBeenCalled();
    expect(runtime.selectedAccount.value).toBeNull();
    expect(runtime.accountSelectionError.value).toBe("");

    directory.resolve({ records: [], totalCount: 0 });
    await nextTick();
  });

  it("updates only the chosen material role and invalidates prepared input", () => {
    store.changeInput({ sources: [
      { kind: "material", materialStorageKey: "source.txt", role: null },
      { kind: "text", text: "辅助文字", role: "referenceCase" },
    ] });
    mount();
    runtime.changeSourceRole(0, "requiredFact");
    expect(store.input.sources?.[0]?.role).toBe("requiredFact");
    expect(store.input.sources?.[1]?.role).toBe("referenceCase");
    expect(store.inputDirty).toBe(true);
    expect(store.preparation).toBeNull();
    runtime.changeSourceRole(0, "unknown");
    expect(store.input.sources?.[0]?.role).toBe("requiredFact");
  });

  it("does not apply material roles to inspiration or out-of-range sources", () => {
    store.changeInput({ sources: [{ kind: "inspiration", channelItemId: "22" }] });
    mount();
    runtime.changeSourceRole(0, "requiredFact");
    runtime.changeSourceRole(3, "requiredFact");
    expect(store.input.sources).toEqual([{ kind: "inspiration", channelItemId: "22" }]);
  });

  function accountProfile(): AccountProfileSnapshot {
    return { workspaceId: "1", accountId: "12", identityVersion: 3, profileVersion: 2,
      schemaVersion: 1, source: "userConfirmed",
      profile: { positioning: "", audience: "大众", domain: "", languageTag: "zh", writingPersona: "",
        writingStyle: "", visualStyle: "", topics: [],
        constraints: { tone: "", notes: "长期备注", avoidTerms: [], mustPreserve: ["原保留项"] } } };
  }

  function preparePreferences() {
    const value = accountProfile();
    mocks.profile.mockResolvedValue(value);
    store.changeInput({ accountId: "12", requirements: { audience: "长辈", writingStyle: "亲切",
      notes: "临时提示", widthPx: 1024, heightPx: 1024, mustPreserve: ["新增保留项"] } });
    store.profile = value;
    mount();
    return value;
  }

  it("does not write before confirmation and saves only selected changes with original CAS", async () => {
    const original = preparePreferences();
    expect(await runtime.saveAccountPreferences(["audience"])).toBe(false);
    expect(mocks.saveProfile).not.toHaveBeenCalled();
    expect(await runtime.prepareAccountPreferences()).toBe(true);
    expect(mocks.saveProfile).not.toHaveBeenCalled();
    const result = { ...original, profileVersion: 3, profile: { ...original.profile, audience: "长辈" } };
    mocks.saveProfile.mockResolvedValue(result);
    expect(await runtime.saveAccountPreferences(["audience"])).toBe(true);
    expect(mocks.saveProfile).toHaveBeenCalledWith({
      workspaceId: "1", accountId: "12", expectedIdentityVersion: 3, expectedProfileVersion: 2,
      schemaVersion: 1, profile: result.profile,
    });
    expect(runtime.accountPreferencePreview.value).toBeNull();
    expect(store.input.requirements?.notes).toBe("临时提示");
  });

  it("rejects saving if requirements changed after the preview", async () => {
    preparePreferences();
    await runtime.prepareAccountPreferences();
    store.changeInput({ requirements: { audience: "年轻人" } });
    expect(await runtime.saveAccountPreferences(["audience"])).toBe(false);
    expect(mocks.saveProfile).not.toHaveBeenCalled();
  });

  it("discards a save response after identity changed even in the same workspace and account", async () => {
    const original = preparePreferences();
    await runtime.prepareAccountPreferences();
    const saving = deferred<AccountProfileSnapshot>();
    mocks.saveProfile.mockReturnValue(saving.promise);
    const pending = runtime.saveAccountPreferences(["audience"]);
    identityKey = "1:different-user";
    saving.resolve({ ...original, profileVersion: 3 });
    expect(await pending).toBe(false);
    expect(store.profile?.profileVersion).toBe(2);
  });

  it("requires account management permission even if content editing is allowed", async () => {
    permissions = ["content.write"];
    preparePreferences();
    expect(await runtime.prepareAccountPreferences()).toBe(false);
    expect(mocks.saveProfile).not.toHaveBeenCalled();
  });
});
