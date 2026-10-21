// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick, provide, reactive, ref } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useCreativeWorkspaceStore } from "./creative-workspace.store";
import { useCreativeInputRuntime } from "./useCreativeInputRuntime";
import type { AccountProfileSnapshot } from "@/features/account";

const mocks = vi.hoisted(() => ({
  route: { query: { launchAccountId: "12" } as Record<string, string> },
  pageAccounts: vi.fn(),
  pagePlatforms: vi.fn(),
  identity: vi.fn(),
  profile: vi.fn(),
  capability: vi.fn(),
  saveProfile: vi.fn(),
  canvases: vi.fn(),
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
    useSubscriptionExpansionRuntime: () => ({
      candidate: makeRef(null),
      snapshot: makeRef(null),
      requestId: makeRef(""),
    }),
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
  let permissions: string[];

  beforeEach(() => {
    vi.clearAllMocks();
    mocks.route.query = reactive({ launchAccountId: "12" });
    mocks.pagePlatforms.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.pageAccounts.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.canvases.mockResolvedValue({ options: [{ widthPx: 1024, heightPx: 1024 }] });
    pinia = createPinia();
    setActivePinia(pinia);
    store = useCreativeWorkspaceStore();
    identityKey = "1:user";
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
            workspaceId: () => "1",
            identity: () => identityKey,
            locked: () => false,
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

    await runtime.prefillLaunchAccount("12");
    expect(mocks.identity).toHaveBeenCalledWith({ workspaceId: "1", accountId: "12" }, expect.any(AbortSignal));
    expect(mocks.profile).toHaveBeenCalledOnce();
    expect(mocks.capability).toHaveBeenCalledOnce();
    expect(store.input.accountId).toBe("12");

    directory.resolve({ records: [], totalCount: 0 });
    await nextTick();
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
