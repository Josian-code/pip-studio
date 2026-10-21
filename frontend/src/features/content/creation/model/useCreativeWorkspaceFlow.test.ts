// @vitest-environment jsdom
import { createApp, defineComponent, nextTick, reactive, ref } from "vue";
import type { Ref } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { RouterLink } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AccountProfileSnapshot } from "@/features/account";
import type { CreativeBriefInput, CreativeBriefSnapshot, CreationMethod, CreationMode,
  NormalizedCreativeBriefInput } from "../api/creative-brief.api";
import type { CreativeBriefPreparation, CreativeBriefVersion } from "../api/creative-brief-version.api";
import type { CreativeSourceSnapshot } from "../api/creative-source.api";
import type { CreativeGeneration, CreativeGenerationPreparePayload } from "../api/creative-generation.api";
import type { ImageEditIntent, ImageEditPreparation } from "../api/content-image-edit.api";
import type { ContentRevision, ContentRevisionWorkspace,
  ContentRevisionSavePayload } from "../api/content-revision.api";
import { creativeClone, useCreativeWorkspaceStore } from "./creative-workspace.store";
import { contentWorkspaceRegistry } from "./content-workspace-registry";
import { creativeDocumentKey } from "../lib/creative-document";
import { useCreativeWorkspaceRuntime } from "./useCreativeWorkspaceRuntime";
import * as workspaceRuntimeModule from "./useCreativeWorkspaceRuntime";
import CreativeWorkspaceRouteView from "../ui/CreativeWorkspaceRouteView.vue";

const mocks = vi.hoisted(() => ({
  route: { query: {} as Record<string, string>, fullPath: "/creation" },
  replace: vi.fn(), push: vi.fn(),
  saveBrief: vi.fn(), getBrief: vi.fn(), adoptInspiration: vi.fn(), adoptMethod: vi.fn(),
  resolveSources: vi.fn(), resolution: vi.fn(), snapshot: vi.fn(), adoptSources: vi.fn(),
  prepareInput: vi.fn(), freezeInput: vi.fn(), inputVersion: vi.fn(),
  create: vi.fn(), save: vi.fn(), workspace: vi.fn(), revision: vi.fn(), freeze: vi.fn(), adopt: vi.fn(),
  generationPrepare: vi.fn(), generationStart: vi.fn(), generationDetail: vi.fn(),
  analysisPrepare: vi.fn(), analysisStart: vi.fn(), analysisDetail: vi.fn(), analysisAdopt: vi.fn(),
  imagePrepare: vi.fn(), imageStart: vi.fn(), imageDetail: vi.fn(), imageRecover: vi.fn(), imageAdopt: vi.fn(),
  contentEditAvailability: vi.fn(),
  error: vi.fn(), warning: vi.fn(),
  exportWork: vi.fn(),
}));
function routeTarget(target: { path: string; query?: Record<string, unknown> }) {
  const query = Object.fromEntries(Object.entries(target.query ?? {}).filter(([, value]) => value != null)
    .map(([key, value]) => [key, String(value)]));
  return { query, fullPath: `${target.path}?${new URLSearchParams(query).toString()}` };
}
vi.mock("vue-router", async () => {
  const { defineComponent: component, h } = await import("vue");
  return {
    RouterLink: component({ setup: (_, { slots }) => () => h("a", slots["default"]?.()) }),
    useRoute: () => mocks.route,
    useRouter: () => ({ replace: mocks.replace, push: mocks.push, resolve: routeTarget }),
    onBeforeRouteLeave: vi.fn(), onBeforeRouteUpdate: vi.fn(),
    isNavigationFailure: () => false, NavigationFailureType: { duplicated: 16 },
  };
});
vi.mock("@vueuse/core", async (importOriginal) => {
  const original = await importOriginal<typeof import("@vueuse/core")>();
  const { ref: makeRef } = await import("vue");
  return {
    ...original,
    useEventListener: vi.fn(), useOnline: () => makeRef(true), useDocumentVisibility: () => makeRef("visible"),
    useTimeoutPoll: () => ({ pause: vi.fn(), resume: vi.fn() }),
    useTimeoutFn: () => ({ start: vi.fn(), stop: vi.fn(), isPending: makeRef(false) }),
  };
});
vi.mock("../ui/CreativeArticleDocument.vue", async () => {
  const { defineComponent: component, h } = await import("vue");
  return { default: component({ emits: ["editImage"], setup(_, { emit }) {
    return () => h("div", [
      h("button", { class: "article-cover-action", onClick: () =>
        emit("editImage", { operation: "setCover", role: "cover" }) }, "AI 封面"),
      h("button", { class: "article-insert-action", onClick: () =>
        emit("editImage", { operation: "insertInline", role: "inline", afterBlockIndex: 0 }) }, "AI 插图"),
      h("button", { class: "article-replace-action", onClick: () =>
        emit("editImage", { operation: "replaceInline", role: "inline", nodePath: [0, 0], sourceAssetId: "501" }) }, "AI 换图"),
    ]);
  } }) };
});
vi.mock("../ui/CreativeGalleryDocument.vue", async () => {
  const { defineComponent: component, h } = await import("vue");
  return { default: component({ emits: ["editImage"], setup(_, { emit }) {
    return () => h("div", [
      h("button", { class: "gallery-image-action", onClick: () =>
        emit("editImage", { operation: "appendGallery", role: "gallery" }) }, "AI 添加图片"),
      h("button", { class: "gallery-replace-action", onClick: () =>
        emit("editImage", { operation: "replaceGallery", role: "gallery", mediaIndex: 0,
          sourceAssetId: "502" }) }, "AI 替换图片"),
    ]);
  } }) };
});
vi.mock("@/shared/lib/notification", () => ({ appMessage: {
  error: mocks.error, warning: mocks.warning, info: vi.fn(), success: vi.fn(),
} }));
vi.mock("@/features/execution/task", () => ({ cancelTask: vi.fn() }));
vi.mock("@/features/execution/command", () => ({ confirmCommand: vi.fn() }));
vi.mock("@/features/material", () => ({ getImmutableImage: vi.fn(), uploadCreationFile: vi.fn() }));
vi.mock("@/features/account", async (importOriginal) => ({
  ...await importOriginal<typeof import("@/features/account")>(),
  pagePlatformAccounts: vi.fn(async () => ({ records: [], totalCount: 0 })),
  pageWorkspacePlatforms: vi.fn(async () => ({ records: [], totalCount: 0 })),
  getPlatformAccountIdentity: vi.fn(async () => ({ name: "原账号", platformKey: "wechat_mp", externalAccountId: "original" })),
}));
vi.mock("../lib/frozen-work-export", () => ({ exportFrozenWork: mocks.exportWork }));
vi.mock("../api/creative-record.api", () => ({ listCreativeRecords: vi.fn() }));
vi.mock("../api/creative-recovery.api", () => ({ recoverCreativeRequests: vi.fn() }));
vi.mock("../api/creative-brief.api", () => ({
  saveCreativeBrief: mocks.saveBrief, getCreativeBrief: mocks.getBrief,
  adoptCreativeInspiration: mocks.adoptInspiration, adoptCreativeReplicaMethod: mocks.adoptMethod,
  getCreativeImageCanvases: vi.fn(async () => ({ options: [] })),
}));
vi.mock("../api/creative-source.api", () => ({
  resolveCreativeSources: mocks.resolveSources, getCreativeSourceResolution: mocks.resolution,
  getCreativeSourceSnapshot: mocks.snapshot, adoptCreativeSources: mocks.adoptSources,
}));
vi.mock("../api/creative-brief-version.api", () => ({
  prepareCreativeBrief: mocks.prepareInput, freezeCreativeBrief: mocks.freezeInput,
  getCreativeBriefVersion: mocks.inputVersion,
}));
vi.mock("../api/content-revision.api", () => ({
  createContentRevision: mocks.create, saveContentRevision: mocks.save,
  getContentRevisionWorkspace: mocks.workspace, getContentRevision: mocks.revision,
  freezeContentRevision: mocks.freeze, adoptContentRevision: mocks.adopt,
  listContentRevisions: vi.fn(async () => ({ records: [], totalCount: 0 })),
  getContentQualityReport: vi.fn(), reopenContentRevision: vi.fn(), copyContentRevision: vi.fn(),
  copyContentDraft: vi.fn(), convertContentRevision: vi.fn(),
}));
vi.mock("../api/creative-generation.api", () => ({
  prepareCreativeGeneration: mocks.generationPrepare, startCreativeGeneration: mocks.generationStart,
  getCreativeGeneration: mocks.generationDetail, prepareCreativeImageRetry: vi.fn(),
}));
vi.mock("../api/creative-replica-analysis.api", () => ({
  prepareReplicaAnalysis: mocks.analysisPrepare, startReplicaAnalysis: mocks.analysisStart,
  getReplicaAnalysis: mocks.analysisDetail, adoptReplicaAnalysis: mocks.analysisAdopt,
  recoverReplicaAnalysis: vi.fn(),
}));
vi.mock("../api/content-edit.api", () => ({
  getContentEditAvailability: mocks.contentEditAvailability,
  prepareContentEdit: vi.fn(), startContentEdit: vi.fn(), getContentEdit: vi.fn(),
  recoverContentEdit: vi.fn(), adoptContentEdit: vi.fn(),
}));
vi.mock("../api/content-image-edit.api", () => ({
  prepareContentImageEdit: mocks.imagePrepare, startContentImageEdit: mocks.imageStart,
  getContentImageEdit: mocks.imageDetail, recoverContentImageEdit: mocks.imageRecover,
  adoptContentImageEdit: mocks.imageAdopt,
}));

const requirements: Required<NonNullable<CreativeBriefInput["requirements"]>> = {
  positioning: null, audience: null, domain: null, languageTag: null, writingPersona: null,
  writingStyle: null, visualStyle: null, tone: null, notes: null, topics: null,
  avoidTerms: null, mustPreserve: null, widthPx: null, heightPx: null, imageCount: null,
        requestTranscript: null,
        targetWords: null,
        paragraphCount: null,
};
const accountProfile: AccountProfileSnapshot = {
  workspaceId: "11", accountId: "12", identityVersion: 3, profileVersion: 2, schemaVersion: 1, source: "userConfirmed",
  profile: { positioning: "AI教育", domain: "教育", topics: ["AI"], audience: "退休读者", languageTag: "zh-CN",
    writingPersona: "教师", writingStyle: "清晰", visualStyle: "明亮", constraints: {
      tone: "平实", notes: "", avoidTerms: [], mustPreserve: [],
    } },
};
function normalize(input: CreativeBriefInput): NormalizedCreativeBriefInput {
  return {
    entry: input.entry, creationMode: input.creationMode, creationMethod: input.creationMethod ?? null,
    contentType: input.contentType ?? null, presentationSubtype: input.presentationSubtype ?? null,
    accountId: input.accountId ?? null, sceneKey: input.sceneKey ?? null, intent: input.intent ?? "",
    requirements: { ...requirements, ...input.requirements }, factDecisions: input.factDecisions ?? [],
    replicaMethod: input.replicaMethod ?? null,
    sources: (input.sources ?? []).map((source) => ({
      hotspotItemId: null, channelItemId: null, materialAssetId: null, materialStorageKey: null,
      url: null, text: null, label: null, direction: null, adoptionRequestId: null, legacyContent: null, ...source,
    })),
  };
}
function brief(input: CreativeBriefInput, sourceSnapshotId: string | null = null): CreativeBriefSnapshot {
  const profile = input.creationMode === "social" ? accountProfile : null;
  return {
    briefId: "31", workspaceId: "11", version: "1", schemaVersion: 1, status: "incomplete", sourceSnapshotId,
    preview: { input: normalize(input), accountProfile: profile,
      requirements: { effective: { ...requirements, ...input.requirements }, origins: [], issues: [] },
      issues: [], inputComplete: true, generationReady: false },
  };
}
function preparation(value: CreativeBriefSnapshot): CreativeBriefPreparation {
  return {
    schemaVersion: 2, productionRef: { producerKey: value.preview.input.contentType === "image" ? "neutral_image" : "neutral_article",
      contractVersion: 1 }, workspaceId: "11", briefId: value.briefId, briefHeadVersion: value.version,
    input: creativeClone(value.preview.input), accountProfile: creativeClone(value.preview.accountProfile),
    requirements: creativeClone(value.preview.requirements), source: value.sourceSnapshotId ? {
      snapshotId: value.sourceSnapshotId, snapshotHash: "s".repeat(64), sourceInputHash: "i".repeat(64),
      readerVersion: "reader-v1", scopes: [],
    } : null, platform: null, textSteps: [], imageSteps: [], maximumQuotaUnits: "10",
    inputHash: "f".repeat(64), generationReady: false,
  };
}
function workspace(input: CreativeBriefInput): ContentRevisionWorkspace {
  const document = contentWorkspaceRegistry.createDocument(input.contentType ?? "article", input.presentationSubtype);
  const working: ContentRevision = {
    contentItemId: "21", contentBodyId: "41", workspaceId: "11", creationAccountId: input.accountId ?? null,
    creationSceneKey: input.sceneKey ?? null, versionNo: 1, bodyVersion: "1", status: "working",
    bodyHash: "a".repeat(64), briefVersionId: null, baseBodyId: null, frozenFromItemVersion: null, document, generation: null,
  };
  return { contentItemId: "21", workspaceId: "11", version: "1", briefId: "31",
    contentType: document.contentType, presentationSubtype: document.presentationSubtype,
    distributionIdentity: "21", frozenBodyId: null, working };
}
function imageQuote(payload: ImageEditIntent): ImageEditPreparation {
  return {
    workspaceId: payload.workspaceId, contentItemId: payload.contentItemId, inputId: "101",
    baseBodyId: payload.contentBodyId, baseItemVersion: payload.expectedItemVersion,
    baseBodyVersion: payload.expectedBodyVersion, baseBodyHash: payload.expectedBodyHash,
    target: payload.target, commandId: "102", commandStatus: "awaitingConfirmation", confirmedTime: null,
    scopeHash: "e".repeat(64), maximumQuotaUnits: "25", job: null, quota: null, candidate: null,
    generatedAssetId: null, errorCode: "", errorMessage: "",
  };
}
function snapshot(value: CreativeBriefSnapshot, sourceType = "article"): CreativeSourceSnapshot {
  return {
    snapshotId: "71", workspaceId: "11", briefId: value.briefId, briefVersion: value.version, jobId: "72",
    sourceInputHash: "i".repeat(64), snapshotHash: "s".repeat(64), readerVersion: "reader-v1",
    sources: value.preview.input.sources.map((input, ordinal) => ({
      ordinal, input, title: "已读摘录", sourceUrl: input.url ?? "", sourceType, readableScope: "extractedText",
      fragments: [{ start: 0, end: 4, text: "可读摘录" }], material: null, warnings: [],
      contentHash: "c".repeat(64), observedAt: "2026-09-27T00:00:00",
    })),
    facts: [],
    conflicts: [],
  };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}
const combinations = (["social", "general"] as const).flatMap((mode) =>
  (["inspiration", "replica", "material", "independent"] as const).flatMap((method) =>
    (["article", "image"] as const).map((contentType) => ({ mode, method, contentType }))));
const entryCombinations = (["hotspot", "subscription"] as const).flatMap((entry) =>
  (["social", "general"] as const).flatMap((mode) => (["article", "image"] as const)
    .map((contentType) => ({ entry, mode, contentType }))));
const sourceCombinations = (["article", "social", "image", "video", "audio"] as const).flatMap((sourceType, index) =>
  (["article", "image"] as const).map((contentType) => ({
    sourceType, contentType, mode: index % 2 ? "social" as const : "general" as const,
  })));

describe("real creative Runtime flow through typed API boundaries", () => {
  let app: ReturnType<typeof createApp>;
  let host: HTMLDivElement;
  let store: ReturnType<typeof useCreativeWorkspaceStore>;
  let runtime: ReturnType<typeof useCreativeWorkspaceRuntime>;
  let session: Ref<{ activeWorkspaceId: string; authenticated: boolean; permissions: string[] }>;
  let savedBrief: CreativeBriefSnapshot;
  let savedHead: ContentRevisionWorkspace;
  let version: CreativeBriefVersion;
  let generated: CreativeGeneration;
  let pinia: ReturnType<typeof createPinia>;

  beforeEach(async () => {
    vi.resetAllMocks();
    // resetAllMocks 会清掉工厂内 vi.fn 的实现；每个用例都必须重新声明
    // 内容创作页初始化所依赖的只读能力查询，否则页面会被误判为不可用。
    mocks.contentEditAvailability.mockResolvedValue({ available: true });
    mocks.exportWork.mockResolvedValue({ blob: new Blob(["export"]), fileName: "work.zip" });
    vi.spyOn(URL, "createObjectURL").mockReturnValue("blob:creative-work");
    vi.spyOn(URL, "revokeObjectURL").mockImplementation(() => {});
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    mocks.route.query = reactive({});
    mocks.route.fullPath = "/creation";
    mocks.replace.mockImplementation(async (target: { path: string; query: Record<string, unknown> }) => {
      const resolved = routeTarget(target);
      mocks.route.fullPath = resolved.fullPath;
      mocks.route.query = reactive(resolved.query);
    });
    pinia = createPinia();
    setActivePinia(pinia);
    store = useCreativeWorkspaceStore();
    session = ref({ activeWorkspaceId: "11", authenticated: true, permissions: ["content.write"] });
    mocks.saveBrief.mockImplementation(async ({ input }: { input: CreativeBriefInput }) => {
      savedBrief = brief(input); return creativeClone(savedBrief);
    });
    mocks.getBrief.mockImplementation(async () => creativeClone(savedBrief));
    mocks.create.mockImplementation(async () => {
      savedHead = workspace(store.input); return creativeClone(savedHead);
    });
    mocks.workspace.mockImplementation(async () => creativeClone(savedHead));
    mocks.prepareInput.mockImplementation(async () => preparation(savedBrief));
    mocks.freezeInput.mockImplementation(async () => {
      version = { versionId: "81", versionNo: "1", headVersionAfterFreeze: "2", preparation: preparation(savedBrief) };
      savedBrief = { ...savedBrief, version: "2" };
      return creativeClone(version);
    });
    mocks.inputVersion.mockImplementation(async () => creativeClone(version));
    mocks.generationPrepare.mockImplementation(async (payload: CreativeGenerationPreparePayload) => {
      generated = {
        workspaceId: "11", commandId: "91", commandStatus: "awaitingConfirmation", confirmedTime: null,
        scopeHash: "g".repeat(64), maximumQuotaUnits: "10", inputVersion: creativeClone(version),
        request: { schemaVersion: 1, briefVersionId: payload.briefVersionId, inputHash: payload.expectedInputHash,
          contentItemId: payload.contentItemId, baseItemVersion: payload.expectedVersion, baseBodyId: payload.contentBodyId,
          baseBodyVersion: payload.expectedBodyVersion, baseBodyHash: payload.expectedBodyHash },
        job: null, quota: null, outcome: null, errorCode: "", errorMessage: "",
      };
      return creativeClone(generated);
    });
    mocks.generationStart.mockImplementation(async () => {
      generated = { ...generated, commandStatus: "queued", job: { jobId: "92", status: "queued",
        cancelRequested: false, attempts: 0, maxAttempts: 1, message: "排队" } };
      return creativeClone(generated);
    });
    mocks.generationDetail.mockImplementation(async () => creativeClone(generated));
    mocks.save.mockImplementation(async (payload: ContentRevisionSavePayload) => {
      if (!savedHead.working) throw new Error("fixture has no work");
      savedHead = { ...savedHead, version: String(BigInt(payload.expectedVersion) + 1n), working: {
        ...savedHead.working, document: creativeClone(payload.document),
        bodyVersion: String(BigInt(payload.expectedBodyVersion) + 1n), bodyHash: "b".repeat(64),
      } };
      return creativeClone(savedHead);
    });
    mocks.imagePrepare.mockImplementation(async (payload: ImageEditIntent) => imageQuote(payload));
    mocks.imageStart.mockImplementation(async () => ({ ...store.imageEdit, commandStatus: "queued",
      job: { jobId: "103", status: "queued", cancelRequested: false, attempts: 0, maxAttempts: 1, message: "排队" } }));
    mocks.imageDetail.mockImplementation(async () => creativeClone(store.imageEdit));
    mocks.freeze.mockImplementation(async () => {
      if (!savedHead.working) throw new Error("fixture has no work");
      const frozen: ContentRevision = { ...savedHead.working, contentBodyId: "61", status: "frozen" };
      savedHead = { ...savedHead, version: String(BigInt(savedHead.version) + 1n), working: null, frozenBodyId: "61" };
      mocks.revision.mockResolvedValue(creativeClone(frozen));
      return creativeClone(frozen);
    });
    app = createApp(defineComponent({ setup() { runtime = useCreativeWorkspaceRuntime(); return () => null; } }));
    // 使用同一Pinia Owner，不替换Runtime的端口或perform。
    app.use(pinia);
    app.provide("shellSession", session);
    host = document.createElement("div");
    document.body.append(host);
    app.mount(host);
    store = useCreativeWorkspaceStore(pinia);
    for (let i = 0; i < 8; i++) await nextTick();
  });
  afterEach(() => { app.unmount(); host.remove(); vi.restoreAllMocks(); });

  async function settlePage() {
    for (let i = 0; i < 12; i++) await nextTick();
  }
  async function mountPage() {
    app.unmount();
    const original = workspaceRuntimeModule.useCreativeWorkspaceRuntime;
    vi.spyOn(workspaceRuntimeModule, "useCreativeWorkspaceRuntime").mockImplementation(() => {
      runtime = original();
      return runtime;
    });
    app = createApp(CreativeWorkspaceRouteView);
    app.use(pinia);
    app.component("RouterLink", RouterLink);
    app.provide("shellSession", session);
    app.mount(host);
    await settlePage();
  }
  function primaryButton() {
    // 新建条件阶段使用面板内唯一的“进入编辑器”，已有作品使用工作区顶部主操作。
    const stepButtons = [...host.querySelectorAll<HTMLButtonElement>(
      ".creative-input-step-actions button",
    )];
    const panelPrimary = stepButtons.find((button) => button.textContent?.includes("进入编辑器"));
    if (panelPrimary) return panelPrimary;
    const button = host.querySelectorAll<HTMLButtonElement>(".creative-header")[1]
      ?.querySelector<HTMLButtonElement>("button");
    if (!button) throw new Error("real workspace primary action is missing");
    return button;
  }

  it("does not let the input panel lock itself while it reports its own busy state", async () => {
    expect(runtime.inputLocked.value).toBe(false);
    runtime.inputBusy.value = true;
    await nextTick();
    expect(runtime.inputLocked.value).toBe(false);
    expect(runtime.locked.value).toBe(true);
    runtime.inputBusy.value = false;
    await nextTick();
    expect(runtime.inputLocked.value).toBe(false);
  });

  it.each((["inspiration", "replica", "material", "independent"] as const).flatMap((method) =>
    (["article", "image"] as const).map((contentType) => ({ method, contentType }))))(
    "keeps general $method/$contentType creation conditions on one page",
    async ({ method, contentType }) => {
      await mountPage();
      store.changeInput(input("general", method, contentType));
      await settlePage();
      expect(host.querySelector("[aria-label='内容形式']")).not.toBeNull();
      expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
      expect(host.querySelector("[aria-label='准备创作内容']")).not.toBeNull();
      expect(host.querySelector("[aria-label='本次要求']")).not.toBeNull();
      expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("进入编辑器");
      expect(host.querySelector(".creative-input-step-actions")?.textContent).not.toContain("下一步");
      expect(host.querySelector(".creative-input-step-actions")?.textContent).not.toContain("上一步");
      primaryButton().click();
      await vi.waitFor(() => expect(mocks.create).toHaveBeenCalledTimes(1));
      expect(mocks.saveBrief).toHaveBeenCalledTimes(1);
      expect(store.panel).toBe("document");
      expect(runtime.preparationOpen.value).toBe(false);
      expect(mocks.prepareInput).not.toHaveBeenCalled();
      expect(mocks.freezeInput).not.toHaveBeenCalled();
      expect(mocks.generationStart).not.toHaveBeenCalled();
    },
  );

  it.each(["inspiration", "replica", "material", "independent"] as const)(
    "keeps social %s creation conditions in three explicit steps",
    async (method) => {
      await mountPage();
      store.changeInput(input("social", method, "article"));
      await settlePage();
      expect(host.querySelector("[aria-label='目标账号']")).not.toBeNull();
      expect(host.querySelector("[aria-label='创作方式']")).toBeNull();
      expect(host.querySelector("[aria-label='准备创作内容']")).toBeNull();
      expect(host.querySelector("[aria-label='内容形式']")).toBeNull();
      expect(host.querySelector("[aria-label='本次要求']")).toBeNull();
      expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("下一步");
      const next = host.querySelector<HTMLButtonElement>(".creative-input-step-actions button");
      expect(next?.disabled).toBe(false);
      next?.click();
      await settlePage();
      expect(host.querySelector("[aria-label='目标账号']")).toBeNull();
      expect(host.querySelector("[aria-label='内容形式']")).not.toBeNull();
      expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
      expect(host.querySelector("[aria-label='准备创作内容']")).toBeNull();
      expect(host.querySelector("[aria-label='本次要求']")).toBeNull();
      expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("下一步");
      host.querySelector<HTMLButtonElement>(".creative-input-step-actions .creative-primary-action")?.click();
      await settlePage();
      expect(host.querySelector("[aria-label='内容形式']")).toBeNull();
      expect(host.querySelector("[aria-label='创作方式']")).toBeNull();
      expect(host.querySelector("[aria-label='准备创作内容']")).not.toBeNull();
      expect(host.querySelector("[aria-label='本次要求']")).not.toBeNull();
      expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("进入编辑器");
      expect(mocks.saveBrief).not.toHaveBeenCalled();
    },
  );

  it("keeps an incomplete general input on the same page without saving", async () => {
    await mountPage();
    store.changeInput({ ...input("general", "independent", "article"), intent: "" });
    await settlePage();
    expect(host.querySelector("[aria-label='内容形式']")).not.toBeNull();
    expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
    expect(host.querySelector("[aria-label='准备创作内容']")?.textContent).toContain("想创作什么");
    expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("进入编辑器");
    primaryButton().click();
    await settlePage();
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
  });

  it("does not advance the real panel while the workspace action lock is held", async () => {
    await mountPage();
    store.changeInput(input("general", "independent", "article"));
    runtime.busy.value = "原操作";
    await settlePage();
    expect(primaryButton().disabled).toBe(true);
    primaryButton().click();
    await settlePage();
    expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("进入编辑器");
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    runtime.busy.value = "";
  });

  it("keeps an existing work's primary action at explicit freeze confirmation, not guided generation", async () => {
    await mountPage();
    const value = input("general", "independent", "article");
    savedHead = workspace(value);
    store.acceptHead(creativeClone(savedHead));
    store.generationIntent = false;
    await settlePage();
    expect(primaryButton().textContent).toBe("保存定稿");
    primaryButton().click();
    await settlePage();
    expect(runtime.confirmation.value?.title).toBe("保存定稿版本？");
    expect(mocks.freeze).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    runtime.answerConfirmation(false);
  });

  it.each(["hotspot", "subscription"] as const)("preserves adopted %s input on the real page without repeating adoption", async (entry) => {
    await mountPage();
    const value = input("general", "inspiration", "article");
    value.entry = "inspiration";
    value.sources = [{ kind: "inspiration", direction: "原方向", adoptionRequestId: "original-adoption",
      ...(entry === "hotspot" ? { hotspotItemId: "73" } : { channelItemId: "73" }) }];
    await adopted(value);
    await settlePage();
    expect(host.querySelector("[aria-label='本次要求']")).not.toBeNull();
    primaryButton().click();
    await vi.waitFor(() => expect(mocks.create).toHaveBeenCalledTimes(1));
    expect(store.input.creationMethod).toBe("inspiration");
    expect(store.input.sources?.[0]?.direction).toBe("原方向");
    expect(mocks.adoptInspiration).not.toHaveBeenCalled();
    expect(mocks.resolveSources).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
    expect(store.panel).toBe("document");
  });

  function input(mode: CreationMode, method: CreationMethod, contentType: "article" | "image"): CreativeBriefInput {
    return {
      entry: "creation", creationMode: mode, creationMethod: method, contentType,
      accountId: mode === "social" ? "12" : null,
      sceneKey: mode === "social" ? contentType === "image" ? "wechat_mp.newspic" : "wechat_mp.article" : null,
      presentationSubtype: contentType === "image" ? "imageGallery" : null, intent: "讲解如何使用AI",
      requirements: mode === "general" ? { audience: "新手", writingStyle: "简明" } : {},
      sources: method === "independent" ? [] : [method === "inspiration"
        ? { kind: "inspiration", hotspotItemId: "73", direction: "帮助普通人理解AI", adoptionRequestId: "original-adoption" }
        : method === "replica" ? { kind: "link", url: "https://example.test/original" }
          : { kind: "material", materialAssetId: "74", role: "requiredFact" }],
    };
  }
  async function adopted(value: CreativeBriefInput, sourceType = "article") {
    savedBrief = brief(value, value.sources?.length ? "71" : null);
    if (value.creationMethod === "replica") savedBrief.preview.input.replicaMethod = {
      mode: "user", method: "自己的创作方法", sourceSnapshotId: "71", sourceSnapshotHash: "s".repeat(64), contextHash: "m".repeat(64),
    };
    mocks.route.query["briefId"] = savedBrief.briefId;
    // 路由定位会触发 Runtime 恢复；等待恢复结束后再注入夹具事实，
    // 避免测试在恢复锁期间直接开始生成。
    await settlePage();
    store.acceptBrief(creativeClone(savedBrief));
    store.sourceSnapshot = snapshot(savedBrief, sourceType);
    return value;
  }
  async function quoted() {
    expect((await runtime.flowActions.beginGeneration()).kind).toBe("waiting");
    expect(runtime.preparationOpen.value).toBe(true);
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    await runtime.freezeInput();
    expect(runtime.generationOpen.value).toBe(true);
    expect(runtime.currentQuote.value).toBe(true);
    expect(mocks.generationStart).not.toHaveBeenCalled();
  }
  function completeCandidate(): ContentRevision {
    if (!savedHead.working || !generated.job) throw new Error("fixture has no generation work");
    const document = creativeClone(savedHead.working.document);
    document.title = "AI入门";
    if (document.contentType === "article" && document.schemaVersion !== 1)
      document.richText = { type: "doc", content: [{ type: "paragraph", content: [{ type: "text", text: "给普通人的AI入门" }] }] };
    if (document.contentType === "image") document.media = [{ role: "gallery", assetId: "101", image: {
      schemaVersion: 1, contentType: "image/png", sizeBytes: 512, width: 1024, height: 1024, checksum: "d".repeat(64),
    } }];
    const candidate: ContentRevision = {
      ...creativeClone(savedHead.working), contentBodyId: "51", status: "candidate", document,
      bodyHash: "e".repeat(64), briefVersionId: "81", baseBodyId: "41",
      generation: { schemaVersion: 1, jobId: generated.job.jobId, commandId: generated.commandId,
        scopeHash: generated.scopeHash, request: creativeClone(generated.request), sourceThinking: [], verificationNotes: [] },
    };
    generated = { ...generated, commandStatus: "succeeded", job: { ...generated.job, status: "completed" },
      outcome: { candidateBodyId: "51", bodyHash: candidate.bodyHash, meteringStatusAtCompletion: "settled" } };
    // appendCandidate 会推进 ContentItem 头版本；候选仍然基于原工作稿，
    // 采用时应使用推进后的当前头版本做 CAS。
    savedHead = { ...savedHead, version: String(BigInt(savedHead.version) + 1n) };
    mocks.revision.mockResolvedValue(creativeClone(candidate));
    mocks.adopt.mockImplementation(async () => {
      savedHead = { ...savedHead, version: String(BigInt(savedHead.version) + 1n),
        working: { ...candidate, status: "working", generation: null } };
      return creativeClone(savedHead);
    });
    return candidate;
  }

  it.each(combinations)("$mode/$method/$contentType saves, reviews and quotes without silently starting", async ({ mode, method, contentType }) => {
    const value = input(mode, method, contentType);
    if (method === "independent") {
      store.changeInput(value);
      store.profile = mode === "social" ? creativeClone(accountProfile) : null;
    } else await adopted(value);
    await quoted();
    expect(store.head?.contentType).toBe(contentType);
    expect(contentWorkspaceRegistry.resolve(store.document)?.kind).toBe(contentType === "image" ? "gallery" : "article");
    expect(store.brief?.preview.accountProfile?.accountId ?? null).toBe(mode === "social" ? "12" : null);
    expect(store.input.requirements?.audience ?? null).toBe(mode === "general" ? "新手" : null);
    expect(mocks.resolveSources).not.toHaveBeenCalled();
    expect(mocks.analysisPrepare).not.toHaveBeenCalled();
    expect(mocks.saveBrief).toHaveBeenCalledTimes(method === "independent" ? 1 : 0);
    await runtime.startGeneration();
    expect(mocks.generationStart).toHaveBeenCalledWith({ workspaceId: "11", commandId: "91", expectedScopeHash: "g".repeat(64) });
    expect(runtime.flow.value.state).toBe("running");
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(mocks.freeze).not.toHaveBeenCalled();
    expect(mocks.push).not.toHaveBeenCalled();
    const candidate = completeCandidate();
    await runtime.refresh();
    expect(runtime.flow.value.state).toBe("candidate");
    expect(mocks.adopt).not.toHaveBeenCalled();
    await runtime.executeMainAction();
    expect(store.selectedRevision?.contentBodyId).toBe(candidate.contentBodyId);
    const adopting = runtime.adoptCandidate();
    expect(runtime.confirmation.value?.okText).toBe("采用");
    runtime.answerConfirmation(true);
    await adopting;
    expect(mocks.adopt).toHaveBeenCalledOnce();
    expect(store.generationIntent).toBe(false);
    expect(runtime.flow.value.state).toBe("editing");
    expect(mocks.freeze).not.toHaveBeenCalled();
    const freezing = runtime.freezeDocument();
    expect(runtime.confirmation.value?.okText).toBe("保存定稿");
    runtime.answerConfirmation(true);
    await freezing;
    expect(runtime.flow.value.state).toBe("frozen");
    expect(store.head?.frozenBodyId).toBe("61");
    await runtime.downloadFrozenWork();
    expect(mocks.exportWork).toHaveBeenCalledWith("11", expect.objectContaining({
      workspaceId: "11", creationAccountId: mode === "social" ? "12" : null,
      creationSceneKey: value.sceneKey, status: "frozen",
    }), expect.any(AbortSignal), expect.any(Function));
    expect(mocks.generationStart).toHaveBeenCalledOnce();
    expect(mocks.generationPrepare).toHaveBeenCalledOnce();
    await runtime.enterDelivery();
    expect(mocks.push).toHaveBeenCalledWith({ path: "/publish/plan", query: { workspaceId: "11", bodyId: "61" } });
  });

  it.each(entryCombinations)("inherits $entry/$mode/$contentType adoption without another adoption or expansion", async ({ entry, mode, contentType }) => {
    const value = input(mode, "inspiration", contentType);
    value.entry = "inspiration";
    if (entry === "subscription") value.sources = [{ kind: "inspiration", channelItemId: "75", direction: "原方向", adoptionRequestId: "original-adoption" }];
    await adopted(value);
    await quoted();
    expect(store.input.creationMethod).toBe("inspiration");
    expect(store.input.creationMode).toBe(mode);
    expect(store.input.accountId).toBe(mode === "social" ? "12" : null);
    expect(store.input.sources?.[0]?.direction).toBe(entry === "subscription" ? "原方向" : "帮助普通人理解AI");
    expect(mocks.adoptInspiration).not.toHaveBeenCalled();
    expect(mocks.resolveSources).not.toHaveBeenCalled();
  });

  it.each(sourceCombinations)("uses readable $sourceType evidence for $contentType without treating the source as an output whitelist", async ({ sourceType, contentType, mode }) => {
    await adopted(input(mode, "inspiration", contentType), sourceType);
    await quoted();
    expect(store.sourceSnapshot?.sources[0]?.sourceType).toBe(sourceType);
    expect(store.input.contentType).toBe(contentType);
    expect(mocks.create.mock.calls[0]?.[0].document.contentType).toBe(contentType);
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("waits for actual source reading and explicit range adoption before any work or quote", async () => {
    const value = input("general", "material", "article");
    savedBrief = brief(value);
    store.acceptBrief(savedBrief);
    mocks.resolveSources.mockResolvedValue({ jobId: "72", status: "queued", briefId: "31", briefVersion: "1",
      snapshotId: null, snapshotHash: null, errorCode: "", message: "读取中" });
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "job" });
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "job" });
    expect(mocks.resolveSources).toHaveBeenCalledOnce();
    store.sourceJob = { ...store.sourceJob!, status: "completed", snapshotId: "71", snapshotHash: "s".repeat(64) };
    store.sourceSnapshot = snapshot(savedBrief);
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "review" });
    expect(mocks.adoptSources).not.toHaveBeenCalled();
    mocks.adoptSources.mockImplementation(async () => {
      savedBrief = { ...savedBrief, version: "2", sourceSnapshotId: "71" }; return creativeClone(savedBrief);
    });
    await runtime.adoptSources();
    expect(mocks.adoptSources).toHaveBeenCalledWith(expect.objectContaining({ snapshotId: "71", snapshotHash: "s".repeat(64) }));
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("separates replica analysis quote, fee acceptance and method review without implicit skip", async () => {
    await adopted(input("social", "replica", "article"));
    savedBrief.preview.input.replicaMethod = null;
    store.acceptBrief(creativeClone(savedBrief));
    mocks.analysisPrepare.mockResolvedValue({ workspaceId: "11", briefId: "31", briefVersion: "1",
      sourceSnapshotId: "71", sourceSnapshotHash: "s".repeat(64), commandId: "93", commandStatus: "awaitingConfirmation",
      confirmedTime: null, scopeHash: "r".repeat(64), maximumQuotaUnits: "2", job: null, quota: null,
      candidate: null, candidateId: null, errorCode: "", errorMessage: "" });
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "confirmation" });
    expect(runtime.analysisOpen.value).toBe(true);
    expect(mocks.analysisStart).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.adoptMethod).not.toHaveBeenCalled();
    runtime.analysisOpen.value = false;
    await runtime.flowActions.beginGeneration();
    expect(mocks.analysisPrepare).toHaveBeenCalledOnce();
    store.replicaAnalysis = { ...store.replicaAnalysis!, commandStatus: "succeeded", candidateId: "94",
      job: { jobId: "95", status: "completed", cancelRequested: false, attempts: 1, maxAttempts: 1, message: "已完成" },
      candidate: { sourceFacts: [], sourceOpinions: [], method: { angle: "切入", structure: "结构", rhythm: "节奏", expression: "表达" },
        originalBrief: "原文摘要", uncertainties: [] } };
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "review" });
    expect(mocks.analysisAdopt).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
  });

  it("returns the actual saved double version under the outer busy lock and freezes precisely that head", async () => {
    await adopted(input("general", "independent", "article"));
    savedHead = workspace(store.input);
    store.acceptHead(creativeClone(savedHead));
    store.generationIntent = false;
    store.document.title = "人工标题";
    await runtime.flowActions.saveFrozenWork();
    expect(mocks.save).toHaveBeenCalledOnce();
    expect(mocks.freeze).toHaveBeenCalledWith({ workspaceId: "11", contentItemId: "21", expectedVersion: "2",
      contentBodyId: "41", expectedBodyVersion: "2", expectedBodyHash: "b".repeat(64) });
    expect(store.head?.working).toBeNull();
    expect(runtime.flow.value.state).toBe("frozen");
    await runtime.enterDelivery();
    expect(mocks.push).toHaveBeenCalledWith({ path: "/publish/plan", query: { workspaceId: "11", bodyId: "61" } });
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("does not freeze, quote or resubmit after an uncertain document save", async () => {
    await adopted(input("general", "independent", "article"));
    savedHead = workspace(store.input);
    store.acceptHead(creativeClone(savedHead));
    store.document.title = "未确认保存";
    mocks.save.mockRejectedValueOnce(new Error("response lost"));
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "recovery" });
    await runtime.flowActions.beginGeneration();
    expect(mocks.save).toHaveBeenCalledOnce();
    expect(mocks.freezeInput).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    expect(mocks.freeze).not.toHaveBeenCalled();
  });

  it("rejects duplicate clicks and ignores a late Brief response after a workspace change", async () => {
    store.changeInput(input("general", "independent", "article"));
    const delayed = deferred<CreativeBriefSnapshot>();
    mocks.saveBrief.mockReturnValueOnce(delayed.promise);
    const first = runtime.flowActions.beginGeneration();
    expect(["waiting", "blocked"]).toContain((await runtime.flowActions.beginGeneration()).kind);
    await vi.waitFor(() => expect(mocks.saveBrief).toHaveBeenCalledOnce());
    session.value.activeWorkspaceId = "22";
    delayed.resolve(brief(input("general", "independent", "article")));
    expect((await first).kind).toBe("blocked");
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    expect(mocks.create).not.toHaveBeenCalled();
    expect(store.brief).toBeNull();
  });

  it("clears a rejected Brief mutation and rolls back its request locator", async () => {
    store.changeInput(input("general", "independent", "article"));
    const rejected = Object.assign(new Error("创作条件不完整"), { code: 15003, status: 200 });
    mocks.saveBrief.mockRejectedValueOnce(rejected);

    expect((await runtime.flowActions.beginGeneration()).kind).toBe("blocked");
    expect(runtime.pendingLabel.value).toBe("");
    expect(runtime.pendingReadOnly.value).toBe(false);
    expect(runtime.recoveryPending.value).toBe(false);
    expect(mocks.route.query["briefRequestId"]).toBeUndefined();
    expect(mocks.route.query["briefId"]).toBeUndefined();
    expect(store.brief).toBeNull();
    expect(mocks.error).toHaveBeenCalledWith("创作条件不完整");
  });

  it("keeps the original Brief request locator when the mutation result is unknown", async () => {
    store.changeInput(input("general", "independent", "article"));
    mocks.saveBrief.mockRejectedValueOnce(new Error("response lost"));

    expect((await runtime.flowActions.beginGeneration()).kind).toBe("waiting");
    expect(runtime.pendingLabel.value).toBe("保存条件");
    expect(runtime.pendingReadOnly.value).toBe(false);
    expect(runtime.recoveryPending.value).toBe(true);
    expect(mocks.route.query["briefRequestId"]).toMatch(/^[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}$/);
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
  });

  it("invalidates the original quote after a local edit without starting or repricing it", async () => {
    await adopted(input("general", "independent", "article"));
    await quoted();
    store.document.title = "后来修改";
    expect(runtime.currentQuote.value).toBe(false);
    await runtime.startGeneration();
    expect(mocks.generationStart).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).toHaveBeenCalledOnce();
  });

  it("retains a completed candidate after the manual base changed without permitting adoption", async () => {
    await adopted(input("general", "independent", "article"));
    await quoted();
    await runtime.startGeneration();
    completeCandidate();
    await runtime.refresh();
    await runtime.executeMainAction();
    savedHead = { ...savedHead, version: "9", working: { ...savedHead.working!, bodyVersion: "9", bodyHash: "h".repeat(64) } };
    store.acceptHead(creativeClone(savedHead));
    expect(runtime.selectedCandidateCurrent.value).toBe(false);
    await runtime.adoptCandidate();
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(store.selectedRevision?.status).toBe("candidate");
    expect(mocks.generationStart).toHaveBeenCalledOnce();
    runtime.retainOriginalWork();
    expect(runtime.flow.value.state).toBe("editing");
  });

  it("quotes a single gallery position from the saved double version without starting or adopting", async () => {
    const value = input("general", "independent", "image");
    savedHead = workspace(value);
    store.acceptHead(creativeClone(savedHead));
    store.document.title = "人工修改的图集标题";
    const documentKey = creativeDocumentKey(store.document);
    const target = { operation: "appendGallery", role: "gallery" } as const;

    expect((await runtime.prepareImageEdit(target, "新图片", 1024, 1024, false, documentKey))?.kind).toBe("waiting");
    expect(mocks.save).toHaveBeenCalledOnce();
    expect(mocks.imagePrepare).toHaveBeenCalledWith(expect.objectContaining({
      workspaceId: "11", contentItemId: "21", contentBodyId: "41", expectedItemVersion: "2",
      expectedBodyVersion: "2", expectedBodyHash: "b".repeat(64), target, useSourceAsReference: false,
    }));
    expect(mocks.imageStart).not.toHaveBeenCalled();
    expect(mocks.imageAdopt).not.toHaveBeenCalled();
    expect(store.imageEdit?.commandId).toBe("102");
    expect(mocks.route.query["imageEditCommandId"]).toBe("102");
    await runtime.startImageEdit();
    expect(mocks.imageStart).toHaveBeenCalledWith({ workspaceId: "11", commandId: "102",
      expectedScopeHash: "e".repeat(64) });
    expect(mocks.imageAdopt).not.toHaveBeenCalled();
  });

  it("routes the mounted gallery tool into an explicit prompt before any charged action", async () => {
    await mountPage();
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    store.panel = "document";
    await settlePage();
    const button = host.querySelector<HTMLButtonElement>(".gallery-image-action");
    expect(button).not.toBeNull();
    button?.click();
    await settlePage();
    expect(document.querySelector<HTMLTextAreaElement>("[aria-label='图片创作要求']")).not.toBeNull();
    expect(mocks.imagePrepare).not.toHaveBeenCalled();
    expect(mocks.imageStart).not.toHaveBeenCalled();
    expect(mocks.imageAdopt).not.toHaveBeenCalled();
  });

  it.each([
    { contentType: "article", selector: ".article-cover-action", target: { operation: "setCover", role: "cover" } },
    { contentType: "article", selector: ".article-insert-action", target: {
      operation: "insertInline", role: "inline", afterBlockIndex: 0 } },
    { contentType: "article", selector: ".article-replace-action", target: {
      operation: "replaceInline", role: "inline", nodePath: [0, 0], sourceAssetId: "501" } },
    { contentType: "image", selector: ".gallery-image-action", target: {
      operation: "appendGallery", role: "gallery" } },
    { contentType: "image", selector: ".gallery-replace-action", target: {
      operation: "replaceGallery", role: "gallery", mediaIndex: 0, sourceAssetId: "502" } },
  ] as const)("sends $selector through the mounted workspace to the image prepare API", async ({ contentType, selector, target }) => {
    await mountPage();
    savedHead = workspace(input("general", "independent", contentType));
    store.acceptHead(creativeClone(savedHead));
    store.panel = "document";
    await settlePage();
    const action = host.querySelector<HTMLButtonElement>(selector);
    expect(action).not.toBeNull();
    action?.click();
    await settlePage();
    const prompt = document.querySelector<HTMLTextAreaElement>("[aria-label='图片创作要求']");
    expect(prompt).not.toBeNull();
    prompt!.value = "新图片";
    prompt!.dispatchEvent(new Event("input", { bubbles: true }));
    await settlePage();
    const quote = [...document.querySelectorAll<HTMLButtonElement>("button")]
      .find((button) => button.textContent?.trim() === "查看费用" && !button.disabled);
    expect(quote).toBeDefined();
    quote?.click();
    await vi.waitFor(() => expect(mocks.imagePrepare).toHaveBeenCalledOnce());
    expect(mocks.imagePrepare.mock.calls[0]?.[0]).toEqual(expect.objectContaining({ target,
      contentItemId: savedHead.contentItemId, contentBodyId: savedHead.working?.contentBodyId }));
    expect(mocks.imageStart).not.toHaveBeenCalled();
    expect(mocks.imageAdopt).not.toHaveBeenCalled();
  });

  it("recovers an uncertain image quote by requestId without another prepare", async () => {
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    mocks.imagePrepare.mockRejectedValueOnce(new Error("response lost"));
    mocks.imageRecover.mockImplementation(async ({ requestId }: { requestId: string }) => ({
      observed: true, edit: imageQuote({ ...mocks.imagePrepare.mock.calls[0]?.[0], requestId } as ImageEditIntent),
    }));
    const target = { operation: "appendGallery", role: "gallery" } as const;

    expect((await runtime.prepareImageEdit(target, "新图片", 1024, 1024, false,
      creativeDocumentKey(store.document)))?.kind).toBe("waiting");
    const original = mocks.imagePrepare.mock.calls[0]?.[0] as ImageEditIntent;
    expect(mocks.route.query["imageEditRequestId"]).toBe(original.requestId);
    expect(store.imageEdit).toBeNull();
    expect(mocks.imageStart).not.toHaveBeenCalled();
    expect(runtime.pendingReadOnly.value).toBe(true);
    await runtime.retryPending();
    expect(mocks.imagePrepare).toHaveBeenCalledOnce();
    expect(mocks.imageRecover).toHaveBeenCalledWith(expect.objectContaining({ requestId: original.requestId }),
      expect.anything());
    expect(mocks.route.query["imageEditCommandId"]).toBe("102");
    expect(runtime.pendingReadOnly.value).toBe(false);
  });

  it("checks the original command after an uncertain image start without starting again", async () => {
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    await runtime.prepareImageEdit({ operation: "appendGallery", role: "gallery" }, "新图片", 1024, 1024,
      false, creativeDocumentKey(store.document));
    mocks.imageStart.mockRejectedValueOnce(new Error("response lost"));
    await runtime.startImageEdit();
    expect(runtime.pendingReadOnly.value).toBe(true);
    const recovered = { ...store.imageEdit!, commandStatus: "queued", job: {
      jobId: "103", status: "queued", cancelRequested: false, attempts: 0, maxAttempts: 1, message: "排队",
    } };
    mocks.imageDetail.mockResolvedValueOnce(creativeClone(recovered));
    await runtime.retryPending();
    expect(mocks.imageStart).toHaveBeenCalledOnce();
    expect(mocks.imageDetail).toHaveBeenCalledWith(expect.objectContaining({ commandId: "102" }), expect.anything());
    expect(store.imageEdit?.job?.jobId).toBe("103");
  });

  it("checks the original candidate after an uncertain image adoption without adopting again", async () => {
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    await runtime.prepareImageEdit({ operation: "appendGallery", role: "gallery" }, "新图片", 1024, 1024,
      false, creativeDocumentKey(store.document));
    store.imageEdit = { ...store.imageEdit!, commandStatus: "succeeded", candidate: {
      candidateId: "104", generatedAssetId: "105", documentHash: "d".repeat(64),
      document: creativeClone(store.document), adoptedBodyId: null,
    } };
    mocks.imageAdopt.mockRejectedValueOnce(new Error("response lost"));
    const pending = runtime.adoptImageEdit();
    await nextTick();
    runtime.answerConfirmation(true);
    await pending;
    expect(runtime.pendingReadOnly.value).toBe(true);
    const recovered = { ...store.imageEdit!, candidate: { ...store.imageEdit!.candidate!, adoptedBodyId: "106" } };
    mocks.imageDetail.mockResolvedValueOnce(creativeClone(recovered));
    await runtime.retryPending();
    expect(mocks.imageAdopt).toHaveBeenCalledOnce();
    expect(mocks.imageDetail).toHaveBeenCalledWith(expect.objectContaining({ commandId: "102" }), expect.anything());
    expect(store.imageEdit?.candidate?.adoptedBodyId).toBe("106");
  });

  it("shows only a download path when the original image asset has no candidate", async () => {
    await mountPage();
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    await runtime.prepareImageEdit({ operation: "appendGallery", role: "gallery" }, "新图片", 1024, 1024,
      false, creativeDocumentKey(store.document));
    store.imageEdit = { ...store.imageEdit!, commandStatus: "failed", generatedAssetId: "105", candidate: null,
      job: { jobId: "103", status: "failed", cancelRequested: false, attempts: 1, maxAttempts: 1, message: "等待核对" } };
    store.panel = "document";
    await settlePage();
    expect(host.textContent).toContain("候选尚未就绪");
    expect(host.textContent).toContain("下载生成图片");
    expect(host.textContent).not.toContain("采用候选");
    expect(mocks.imagePrepare).toHaveBeenCalledOnce();
    expect(mocks.imageStart).not.toHaveBeenCalled();
    expect(mocks.imageAdopt).not.toHaveBeenCalled();
  });

  it("does not attach a late image quote to another workspace", async () => {
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    const delayed = deferred<ImageEditPreparation>();
    mocks.imagePrepare.mockReturnValueOnce(delayed.promise);
    const target = { operation: "appendGallery", role: "gallery" } as const;
    const pending = runtime.prepareImageEdit(target, "新图片", 1024, 1024, false,
      creativeDocumentKey(store.document));
    await vi.waitFor(() => expect(mocks.imagePrepare).toHaveBeenCalledOnce());
    const original = mocks.imagePrepare.mock.calls[0]?.[0] as ImageEditIntent;
    session.value.activeWorkspaceId = "22";
    await nextTick();
    delayed.resolve(imageQuote(original));
    await pending;
    expect(store.imageEdit).toBeNull();
    expect(mocks.route.query["imageEditCommandId"]).toBeUndefined();
    expect(mocks.imageStart).not.toHaveBeenCalled();
  });

  it("keeps an image candidate reviewable but refuses adoption after the working base changed", async () => {
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    const target = { operation: "appendGallery", role: "gallery" } as const;
    await runtime.prepareImageEdit(target, "新图片", 1024, 1024, false, creativeDocumentKey(store.document));
    store.imageEdit = { ...store.imageEdit!, commandStatus: "succeeded", candidate: {
      candidateId: "104", generatedAssetId: "105", documentHash: "d".repeat(64),
      document: creativeClone(store.document), adoptedBodyId: null,
    } };
    savedHead = { ...savedHead, version: "9", working: {
      ...savedHead.working!, bodyVersion: "9", bodyHash: "f".repeat(64),
    } };
    store.acceptHead(creativeClone(savedHead));

    expect(runtime.imageEditCurrent.value).toBe(false);
    expect(store.imageEdit.candidate?.candidateId).toBe("104");
    await runtime.adoptImageEdit();
    expect(mocks.imageAdopt).not.toHaveBeenCalled();
    expect(mocks.imagePrepare).toHaveBeenCalledOnce();
  });

  it("opens an existing work in edit mode and restores only the original locator without any generation", async () => {
    savedBrief = brief(input("general", "independent", "article"));
    savedHead = workspace(savedBrief.preview.input);
    mocks.route.query["briefId"] = "31";
    mocks.route.query["itemId"] = "21";
    await runtime.restore();
    expect(store.generationIntent).toBe(false);
    expect(runtime.flow.value.state).toBe("editing");
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });
});
