// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick, provide, reactive, ref } from "vue";
import type { Ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { UserSessionPayload } from "@/features/user";
import type { PlatformAccountSummary } from "@/features/account";
import type { PublishCapabilityDetail, PublishSceneCapability } from "@/features/publish";
import type { LegacyContentSnapshot } from "../api/content-revision.api";
import { useLegacySourceAdoptionRuntime } from "./useLegacySourceAdoptionRuntime";
import LegacySourceAdoptionRouteView from "../ui/LegacySourceAdoptionRouteView.vue";

const mocks = vi.hoisted(() => ({
  route: { current: { query: {} as Record<string, unknown> } },
  replace: vi.fn(), source: vi.fn(), accounts: vi.fn(), identity: vi.fn(), profile: vi.fn(),
  capability: vi.fn(), adopt: vi.fn(), recovery: vi.fn(),
  captured: null as ReturnType<typeof useLegacySourceAdoptionRuntime> | null,
}));
vi.mock("./useLegacySourceAdoptionRuntime", async (importOriginal) => {
  const original = await importOriginal<typeof import("./useLegacySourceAdoptionRuntime")>();
  return { ...original, useLegacySourceAdoptionRuntime: () => {
    const value = original.useLegacySourceAdoptionRuntime();
    mocks.captured = value;
    return value;
  } };
});
vi.mock("vue-router", () => ({
  useRoute: () => new Proxy({}, { get: (_target, key) => Reflect.get(mocks.route.current, key) }),
  useRouter: () => ({ replace: mocks.replace }),
}));
vi.mock("@/features/account", () => ({ pagePlatformAccounts: mocks.accounts,
  getPlatformAccountIdentity: mocks.identity, getAccountProfileSnapshot: mocks.profile }));
vi.mock("@/features/publish", () => ({ getPublishCapability: mocks.capability }));
vi.mock("../api/content-revision.api", () => ({ getLegacyContentSnapshot: mocks.source }));
vi.mock("../api/creative-legacy-source.api", () => ({ adoptCreativeLegacySource: mocks.adopt }));
vi.mock("../api/creative-recovery.api", () => ({ recoverCreativeRequests: mocks.recovery }));

const account: PlatformAccountSummary = { id: "12", workspaceId: "11", platformKey: "wechat_mp",
  platformName: "公众号", catalogAvailable: true, name: "教育号", externalIdentityHint: "edu",
  authStatus: "authorized", active: true, topicPreview: [], topicCount: 0,
  audienceSummary: "学生", writingStyleSummary: "清晰", configuredProfileDimensions: 2,
  profileDimensionCount: 2, defaultTheme: "" };
const source: LegacyContentSnapshot = { workspaceId: "11", contentItemId: "31", contentBodyId: "41",
  versionNo: 2, contentType: "article", contentFormat: "html", sourceHash: "a".repeat(64),
  title: "原稿", summary: "原文摘要", markdown: "原文", html: "<p>原文</p>", caption: "",
  tagsJson: "[]", images: [], conversionHtml: "<p>原文</p>", cover: null };
const scene: PublishSceneCapability = { sceneKey: "wechat_mp.article", name: "文章草稿",
  contentType: "article", presentationSubtype: null, deliveryMode: "serverApi", deliveryAction: "saveDraft",
  successMeaning: "draftSaved", disabled: false, sceneVersion: "3", ruleBundleId: "21",
  ruleVersionNo: 2, ruleHash: "b".repeat(64), ruleAdapterKey: "wechat", adapter: null,
  canCreate: true, canPrepare: false, canSubmit: false,
  create: { status: "ready", blockedReasons: [], conditions: [] },
  prepare: { status: "conditional", blockedReasons: [], conditions: [] },
  submit: { status: "conditional", blockedReasons: [], conditions: [] } };
const secondScene: PublishSceneCapability = { ...scene, sceneKey: "wechat_mp.gallery",
  name: "图集草稿", contentType: "image", presentationSubtype: "imageGallery" };
function directory(records: PublishSceneCapability[] = [scene], page = 1): PublishCapabilityDetail {
  return { workspaceId: "11", accountId: "12", platformKey: "wechat_mp", platformVersion: "1",
    accountVersion: "1", identityVersion: 3, authVersion: 1, credentialVersion: null,
    evaluatedAt: "2026-09-28T00:00:00Z", directoryBlockers: [], content: null, creationForms: [],
    records, totalCount: page === 1 ? 21 : 21 };
}
const session = ref<UserSessionPayload | null>(null);
let app: ReturnType<typeof createApp> | null = null;
let host: HTMLDivElement;
let runtime: ReturnType<typeof useLegacySourceAdoptionRuntime>;
const settle = async () => {
  for (let index = 0; index < 4; index += 1) {
    await nextTick();
    await Promise.resolve();
  }
  await new Promise<void>((resolve) => setTimeout(resolve, 0));
  await nextTick();
};
function mount() {
  const child = defineComponent({ setup() {
    runtime = useLegacySourceAdoptionRuntime();
    return () => h("div");
  } });
  app = createApp(defineComponent({ setup() {
    provide("shellSession", session as Ref<UserSessionPayload | null>);
    return () => h(child);
  } }));
  app.mount(host);
}
function mountPage() {
  app = createApp(defineComponent({ setup() {
    provide("shellSession", session as Ref<UserSessionPayload | null>);
    return () => h(LegacySourceAdoptionRouteView);
  } }));
  app.component("RouterLink", defineComponent({ setup(_, { slots }) { return () => h("a", slots["default"]?.()); } }));
  app.mount(host);
  runtime = mocks.captured!;
}

beforeEach(async () => {
  vi.clearAllMocks();
  host = document.createElement("div");
  document.body.append(host);
  mocks.route.current = reactive({ query: { workspaceId: "11", sourceContentItemId: "31", contentType: "article" } });
  session.value = { activeWorkspaceId: "11", authenticated: true, user: { id: "7" }, permissions: ["content.read", "content.write"],
    activePlatformAccount: null, platformAccounts: [] };
  mocks.source.mockResolvedValue(source);
  mocks.accounts.mockResolvedValue({ records: [account], totalCount: 1 });
  mocks.identity.mockResolvedValue({ id: "12", workspaceId: "11", identityVersion: 3, platformKey: "wechat_mp" });
  mocks.profile.mockResolvedValue({ accountId: "12", workspaceId: "11", identityVersion: 3, profileVersion: 2 });
  mocks.capability.mockImplementation(async ({ page, sceneKey }: { page: number; sceneKey?: string }) =>
    directory(sceneKey ? [scene] : page === 1 ? [scene] : [], page));
  mocks.adopt.mockResolvedValue({ brief: { briefId: "51" }, sourceResolution: { jobId: "61" } });
  mocks.recovery.mockResolvedValue({ legacySourceBriefId: "51", legacySourceJobId: "61" });
  mocks.replace.mockImplementation(async (target: { path: string; query: Record<string, string> }) => {
    mocks.route.current.query = { ...target.query };
  });
  mount();
  await settle();
});
afterEach(() => { app?.unmount(); host.remove(); app = null; });

describe("legacy source real Runtime at typed HTTP boundary", () => {
  it("selects the actual account scene and sends its content type and subtype once", async () => {
    runtime.mode.value = "social";
    await runtime.loadAccounts();
    await runtime.chooseAccount(account);
    expect(mocks.capability).toHaveBeenCalledWith({ workspaceId: "11", accountId: "12", page: 1, size: 20 }, expect.anything());
    runtime.chooseScene(scene);
    expect(runtime.canAdopt.value).toBe(true);
    await runtime.adopt();
    expect(mocks.adopt).toHaveBeenCalledOnce();
    expect(mocks.adopt.mock.calls[0]?.[0]).toMatchObject({ workspaceId: "11", sourceContentItemId: "31",
      sourceBodyId: "41", creationMode: "social", accountId: "12", sceneKey: scene.sceneKey,
      contentType: "article", presentationSubtype: null, expectedIdentityVersion: 3, expectedProfileVersion: 2 });
    expect(mocks.replace.mock.calls[0]?.[0]).toMatchObject({ path: "/creation/legacy-source",
      query: { legacySourceRequestId: mocks.adopt.mock.calls[0]?.[0].requestId } });
    expect(mocks.replace.mock.lastCall?.[0]).toMatchObject({ path: "/creation",
      query: { briefId: "51", sourceJobId: "61" } });
  });

  it("cannot submit a social account without a selected, still supported scene", async () => {
    runtime.mode.value = "social";
    await runtime.chooseAccount(account);
    await runtime.adopt();
    expect(mocks.adopt).not.toHaveBeenCalled();
    runtime.chooseScene(scene);
    mocks.capability.mockResolvedValueOnce(directory([{ ...scene, disabled: true }]));
    await runtime.adopt();
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(runtime.selectedScene.value).toBeNull();
  });

  it("selects a later account scene page and rechecks that exact scene before POST", async () => {
    runtime.mode.value = "social";
    mocks.capability.mockImplementation(async ({ page, sceneKey }: { page: number; sceneKey?: string }) =>
      directory(sceneKey === secondScene.sceneKey || page === 2 ? [secondScene] : [scene], page));
    await runtime.chooseAccount(account);
    await runtime.loadScenes(2);
    expect(runtime.scenePage.value).toBe(2);
    runtime.chooseScene(secondScene);
    await runtime.adopt();
    expect(mocks.capability).toHaveBeenCalledWith({ workspaceId: "11", accountId: "12",
      sceneKey: secondScene.sceneKey, page: 1, size: 1 }, expect.anything());
    expect(mocks.adopt.mock.calls[0]?.[0]).toMatchObject({ sceneKey: secondScene.sceneKey,
      contentType: "image", presentationSubtype: "imageGallery" });
  });

  it("keeps general creation free of account/profile fields after mode switch", async () => {
    runtime.mode.value = "social";
    await runtime.chooseAccount(account);
    runtime.chooseScene(scene);
    runtime.mode.value = "general";
    runtime.targetType.value = "image";
    await runtime.adopt();
    expect(mocks.adopt.mock.calls[0]?.[0]).toMatchObject({ creationMode: "general", accountId: null,
      sceneKey: null, expectedIdentityVersion: null, expectedProfileVersion: null,
      contentType: "image", presentationSubtype: null });
  });

  it("does not POST if saving the original key to the route fails", async () => {
    mocks.replace.mockRejectedValueOnce(new Error("navigation rejected"));
    await runtime.adopt();
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(runtime.pending.value).toBe(false);
  });

  it("recovers a lost POST response after refresh using only the original key", async () => {
    mocks.adopt.mockRejectedValueOnce(new Error("response lost"));
    await runtime.adopt();
    const originalKey = mocks.route.current.query["legacySourceRequestId"];
    expect(runtime.pending.value).toBe(true);
    app?.unmount();
    mount();
    await settle();
    expect(mocks.recovery).toHaveBeenCalledWith({ workspaceId: "11", legacySourceRequestId: originalKey }, expect.anything());
    expect(mocks.adopt).toHaveBeenCalledTimes(1);
    expect(mocks.replace.mock.lastCall?.[0]).toMatchObject({ path: "/creation", query: { sourceJobId: "61" } });
  });

  it("observes an external original-key route change and never re-POSTs", async () => {
    mocks.route.current.query["legacySourceRequestId"] = "00000000-0000-0000-0000-000000000001";
    await settle();
    expect(mocks.recovery).toHaveBeenCalledOnce();
    expect(mocks.adopt).not.toHaveBeenCalled();
  });

  it("does not navigate or retry when read-only recovery observes only half of the original facts", async () => {
    mocks.recovery.mockResolvedValueOnce({ legacySourceBriefId: "51", legacySourceJobId: null });
    mocks.route.current.query["legacySourceRequestId"] = "00000000-0000-0000-0000-000000000001";
    await settle();
    expect(runtime.pending.value).toBe(true);
    expect(runtime.error.value).toContain("不完整");
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(mocks.replace).not.toHaveBeenCalled();
  });

  it("discards a late account scene page after the workspace changes", async () => {
    runtime.mode.value = "social";
    await runtime.chooseAccount(account);
    let release!: (value: PublishCapabilityDetail) => void;
    mocks.capability.mockReturnValueOnce(new Promise<PublishCapabilityDetail>((resolve) => { release = resolve; }));
    const loading = runtime.loadScenes(2);
    mocks.route.current.query["workspaceId"] = "13";
    session.value = { ...session.value!, activeWorkspaceId: "13" };
    await settle();
    release(directory([secondScene], 2));
    await loading;
    expect(runtime.selectedAccount.value).toBeNull();
    expect(runtime.capability.value).toBeNull();
    expect(mocks.adopt).not.toHaveBeenCalled();
  });

  it("stops at review if the selected historical body hash changed", async () => {
    mocks.route.current.query["expectedSourceHash"] = "b".repeat(64);
    await settle();
    expect(runtime.error.value).toContain("原正文已变化");
    await runtime.adopt();
    expect(mocks.adopt).not.toHaveBeenCalled();
  });

  it("renders actual account scenes and wires the page selection to the Runtime", async () => {
    app?.unmount();
    mountPage();
    await settle();
    runtime.mode.value = "social";
    await settle();
    await runtime.loadAccounts();
    await settle();
    const accountButton = [...host.querySelectorAll("button")]
      .find((button) => button.textContent?.includes("教育号"));
    expect(accountButton).toBeDefined();
    accountButton?.click();
    await settle();
    const sceneButton = [...host.querySelectorAll("button")]
      .find((button) => button.textContent?.includes("文章草稿"));
    expect(sceneButton).toBeDefined();
    expect(sceneButton?.disabled).toBe(false);
    sceneButton?.click();
    await settle();
    expect(runtime.selectedScene.value?.sceneKey).toBe(scene.sceneKey);
    expect(host.textContent).toContain("已选：文章草稿");
  });

  it("selects a scene on a later page through the view and confirms its exact target once", async () => {
    mocks.capability.mockImplementation(async ({ page, sceneKey }: { page: number; sceneKey?: string }) =>
      directory(sceneKey === secondScene.sceneKey || page === 2
        ? [secondScene] : [{ ...scene, disabled: true }], page));
    app?.unmount();
    mountPage();
    await settle();
    runtime.mode.value = "social";
    await settle();
    await runtime.loadAccounts();
    await settle();
    const button = (text: string) => [
      ...document.querySelectorAll<HTMLButtonElement>('[role="dialog"][data-state="open"] button'),
      ...host.querySelectorAll<HTMLButtonElement>("button"),
    ].find((candidate) => candidate.textContent?.includes(text));
    button("教育号")?.click();
    await settle();
    expect(button("文章草稿")?.disabled).toBe(true);
    expect(mocks.adopt).not.toHaveBeenCalled();
    const next = host.querySelector<HTMLButtonElement>('button[aria-label="下一页场景"]');
    expect(next?.disabled).toBe(false);
    next?.click();
    await settle();
    expect(host.textContent).toContain("图集草稿");
    button("图集草稿")?.click();
    await settle();
    expect(runtime.selectedScene.value?.sceneKey).toBe(secondScene.sceneKey);
    button("审阅并继续创作")?.click();
    await settle();
    button("采用资料")?.click();
    await settle();
    expect(mocks.adopt).toHaveBeenCalledOnce();
    expect(mocks.adopt.mock.calls[0]?.[0]).toMatchObject({
      sceneKey: secondScene.sceneKey, contentType: "image", presentationSubtype: "imageGallery",
      sourceContentItemId: source.contentItemId, sourceBodyId: source.contentBodyId,
    });
  });
});
