// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick, reactive, ref } from "vue";
import type { Ref } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter, RouterLink, RouterView } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AccountProfileSnapshot } from "@/features/account";
import type { PublishCapabilityDetail } from "@/features/publish";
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
import { parseTailConfigFromNotes } from "../wechat-article/lib/tailConfig";
import { useCreativeWorkspaceRuntime } from "./useCreativeWorkspaceRuntime";
import * as workspaceRuntimeModule from "./useCreativeWorkspaceRuntime";
import CreativeWorkspaceRouteView from "../ui/CreativeWorkspaceRouteView.vue";

const mocks = vi.hoisted(() => ({
  route: { query: {} as Record<string, string>, fullPath: "/creation" },
  replace: vi.fn(), push: vi.fn(),
  saveBrief: vi.fn(), getBrief: vi.fn(), adoptInspiration: vi.fn(), adoptMethod: vi.fn(),
  resolveSources: vi.fn(), resolution: vi.fn(), snapshot: vi.fn(), adoptSources: vi.fn(),
  prepareInput: vi.fn(), freezeInput: vi.fn(), inputVersion: vi.fn(),
  create: vi.fn(), save: vi.fn(), workspace: vi.fn(), revision: vi.fn(), freeze: vi.fn(), reopen: vi.fn(), adopt: vi.fn(),
  generationPrepare: vi.fn(), generationStart: vi.fn(), generationDetail: vi.fn(),
  analysisPrepare: vi.fn(), analysisStart: vi.fn(), analysisDetail: vi.fn(), analysisAdopt: vi.fn(),
  imagePrepare: vi.fn(), imageStart: vi.fn(), imageDetail: vi.fn(), imageRecover: vi.fn(), imageAdopt: vi.fn(),
  contentEditAvailability: vi.fn(),
  error: vi.fn(), warning: vi.fn(), openDelivery: vi.fn(),
  exportWork: vi.fn(),
  accountIdentity: vi.fn(), accountProfile: vi.fn(), saveAccountProfile: vi.fn(),
  pagePlatforms: vi.fn(), pageAccounts: vi.fn(), capability: vi.fn(), imageCanvases: vi.fn(),
  modelPreview: vi.fn(), routeLeave: vi.fn(), liveRouter: false,
  pollTask: vi.fn<() => Promise<void>>(),
  workbenchReviewStart: vi.fn(), workbenchReviewDetail: vi.fn(),
}));
function routeTarget(target: { path: string; query?: Record<string, unknown> }) {
  const query = Object.fromEntries(Object.entries(target.query ?? {}).filter(([, value]) => value != null)
    .map(([key, value]) => [key, String(value)]));
  return { query, fullPath: `${target.path}?${new URLSearchParams(query).toString()}` };
}
vi.mock("vue-router", async (importOriginal) => {
  const original = await importOriginal<typeof import("vue-router")>();
  const { defineComponent: component, h } = await import("vue");
  return {
    ...original,
    RouterLink: component({ setup: (_, { slots }) => () => h("a", slots["default"]?.()) }),
    useRoute: () => mocks.liveRouter ? original.useRoute() : mocks.route,
    useRouter: () => mocks.liveRouter ? original.useRouter()
      : { replace: mocks.replace, push: mocks.push, resolve: routeTarget },
    onBeforeRouteLeave: (guard: Parameters<typeof original.onBeforeRouteLeave>[0]) => {
      mocks.routeLeave(guard);
      if (mocks.liveRouter) original.onBeforeRouteLeave(guard);
    },
    onBeforeRouteUpdate: (guard: Parameters<typeof original.onBeforeRouteUpdate>[0]) => {
      if (mocks.liveRouter) original.onBeforeRouteUpdate(guard);
    },
  };
});
vi.mock("@vueuse/core", async (importOriginal) => {
  const original = await importOriginal<typeof import("@vueuse/core")>();
  const { ref: makeRef } = await import("vue");
  return {
    ...original,
    useEventListener: vi.fn(), useOnline: () => makeRef(true), useDocumentVisibility: () => makeRef("visible"),
    useTimeoutPoll: (run: () => Promise<void>) => ({
      pause: vi.fn(), resume: () => { mocks.pollTask.mockImplementation(run); },
    }),
    useTimeoutFn: () => ({ start: vi.fn(), stop: vi.fn(), isPending: makeRef(false) }),
  };
});
vi.mock("../ui/CreativeArticleDocument.vue", async () => {
  const { defineComponent: component, h } = await import("vue");
  return { default: component({ emits: ["editImage"], setup(_, { emit, slots, expose }) {
    expose({ openDelivery: mocks.openDelivery });
    return () => h("div", [
      slots["actions"]?.(),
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
vi.mock("@/features/account/api/account-directory.api", async (importOriginal) => ({
  ...await importOriginal<typeof import("@/features/account/api/account-directory.api")>(),
  pagePlatformAccounts: mocks.pageAccounts,
  pageWorkspacePlatforms: mocks.pagePlatforms,
}));
vi.mock("@/features/account", async (importOriginal) => {
  const { ref: makeRef } = await import("vue");
  return {
    ...await importOriginal<typeof import("@/features/account")>(),
    pagePlatformAccounts: mocks.pageAccounts,
    pageWorkspacePlatforms: mocks.pagePlatforms,
    getPlatformAccountIdentity: mocks.accountIdentity,
    getAccountProfileSnapshot: mocks.accountProfile,
    saveAccountProfile: mocks.saveAccountProfile,
    useAccountProfileDomains: () => ({ options: makeRef([{ label: "教育", value: "教育" }]),
      error: makeRef(false), loading: makeRef(false), reload: vi.fn() }),
  };
});
vi.mock("@/features/publish", async (importOriginal) => ({
  ...await importOriginal<typeof import("@/features/publish")>(),
  getPublishCapability: mocks.capability,
}));
vi.mock("../lib/frozen-work-export", () => ({ exportFrozenWork: mocks.exportWork }));
vi.mock("../api/creative-record.api", () => ({ listCreativeRecords: vi.fn() }));
vi.mock("../api/creative-recovery.api", () => ({ recoverCreativeRequests: vi.fn() }));
vi.mock("../api/creative-brief.api", () => ({
  saveCreativeBrief: mocks.saveBrief, getCreativeBrief: mocks.getBrief,
  adoptCreativeInspiration: mocks.adoptInspiration, adoptCreativeReplicaMethod: mocks.adoptMethod,
  getCreativeImageCanvases: mocks.imageCanvases,
}));
vi.mock("../api/creative-source.api", () => ({
  resolveCreativeSources: mocks.resolveSources, getCreativeSourceResolution: mocks.resolution,
  getCreativeSourceSnapshot: mocks.snapshot, adoptCreativeSources: mocks.adoptSources,
}));
vi.mock("../api/creative-brief-version.api", () => ({
  prepareCreativeBrief: mocks.prepareInput, freezeCreativeBrief: mocks.freezeInput,
  getCreativeBriefVersion: mocks.inputVersion,
}));
vi.mock("../api/creation-model.api", () => ({ getDefaultCreationModel: mocks.modelPreview }));
vi.mock("../api/content-workbench-review.api", () => ({
  startWorkbenchReview: mocks.workbenchReviewStart, getWorkbenchReview: mocks.workbenchReviewDetail,
}));
vi.mock("../api/content-revision.api", () => ({
  createContentRevision: mocks.create, saveContentRevision: mocks.save,
  getContentRevisionWorkspace: mocks.workspace, getContentRevision: mocks.revision,
  freezeContentRevision: mocks.freeze, adoptContentRevision: mocks.adopt,
  listContentRevisions: vi.fn(async () => ({ records: [], totalCount: 0 })),
  getContentQualityReport: vi.fn(), reopenContentRevision: mocks.reopen, copyContentRevision: vi.fn(),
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
  mediaPreferences: null,
  positioning: null, audience: null, domain: null, languageTag: null, writingPersona: null,
  writingStyle: null, visualStyle: null, tone: null, notes: null, topics: null,
  avoidTerms: null, mustPreserve: null, widthPx: null, heightPx: null, imageCount: null,
        requestTranscript: null,
        targetWords: null,
        paragraphCount: null,
        articleImageCount: null,
};
const accountProfile: AccountProfileSnapshot = {
  workspaceId: "11", accountId: "12", identityVersion: 3, profileVersion: 2, schemaVersion: 1, source: "userConfirmed",
  profile: { positioning: "AI教育", domain: "教育", topics: ["AI"], audience: "退休读者", languageTag: "zh-CN",
    writingPersona: "教师", writingStyle: "清晰", visualStyle: "明亮", constraints: {
      tone: "平实", notes: "", avoidTerms: [], mustPreserve: [],
    } },
};
const accountCapability: PublishCapabilityDetail = {
  workspaceId: "11", accountId: "12", platformKey: "wechat_mp", platformVersion: "1", accountVersion: "1",
  identityVersion: 3, authVersion: 1, credentialVersion: null, evaluatedAt: "2026-10-22T00:00:00Z",
  directoryBlockers: [], content: null,
  creationForms: (["article", "image"] as const).map((contentType) => ({
    contentType, productionImplemented: true, canCreate: true, blockedReasons: [],
  })),
  records: (["article", "image"] as const).map((contentType) => ({
    sceneKey: contentType === "article" ? "wechat_mp.article.draft" : "wechat_mp.newspic.draft",
    name: contentType === "article" ? "公众号文章" : "公众号贴图", contentType,
    presentationSubtype: contentType === "image" ? "imageGallery" : null,
    deliveryMode: "serverApi", deliveryAction: "saveDraft", successMeaning: "draftSaved", disabled: false,
    sceneVersion: "1", ruleBundleId: null, ruleVersionNo: null, ruleHash: null, ruleAdapterKey: null, adapter: null,
    canCreate: true, canPrepare: false, canSubmit: false,
    create: { status: "ready", blockedReasons: [], conditions: [] },
    prepare: { status: "conditional", blockedReasons: [], conditions: [] },
    submit: { status: "conditional", blockedReasons: [], conditions: [] },
  })),
  totalCount: 2,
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
    mocks.liveRouter = false;
    // resetAllMocks 会清掉工厂内 vi.fn 的实现；每个用例都必须重新声明
    // 内容创作页初始化所依赖的只读能力查询，否则页面会被误判为不可用。
    mocks.contentEditAvailability.mockResolvedValue({ available: true });
    mocks.pageAccounts.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.pagePlatforms.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.accountIdentity.mockResolvedValue({
      id: "12", workspaceId: "11", identityVersion: 3, name: "原账号", platformKey: "wechat_mp", externalAccountId: "original",
    });
    mocks.accountProfile.mockImplementation(async () => creativeClone(accountProfile));
    mocks.capability.mockImplementation(async () => creativeClone(accountCapability));
    mocks.imageCanvases.mockResolvedValue({ options: [{ widthPx: 1024, heightPx: 1024 }] });
    mocks.modelPreview.mockImplementation(async ({ role }: { role: string }) => ({
      role, source: "managed", configurationId: "16", configurationVersion: "1", configurationHash: "model-hash",
      name: role === "image" ? "托管图片模型" : "托管文字模型", model: "test-model", protocol: "text.openai",
      configurationReady: true, generationReady: true, reason: "configured", dataHandlingNotice: "测试模型条件",
      textPrice: { schemaVersion: 1, inputUnitsPerMillion: "1", cachedInputUnitsPerMillion: null,
        outputUnitsPerMillion: "2", maximumQuotaUnits: "10", responseModels: [] }, imagePrice: null,
    }));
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
  afterEach(() => { app.unmount(); host.remove(); vi.restoreAllMocks(); vi.useRealTimers(); });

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
    // 条件阶段使用面板主操作，已有作品在编辑器使用工作区顶部主操作。
    const stepButtons = [...host.querySelectorAll<HTMLButtonElement>(
      ".creative-input-step-actions button",
    )];
    const panelPrimary = stepButtons.find((button) => /AI创作|进入编辑器/.test(button.textContent ?? ""));
    if (panelPrimary && (store.panel === "conditions" || !store.head)) return panelPrimary;
    const button = host.querySelector<HTMLButtonElement>("[data-testid='workspace-main-action']");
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
      store.changeInput({ ...input("general", method, contentType), ...(method === "independent" ? { intent: "" } : {}) });
      await settlePage();
      expect(host.querySelector("[aria-label='内容形式']")).not.toBeNull();
      expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
      expect(Boolean(host.querySelector('textarea[aria-label="创作想法"]'))).toBe(method !== "independent");
      expect(Boolean(host.querySelector("[aria-label='本次采用的创作条件']"))).toBe(method !== "independent");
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

  async function mountSocialLaunch() {
    mocks.route.query = reactive({ launchMode: "social", launchAccountId: "12" });
    mocks.route.fullPath = "/creation?launchMode=social&launchAccountId=12";
    await mountPage();
    await vi.waitFor(() => expect(store.input.accountId).toBe("12"));
    await settlePage();
  }
  function field(label: string) {
    const element = host.querySelector<HTMLInputElement | HTMLTextAreaElement>(`[aria-label="${label}"]`);
    if (!element) throw new Error(`Missing input: ${label}`);
    return element;
  }
  async function fillField(label: string, value: string) {
    const element = field(label);
    element.value = value;
    element.dispatchEvent(new Event("input", { bubbles: true }));
    await settlePage();
  }
  async function selectField(label: string, optionText: string) {
    field(label).dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    await settlePage();
    const option = [...document.querySelectorAll<HTMLElement>('[role="option"]')].find((item) => item.textContent?.trim() === optionText)!;
    option.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    await settlePage();
  }
  function namedButton(name: string) {
    const button = [...host.querySelectorAll<HTMLButtonElement>("button")]
      .find((element) => element.textContent?.trim() === name || element.querySelector("strong")?.textContent === name);
    if (!button) throw new Error(`Missing button: ${name}`);
    return button;
  }
  function contentButton(name: string) {
    const button = [...host.querySelectorAll<HTMLButtonElement>("[aria-label='内容形式'] button")]
      .find((element) => element.querySelector("strong")?.textContent === name);
    if (!button) throw new Error(`Missing content option: ${name}`);
    return button;
  }

  it.each(["inspiration", "replica", "material"] as const)(
    "keeps social %s creation on one page after verifying the launch account",
    async (method) => {
      await mountSocialLaunch();
      store.changeInput(input("social", method, "article"));
      await settlePage();
      expect(host.textContent).toContain("原账号");
      const methodInput = host.querySelector('[aria-label="创作方式"] .creative-method-input');
      expect(methodInput?.querySelector('[aria-label="必填"]')?.textContent).toBe("*");
      expect(methodInput?.querySelector('h2')).toBeNull();
      expect(host.querySelector('textarea[aria-label="创作想法"]')?.hasAttribute("required")).toBe(false);
      expect(host.textContent).not.toContain("给谁创作");
      expect(host.querySelector(".platform-grid-vue")).toBeNull();
      expect(host.querySelector(".creative-step-heading")).toBeNull();
      expect(host.querySelector("[aria-label='内容形式']")).not.toBeNull();
      expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
      expect(host.querySelector(`[aria-label="${{ inspiration: '灵感来源', replica: '参考原文', material: '创作资料' }[method]}"]`)).not.toBeNull();
      expect(host.querySelector("[aria-label='本次采用的创作条件']")).not.toBeNull();
      expect(host.querySelector("[aria-label='本次内容领域']")).toBeNull();
      expect(host.textContent).not.toContain("已沿用账号画像与默认值");
      expect(host.querySelector(".creative-input-step-actions")?.textContent).toContain("AI创作");
      expect(host.querySelector(".creative-input-step-actions")?.textContent).not.toContain("下一步");
      expect(host.querySelector(".creative-input-step-actions")?.textContent).not.toContain("上一步");
      mocks.resolveSources.mockResolvedValue({ jobId: "72", status: "queued", briefId: "31", briefVersion: "1",
        snapshotId: null, snapshotHash: null, errorCode: "", message: "读取中" });
      primaryButton().click();
      await vi.waitFor(() => expect(mocks.resolveSources).toHaveBeenCalledOnce());
      expect(mocks.prepareInput).not.toHaveBeenCalled();
      expect(mocks.saveBrief).toHaveBeenCalledTimes(1);
      expect(mocks.saveBrief).toHaveBeenCalledWith(expect.objectContaining({
        expectedIdentityVersion: 3, expectedProfileVersion: 2,
        input: expect.objectContaining({ accountId: "12", creationMethod: method }),
      }));
      expect(store.panel).toBe("document");
      expect(mocks.create).toHaveBeenCalledOnce();
      expect(mocks.freezeInput).not.toHaveBeenCalled();
      expect(mocks.generationStart).not.toHaveBeenCalled();
      expect(host.querySelector("[aria-label='AI 生成服务']")).toBeNull();
    },
  );

  it("defaults to basic settings without copying inherited profile fields into this creation", async () => {
    await mountSocialLaunch();
    contentButton("公众号").click();
    await settlePage();
    const original = creativeClone(store.input);
    expect(namedButton("简易模式").getAttribute("aria-pressed")).toBe("true");
    for (const label of ["本次内容领域", "常写主题", "本次账号定位", "已有段落目标", "本次文章结构", "本次语言", "必须包含", "不要出现"])
      expect(host.querySelector(`[aria-label="${label}"]`)).toBeNull();
    expect(host.querySelector("[aria-label='文章篇幅']")).not.toBeNull();
    expect(host.querySelector('[aria-label="本次目标受众"]')).toBeNull();
    namedButton("专业模式").click();
    await settlePage();
    expect(field("本次目标受众").value).toBe("退休读者");
    expect(field("本次表达语气").value).toBe("平实");
    expect(host.querySelector('[aria-label="本次账号定位"]')).toBeNull();
    namedButton("简易模式").click();
    await settlePage();
    expect(store.input).toEqual(original);
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("preserves professional overrides and custom length when returning to basic mode and preparing creation", async () => {
    await mountSocialLaunch();
    await adopted({ ...input("social", "material", "article"), requirements: { paragraphCount: 6 } });
    mocks.saveBrief.mockImplementation(async ({ input }: { input: CreativeBriefInput }) => {
      savedBrief = brief(input, "71");
      return creativeClone(savedBrief);
    });
    namedButton("专业模式").click();
    await settlePage();
    await selectField("文章篇幅", "自定义字数");
    await fillField("自定义字数", "1800");
    await fillField("指定段数", "8");
    await fillField("来源呈现", "文内标注");
    await fillField("正文配图数量", "3");
    namedButton("简易模式").click();
    await settlePage();
    const dialog = document.querySelector('[role="dialog"]')!;
    [...dialog.querySelectorAll('button')].find(b => b.textContent?.trim() === '切换到简易模式')!.click();
    await settlePage();
    expect(field('自定义字数').value).toBe('1800');
    expect(host.textContent).not.toContain("本次调整已生效");
    expect(host.querySelector("[aria-label='段落要求']")).toBeNull();
    expect(host.querySelector('[aria-label="其他要求"]')).toBeNull();
    expect(host.querySelector('[aria-label="其他写作要求"]')).toBeNull();
    expect(store.input.requirements).toEqual({ targetWords: 1800, articleImageCount: 3 });
    primaryButton().click();
    await vi.waitFor(() => expect(mocks.generationPrepare).toHaveBeenCalledOnce());
    expect(mocks.saveBrief).toHaveBeenCalledWith(expect.objectContaining({
      input: expect.objectContaining({ requirements: expect.objectContaining({
        targetWords: 1800, articleImageCount: 3,
      }) }),
    }));
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("inherits article tail defaults, preserves prose requirements, and freezes only this creation's changes", async () => {
    const profile = creativeClone(accountProfile);
    profile.profile.constraints.notes = "保留真实数据\n文末关注提示：开启\n关注提示文案：关注账号获取更新\n文末风险提示：自动\n风险提示文案：仅供参考";
    mocks.accountProfile.mockResolvedValue(profile);
    await mountSocialLaunch();
    await adopted(input("social", "material", "article"), "article", profile);
    mocks.saveBrief.mockImplementation(async ({ input }: { input: CreativeBriefInput }) => {
      savedBrief = brief(input, "71");
      savedBrief.preview.accountProfile = profile;
      return creativeClone(savedBrief);
    });
    await settlePage();
    const followSwitch = () => host.querySelector<HTMLButtonElement>('[role="switch"][aria-label="关注提示"]')!;
    expect(followSwitch().getAttribute("aria-checked")).toBe("true");
    expect(field("关注提示文案").value).toBe("关注账号获取更新");
    await fillField("关注提示文案", "每周看新案例");
    expect(host.querySelector('[aria-label="风险提示文案"]')).toBeNull();
    followSwitch().click();
    await settlePage();
    expect(host.querySelector('[aria-label="关注提示文案"]')).toBeNull();
    expect(parseTailConfigFromNotes(store.input.requirements?.notes).followEnabled).toBe(false);
    namedButton("专业模式").click();
    await settlePage();
    expect(field("本次固定称呼和用词").value).toBe("保留真实数据");
    await fillField("本次固定称呼和用词", "保留真实数据，使用短句");
    followSwitch().click();
    await settlePage();
    expect(followSwitch().getAttribute("aria-checked")).toBe("true");
    expect(field("关注提示文案").value).toBe("每周看新案例");
    expect(field("本次固定称呼和用词").value).toBe("保留真实数据，使用短句");
    await fillField("关注提示文案", "关注我，每周分享经验");
    field("风险提示").dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    await settlePage();
    [...document.querySelectorAll<HTMLElement>('[role="option"]')].find((option) => option.textContent?.includes("不显示"))!
      .dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    await settlePage();
    expect(host.querySelector('[aria-label="风险提示文案"]')).toBeNull();
    namedButton("简易模式").click();
    await settlePage();
    const confirm = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
      .find(button => button.textContent?.trim() === '切换到简易模式')!;
    confirm.click();
    await settlePage();
    expect(field("关注提示文案").value).toBe("关注我，每周分享经验");
    await fillField("关注提示文案", "订阅下一篇案例");
    namedButton("专业模式").click();
    await settlePage();
    expect(host.querySelector('[aria-label="风险提示文案"]')).toBeNull();
    const edited = creativeClone(store.input);
    store.changeInput(creativeClone(edited));
    await settlePage();
    expect(field("关注提示文案").value).toBe("订阅下一篇案例");
    primaryButton().click();
    await vi.waitFor(() => expect(mocks.generationPrepare).toHaveBeenCalledOnce());
    const frozenNotes = version.preparation.input.requirements.notes;
    expect(parseTailConfigFromNotes(frozenNotes)).toEqual({ followEnabled: true, followText: "订阅下一篇案例",
      riskMode: "off", riskText: "仅供参考" });
    expect(frozenNotes).toContain("保留真实数据，使用短句");
    expect(profile.profile.constraints.notes).toContain("关注账号获取更新");
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("selects a basic length and restores its account default without clearing professional settings", async () => {
    const profile = creativeClone(accountProfile);
    profile.profile.contentDefaults = { article: { targetWords: 1200 } };
    mocks.accountProfile.mockResolvedValue(profile);
    await mountSocialLaunch();
    store.changeInput({ ...input("social", "material", "article"),
      requirements: { paragraphCount: 8, mediaPreferences: { text: { structure: "案例、方法、总结" } } } });
    await settlePage();
    expect(host.querySelector("[aria-label='文章篇幅']")?.textContent).toContain("1200");
    async function selectLength(label: string) {
      const option = [...field("文章篇幅").querySelectorAll<HTMLButtonElement>('button')]
        .find((element) => element.textContent?.includes(label));
      expect(option).toBeDefined();
      option!.click();
      await settlePage();
    }
    await selectLength("适中");
    expect(store.input.requirements?.targetWords).toBe(1500);
    await selectLength("沿用默认");
    expect(store.input.requirements).toMatchObject({ targetWords: null, paragraphCount: 8,
      mediaPreferences: { text: { structure: "案例、方法、总结" } } });
    expect(host.querySelector("[aria-label='文章篇幅']")?.textContent).toContain("1200");
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("reveals a hidden invalid professional setting so basic users can fix it", async () => {
    await mountSocialLaunch();
    store.changeInput({ ...input("social", "material", "article"), requirements: { paragraphCount: -1 } });
    await settlePage();
    expect(primaryButton().disabled).toBe(true);
    namedButton("专业模式").click();
    await settlePage();
    expect(field("指定段数").value).toBe("-1");
    await fillField("指定段数", "6");
    expect(primaryButton().disabled).toBe(false);
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("offers only the two WeChat forms and uses their real selectable scene keys", async () => {
    await mountSocialLaunch();
    expect([...host.querySelectorAll("[aria-label='内容形式'] button strong")].map((element) => element.textContent))
      .toEqual(["公众号", "贴图号"]);
    contentButton("公众号").click();
    await settlePage();
    expect(store.input.contentType).toBe("article");
    expect(store.input.sceneKey).toBe("wechat_mp.article.draft");
    contentButton("贴图号").click();
    await settlePage();
    expect(store.input.contentType).toBe("image");
    expect(store.input.sceneKey).toBe("wechat_mp.newspic.draft");
    expect(store.input.presentationSubtype).toBe("imageGallery");
    expect(field("图片数量")).toBeTruthy();
    expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("keeps both WeChat forms selectable when model configuration is missing without creating a work early", async () => {
    const capability = creativeClone(accountCapability);
    const reasons = {
      article: { code: "modelConfigurationMissing", message: "尚未配置可用的文字创作模型" },
      image: { code: "modelConfigurationMissing", message: "尚未配置可用的图片创作模型" },
    };
    capability.creationForms = capability.creationForms.map((form) => ({ ...form, canCreate: false,
      blockedReasons: [reasons[form.contentType as keyof typeof reasons]],
    }));
    capability.records = capability.records.map((scene) => ({ ...scene, canCreate: false,
      create: { status: "blocked", blockedReasons: [reasons[scene.contentType as keyof typeof reasons]], conditions: [] },
    }));
    mocks.capability.mockResolvedValue(capability);
    await mountSocialLaunch();
    for (const name of ["公众号", "贴图号"]) {
      const button = contentButton(name);
      expect(button.disabled).toBe(false);
      expect(button.textContent).not.toContain("暂未开放");
      button.click();
    }
    await settlePage();
    expect(store.input.contentType).toBe("image");
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
  });

  it("inherits, overrides, clears and restores this creation's profile without editing the account snapshot", async () => {
    const profile = creativeClone(accountProfile);
    profile.profile.topics = ["AI", "家庭阅读"];
    mocks.accountProfile.mockResolvedValue(profile);
    await mountSocialLaunch();
    contentButton("公众号").click();
    namedButton("专业模式").click();
    await settlePage();
    const original = creativeClone(store.profile);
    expect(host.querySelector('[aria-label="本次内容领域"]')).toBeNull();
    expect(field("本次目标受众").value).toBe("退休读者");
    expect(field("本次表达语气").value).toBe("平实");
    for (const name of ["本次目标受众", "本次表达语气"])
      expect(field(name).getAttribute("role")).toBe("combobox");
    expect(host.querySelector('[aria-label="常写主题"]')).toBeNull();
    await fillField("本次目标受众", "职场新人");
    await fillField("本次表达语气", "轻松");
    expect(store.input.requirements).toMatchObject({
      audience: "职场新人", tone: "轻松",
    });
    expect(store.profile).toEqual(original);
    await fillField("本次目标受众", "");
    expect(store.input.requirements?.audience).toBe("");
    expect(field("本次目标受众").value).toBe("");
    store.changeInput({ intent: "保留本次方向", requirements: { ...store.input.requirements, targetWords: 1800 } });
    field("还原创作设置").click();
    await settlePage();
    expect(field("本次目标受众").value).toBe("退休读者");
    expect(store.input.requirements).toEqual({});
    expect(store.input.intent).toBe("保留本次方向");
    expect(store.profile).toEqual(original);
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("edits inherited factors directly on one page with one editor entry", async () => {
    await mountSocialLaunch();
    namedButton("专业模式").click();
    await settlePage();
    store.changeInput(input("social", "material", "article"));
    await settlePage();
    expect(host.querySelector(".creative-factor-editor")).toBeNull();
    expect(host.querySelector("aside.creative-preparation-factors")).toBeNull();
    expect(host.textContent).not.toContain("保存并返回上一页");
    expect(host.textContent).not.toContain("新建创作");
    expect(host.textContent).not.toContain("AI 生成服务");
    expect(primaryButton().textContent).toBe("AI创作");
    expect(namedButton("切换账号").disabled).toBe(false);
    await fillField("本次目标受众", "单页调整后的受众");
    expect(field("本次目标受众").value).toBe("单页调整后的受众");
    field("还原创作设置").click();
    await settlePage();
    expect(field("本次目标受众").value).toBe("退休读者");
    expect(store.input.requirements?.audience).toBeUndefined();
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("changes article defaults for this creation and restores them without losing profile, source or intent", async () => {
    const profile = creativeClone(accountProfile);
    profile.schemaVersion = 3;
    profile.profile.contentDefaults = { article: { targetWords: 1200, paragraphCount: 6 } };
    mocks.accountProfile.mockResolvedValue(profile);
    await mountSocialLaunch();
    namedButton("专业模式").click();
    await settlePage();
    contentButton("公众号").click();
    await settlePage();
    expect(field("文章篇幅").textContent).toContain("1200");
    expect(field("段落安排").textContent).toContain("6 段");
    await selectField("文章篇幅", "自定义字数");
    await fillField("自定义字数", "1800");
    await selectField("段落安排", "指定段数");
    await fillField("指定段数", "8");
    store.changeInput({ intent: "保留本次方向", sources: [{ kind: "text", text: "保留来源", role: "requiredFact" }],
      requirements: { ...store.input.requirements, audience: "新手" } });
    expect(store.input.requirements).toMatchObject({ targetWords: 1800, paragraphCount: 8 });
    expect(store.profile).toEqual(profile);
    field("还原创作设置").click();
    await settlePage();
    expect(field("文章篇幅").textContent).toContain("1200");
    expect(field("段落安排").textContent).toContain("6 段");
    expect(store.input.requirements?.audience).toBeUndefined();
    expect(store.input.intent).toBe("保留本次方向");
    expect(store.input.sources?.[0]?.text).toBe("保留来源");
    expect(store.profile).toEqual(profile);
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("overrides and restores article media preferences field by field without saving account settings", async () => {
    const profile = creativeClone(accountProfile);
    profile.profile.mediaPreferences = { text: {
      structure: "问题、案例、结论", lengthPreference: "短段落", referenceStyle: "标注出处",
    } };
    mocks.accountProfile.mockResolvedValue(profile);
    await mountSocialLaunch();
    namedButton("专业模式").click();
    await settlePage();
    contentButton("公众号").click();
    await settlePage();
    expect(field("文章写法").textContent).toContain("问题、案例、结论");
    expect(field("来源呈现").value).toBe("标注出处");
    await selectField("文章写法", "自定义写法或大纲");
    await fillField("自定义写法或大纲", "按时间讲述");
    await fillField("来源呈现", "");
    expect(store.input.requirements?.writingStyle).toBe("按时间讲述");
    expect(store.input.requirements?.mediaPreferences?.text).toEqual({ structure: "", referenceStyle: "" });
    expect(store.profile?.profile.mediaPreferences?.text?.lengthPreference).toBe("短段落");
    await selectField("文章写法", "使用账号默认 · 清晰；问题、案例、结论");
    expect(field("文章写法").textContent).toContain("问题、案例、结论");
    expect(field("来源呈现").value).toBe("");
    expect(store.input.requirements?.mediaPreferences?.text).toMatchObject({ structure: null, referenceStyle: "" });
    field("还原创作设置").click();
    await settlePage();
    expect(field("文章写法").textContent).toContain("问题、案例、结论");
    expect(field("来源呈现").value).toBe("标注出处");
    expect(store.input.requirements?.mediaPreferences?.text).toBeUndefined();
    expect(store.profile).toEqual(profile);
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it("inherits image defaults and restores this creation's count and style without changing the account", async () => {
    const profile = creativeClone(accountProfile);
    profile.schemaVersion = 3;
    profile.profile.contentDefaults = { image: { canvas: { mode: "ratio", ratioWidth: 1, ratioHeight: 1 }, imageCount: 3 } };
    mocks.accountProfile.mockResolvedValue(profile);
    await mountSocialLaunch();
    namedButton("专业模式").click();
    await settlePage();
    contentButton("贴图号").click();
    await vi.waitFor(() => expect(mocks.imageCanvases).toHaveBeenCalledWith(expect.objectContaining({
      workspaceId: "11", accountId: "12", sceneKey: "wechat_mp.newspic.draft",
    }), expect.any(AbortSignal)));
    await settlePage();
    expect(field("图片数量").value).toBe("3");
    expect(field("本次画面风格").value).toBe("明亮");
    expect(host.querySelector("[aria-label='图片尺寸和比例']")?.textContent).toContain("1024 × 1024");
    await fillField("图片数量", "5");
    await fillField("本次画面风格", "柔和");
    store.changeInput({ intent: "保留贴图方向", sources: [{ kind: "text", text: "贴图素材", role: "requiredFact" }],
      requirements: { ...store.input.requirements, audience: "新手" } });
    expect(store.input.requirements).toMatchObject({ imageCount: 5, mediaPreferences: { image: { style: "柔和" } } });
    expect(store.profile).toEqual(profile);
    field("还原创作设置").click();
    await settlePage();
    expect(field("图片数量").value).toBe("3");
    expect(field("本次画面风格").value).toBe("明亮");
    expect(host.querySelector("[aria-label='图片尺寸和比例']")?.textContent).toContain("1024 × 1024");
    expect(store.input.requirements?.audience).toBeUndefined();
    expect(store.input.intent).toBe("保留贴图方向");
    expect(store.input.sources?.[0]?.text).toBe("贴图素材");
    expect(store.profile).toEqual(profile);
    expect(mocks.saveAccountProfile).not.toHaveBeenCalled();
  });

  it.each(["article", "image"] as const)("opens a blank social %s for manual creation without a model", async (contentType) => {
    await mountSocialLaunch();
    mocks.modelPreview.mockClear();
    mocks.modelPreview.mockRejectedValue(new Error("没有配置模型"));
    store.changeInput({ ...input("social", "independent", contentType), intent: "" });
    await settlePage();
    expect(primaryButton().disabled).toBe(false);
    expect(primaryButton().textContent).toBe("进入编辑器");
    expect(host.querySelector("[aria-label='创作想法']")).toBeNull();
    expect(host.querySelector("[aria-label='本次采用的创作条件']")).toBeNull();
    primaryButton().click();
    await vi.waitFor(() => expect(store.panel).toBe("document"));
    expect(store.head?.working?.creationAccountId).toBe("12");
    expect(store.document).toEqual(contentWorkspaceRegistry.createDocument(contentType, store.input.presentationSubtype));
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.modelPreview).not.toHaveBeenCalled();
    expect(mocks.resolveSources).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
    expect(store.generationIntent).toBe(false);
  });

  it("keeps an incomplete general input on the same page without saving", async () => {
    await mountPage();
    store.changeInput({ ...input("general", "material", "article"), sources: [], intent: "" });
    await settlePage();
    expect(host.querySelector("[aria-label='内容形式']")).not.toBeNull();
    expect(host.querySelector("[aria-label='创作方式']")).not.toBeNull();
    expect(primaryButton().disabled).toBe(true);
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

  it("opens cover preparation before freezing or generating from an existing work", async () => {
    await mountPage();
    const value = input("general", "independent", "article");
    savedHead = workspace(value);
    store.acceptHead(creativeClone(savedHead));
    store.generationIntent = false;
    store.panel = "document";
    await settlePage();
    expect(primaryButton().textContent).toBe("下一步");
    primaryButton().click();
    await settlePage();
    expect(mocks.openDelivery).toHaveBeenCalledOnce();
    expect(runtime.confirmation.value).toBeNull();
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
    expect(host.querySelector("[aria-label='本次采用的创作条件']")).not.toBeNull();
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
      sceneKey: mode === "social" ? contentType === "image" ? "wechat_mp.newspic.draft" : "wechat_mp.article.draft" : null,
      presentationSubtype: contentType === "image" ? "imageGallery" : null, intent: "讲解如何使用AI",
      requirements: mode === "general" ? { audience: "新手", writingStyle: "简明" } : {},
      sources: method === "independent" ? [] : [method === "inspiration"
        ? { kind: "inspiration", hotspotItemId: "73", direction: "帮助普通人理解AI", adoptionRequestId: "original-adoption" }
        : method === "replica" ? { kind: "link", url: "https://example.test/original" }
          : { kind: "material", materialAssetId: "74", role: "requiredFact" }],
    };
  }
  async function adopted(value: CreativeBriefInput, sourceType = "article", profile?: typeof accountProfile) {
    savedBrief = brief(value, value.sources?.length ? "71" : null);
    if (profile) savedBrief.preview.accountProfile = profile;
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
    expect(runtime.preparationOpen.value).toBe(false);
    expect(mocks.freezeInput).toHaveBeenCalledTimes(1);
    expect(mocks.generationPrepare).toHaveBeenCalledTimes(1);
    expect(runtime.generationOpen.value).toBe(true);
    expect(runtime.currentQuote.value).toBe(true);
    expect(mocks.generationStart).not.toHaveBeenCalled();
  }

  it.each([false, true])("uses the user's model configuration and blocks unsupported execution (configured=%s)", async (configured) => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    mocks.modelPreview.mockResolvedValue({ source: "workspace", configurationId: configured ? "99" : null,
      configurationReady: configured, generationReady: false });
    const result = await runtime.flowActions.beginGeneration();
    expect(result.kind).toBe("blocked");
    if (result.kind === "blocked") expect(result.reason).toContain(configured ? "不支持这次创作" : "设置中配置");
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("keeps the user's model identity when freezing without a second conditions dialog", async () => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    mocks.modelPreview.mockResolvedValue({ source: "workspace", configurationId: "99",
      configurationReady: true, generationReady: true });
    mocks.prepareInput.mockImplementation(async () => ({ ...preparation(savedBrief), maximumQuotaUnits: null,
      textSteps: [
        { stepKey: "article.plan", model: { role: "strategy", source: "workspace", configurationId: "98" }, maximumQuotaUnits: null },
        { stepKey: "article.compose", model: { role: "executor", source: "workspace", configurationId: "99" }, maximumQuotaUnits: null },
      ] }));
    await quoted();
    expect(mocks.prepareInput).toHaveBeenCalledWith(expect.objectContaining({ modelSource: "workspace", workspaceProfileId: "99" }), expect.anything());
    expect(mocks.freezeInput).toHaveBeenCalledWith(expect.objectContaining({
      preparation: expect.objectContaining({ modelSource: "workspace", workspaceProfileId: "99" }),
    }));
  });

  it("guides missing strategy configuration before freezing the two-stage article generation", async () => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    mocks.modelPreview.mockImplementation(async ({ role }: { role: string }) => ({
      role, source: "workspace", configurationId: role === "executor" ? "99" : null,
      configurationReady: role === "executor", generationReady: role === "executor",
    }));
    const result = await runtime.flowActions.beginGeneration();
    expect(result).toMatchObject({ kind: "blocked", reason: expect.stringContaining("策略模型") });
    expect(mocks.freezeInput).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it.each(["inspiration", "replica", "material", "independent"] as const)(
    "enters saved social %s creation directly without a second review dialog", async (method) => {
      await mountSocialLaunch();
      await adopted(input("social", method, "article"));
      expect((await runtime.prepareEditor())?.kind).toBe("done");
      expect(store.panel).toBe("document");
      expect(mocks.create).toHaveBeenCalledOnce();
      expect(mocks.prepareInput).not.toHaveBeenCalled();
      expect(mocks.freezeInput).not.toHaveBeenCalled();
      expect(mocks.generationStart).not.toHaveBeenCalled();
    },
  );

  function useWorkspaceGeneration() {
    mocks.modelPreview.mockImplementation(async ({ role }: { role: string }) => ({
      role, source: "workspace", configurationId: role === "strategy" ? "98" : "99",
      configurationReady: true, generationReady: true,
    }));
    const prepared = () => ({ ...preparation(savedBrief), maximumQuotaUnits: null, textSteps: [
      { stepKey: "article.plan", model: { role: "strategy", source: "workspace", configurationId: "98" }, maximumQuotaUnits: null },
      { stepKey: "article.compose", model: { role: "executor", source: "workspace", configurationId: "99" }, maximumQuotaUnits: null },
    ] } as CreativeBriefPreparation);
    mocks.prepareInput.mockImplementation(async () => prepared());
    mocks.freezeInput.mockImplementation(async () => {
      version = { versionId: "81", versionNo: "1", headVersionAfterFreeze: "2", preparation: prepared() };
      savedBrief = { ...savedBrief, version: "2" };
      return creativeClone(version);
    });
    const prepare = mocks.generationPrepare.getMockImplementation()!;
    mocks.generationPrepare.mockImplementation(async (payload: CreativeGenerationPreparePayload) => {
      const result = await prepare(payload);
      generated = { ...result, modelSource: "workspace", maximumQuotaUnits: null };
      return creativeClone(generated);
    });
  }

  it("starts real social AI creation from the visible button using the exact Workspace command", async () => {
    useWorkspaceGeneration();
    let releaseStart!: () => void;
    const started = new Promise<void>((resolve) => { releaseStart = resolve; });
    const start = mocks.generationStart.getMockImplementation()!;
    mocks.generationStart.mockImplementationOnce(async () => {
      await started;
      return start();
    });
    await mountSocialLaunch();
    await adopted({ ...input("social", "material", "article"),
      requirements: { audience: "此次内容面向新手", targetWords: 1200 } });
    await settlePage();
    await vi.waitFor(() => expect(runtime.modelLoading.value).toBe(false));
    expect(runtime.creationModels.value).toHaveLength(2);
    primaryButton().click();
    await vi.waitFor(() => expect(mocks.generationStart).toHaveBeenCalledOnce());
    await settlePage();
    expect(document.querySelector("[role='dialog']")).toBeNull();
    expect(runtime.generationOpen.value).toBe(false);
    expect(host.textContent).not.toContain("正在启动创作");
    releaseStart();
    await vi.waitFor(() => expect(store.generation?.job?.status).toBe("queued"));
    expect(mocks.generationStart).toHaveBeenCalledWith({
      workspaceId: "11", commandId: "91", expectedScopeHash: "g".repeat(64),
    });
    expect(mocks.freezeInput).toHaveBeenCalledOnce();
    expect(mocks.generationPrepare).toHaveBeenCalledOnce();
    expect(store.generation?.job?.status).toBe("queued");
    expect(store.panel).toBe("document");
    expect(runtime.generationOpen.value).toBe(false);
    expect(document.querySelector("[role='dialog']")).toBeNull();
    expect(mocks.create).toHaveBeenCalledOnce();
  });

  it("recovers progress after a failed read without resubmitting the model request", async () => {
    useWorkspaceGeneration();
    await mountSocialLaunch();
    await adopted(input("social", "inspiration", "article"));
    await settlePage();
    primaryButton().click();
    await vi.waitFor(() => expect(store.generation?.job?.status).toBe("queued"));
    for (let i = 0; i < 4; i++) {
      mocks.generationDetail.mockRejectedValueOnce(new Error("网络中断"));
      await mocks.pollTask();
      await settlePage();
      expect(host.textContent).not.toMatch(/正在重连|暂时无法获取进度|重新查询进度/);
      expect(document.querySelector("[role='dialog']")).toBeNull();
      expect(runtime.pollPaused.value).toBe(false);
    }
    generated = { ...generated, job: { ...generated.job!, status: "running", message: "正在撰写正文" } };
    await mocks.pollTask();
    await settlePage();
    expect(store.generation?.job?.status).toBe("running");
    expect(host.textContent).not.toContain("正在撰写正文");
    expect(host.textContent).not.toContain("正在重连");
    expect(mocks.generationStart).toHaveBeenCalledOnce();
    expect(mocks.error).not.toHaveBeenCalled();
  });

  it("opens the completed hotspot candidate after polling and reloading without starting again or replacing the draft", async () => {
    useWorkspaceGeneration();
    await mountSocialLaunch();
    await adopted(input("social", "inspiration", "article"));
    await settlePage();
    primaryButton().click();
    await vi.waitFor(() => expect(store.generation?.job?.status).toBe("queued"));
    mocks.generationDetail.mockRejectedValueOnce(Object.assign(new Error("任务详情不可用"), { code: 15066 }));
    await mocks.pollTask();
    expect(runtime.pollPaused.value).toBe(true);
    expect(store.generation?.job?.status).toBe("queued");
    expect(document.querySelector("[role='dialog']")).toBeNull();
    runtime.resumeProgress();
    const candidate = completeCandidate();
    await mocks.pollTask();
    await settlePage();
    expect(runtime.flow.value.state).toBe("candidate");
    expect(host.textContent).toContain("查看候选稿");
    expect(document.querySelector("[role='dialog']")).toBeNull();
    mocks.snapshot.mockResolvedValue(snapshot(savedBrief));
    mocks.route.query = reactive({ workspaceId: "11", briefId: savedBrief.briefId,
      itemId: savedHead.contentItemId, commandId: generated.commandId });
    await runtime.restore();
    await settlePage();
    expect(runtime.generationBaseCurrent.value).toBe(false);
    expect(runtime.flow.value.state).toBe("candidate");
    expect(document.querySelector("[role='dialog']")).toBeNull();
    const preview = [...host.querySelectorAll("button")].find((button) => button.textContent?.trim() === "查看候选稿");
    preview!.click();
    await vi.waitFor(() => expect(store.selectedRevision?.contentBodyId).toBe(candidate.contentBodyId));
    expect(runtime.selectedCandidateCurrent.value).toBe(true);
    expect(store.head?.working?.contentBodyId).toBe("41");
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(mocks.generationStart).toHaveBeenCalledOnce();
  });

  async function failHotspotCreation() {
    useWorkspaceGeneration();
    await mountSocialLaunch();
    await adopted(input("social", "inspiration", "article"));
    await settlePage();
    await vi.waitFor(() => expect(runtime.modelLoading.value).toBe(false));
    primaryButton().click();
    await vi.waitFor(() => expect(store.generation?.job?.status).toBe("queued"));
    generated = { ...generated, commandStatus: "failed", errorCode: "TEXT_MODEL_REQUEST_FAILED",
      errorMessage: "文本模型请求失败", job: { ...generated.job!, status: "failed", message: "文本模型请求失败" } };
    await runtime.refresh();
    await settlePage();
  }

  function recreateButton() {
    return [...host.querySelectorAll("button")].find((button) => button.textContent?.trim() === "重新创作");
  }

  it("shows a failure once, keeps retry available and restores history silently", async () => {
    await failHotspotCreation();
    const failure = () => document.querySelector<HTMLElement>('[role="dialog"]');
    expect(failure()?.textContent).toContain("AI 创作失败");
    expect(failure()?.textContent).toContain("去模型设置");
    expect(failure()?.textContent?.match(/文本模型请求失败/g)).toHaveLength(1);
    expect(host.textContent).not.toContain("文本模型请求失败");
    failure()!.querySelector<HTMLButtonElement>('[aria-label="关闭弹窗"]')!.click();
    await settlePage();
    await runtime.refresh();
    await settlePage();
    expect(failure()).toBeNull();
    expect(recreateButton()?.disabled).toBe(false);
    mocks.snapshot.mockResolvedValue(snapshot(savedBrief));
    mocks.route.query = reactive({ workspaceId: "11", briefId: savedBrief.briefId,
      itemId: savedHead.contentItemId, commandId: generated.commandId });
    await runtime.restore();
    await settlePage();
    expect(failure()).toBeNull();
    expect(host.textContent).not.toContain("文本模型请求失败");
    expect(recreateButton()?.disabled).toBe(false);
    expect(mocks.generationStart).toHaveBeenCalledOnce();
    expect(mocks.error).not.toHaveBeenCalled();
  });

  it("rechecks the current model after failure and submits one new command for the same hotspot and work", async () => {
    await failHotspotCreation();
    mocks.modelPreview.mockResolvedValueOnce({ reason: "endpointUnavailable", configurationReady: false });
    recreateButton()!.click();
    await vi.waitFor(() => expect(mocks.warning).toHaveBeenCalledWith(expect.stringContaining("服务地址")));
    expect(mocks.freezeInput).toHaveBeenCalledOnce();
    expect(store.generation?.commandId).toBe("91");
    expect(mocks.route.query["commandId"]).toBe("91");
    mocks.modelPreview.mockImplementation(async ({ role }: { role: string }) => ({
      role, source: "workspace", configurationId: role === "strategy" ? "98" : "100",
      configurationReady: true, generationReady: true,
    }));
    const prepared = { ...preparation(savedBrief), maximumQuotaUnits: null, textSteps: [
      { stepKey: "article.plan", model: { role: "strategy", source: "workspace", configurationId: "98" }, maximumQuotaUnits: null },
      { stepKey: "article.compose", model: { role: "executor", source: "workspace", configurationId: "100" }, maximumQuotaUnits: null },
    ] } as CreativeBriefPreparation;
    mocks.prepareInput.mockResolvedValueOnce(prepared);
    mocks.freezeInput.mockImplementationOnce(async () => {
      version = { versionId: "82", versionNo: "2", headVersionAfterFreeze: "3", preparation: prepared };
      savedBrief = { ...savedBrief, version: "3" };
      return creativeClone(version);
    });
    const prepare = mocks.generationPrepare.getMockImplementation()!;
    mocks.generationPrepare.mockImplementationOnce(async (payload: CreativeGenerationPreparePayload) => {
      generated = { ...await prepare(payload), commandId: "93" };
      return creativeClone(generated);
    });
    const retry = recreateButton()!;
    retry.click();
    retry.click();
    await vi.waitFor(() => expect(mocks.generationStart).toHaveBeenCalledTimes(2));
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.resolveSources).not.toHaveBeenCalled();
    expect(mocks.freezeInput).toHaveBeenCalledTimes(2);
    expect(mocks.prepareInput).toHaveBeenLastCalledWith(expect.objectContaining({ workspaceProfileId: "100" }), expect.anything());
    expect(mocks.generationPrepare).toHaveBeenCalledTimes(2);
    expect(mocks.generationPrepare).toHaveBeenLastCalledWith(expect.objectContaining({
      briefVersionId: "82", contentItemId: "21", contentBodyId: "41",
    }));
    expect(mocks.generationStart).toHaveBeenLastCalledWith(expect.objectContaining({ commandId: "93" }));
    expect(store.input.sources?.[0]?.hotspotItemId).toBe("73");
    expect(recreateButton()).toBeUndefined();
    expect(host.textContent).not.toContain("AI 创作失败");
  });

  it("waits for fee confirmation when recreating with a managed model after cancellation", async () => {
    await mountSocialLaunch();
    await adopted(input("social", "inspiration", "article"));
    await quoted();
    await runtime.startGeneration();
    generated = { ...generated, commandStatus: "canceled", job: { ...generated.job!, status: "canceled" } };
    await runtime.refresh();
    await settlePage();
    recreateButton()!.click();
    await vi.waitFor(() => expect(runtime.generationOpen.value).toBe(true));
    expect(mocks.generationPrepare).toHaveBeenCalledTimes(2);
    expect(mocks.generationStart).toHaveBeenCalledOnce();
  });

  it("blocks a placeholder model at the visible hotspot entry with a single actionable reason", async () => {
    mocks.modelPreview.mockImplementation(async ({ role }: { role: string }) => ({
      role, source: "workspace", configurationId: "99", reason: "endpointUnavailable",
      configurationReady: false, generationReady: false,
    }));
    await mountSocialLaunch();
    await adopted(input("social", "inspiration", "article"));
    await settlePage();
    await vi.waitFor(() => expect(runtime.creationModels.value).toHaveLength(2));
    primaryButton().click();
    await settlePage();
    expect(host.textContent?.match(/服务地址无效/g)).toHaveLength(1);
    expect(host.textContent).toContain("去设置");
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("shows one temporary message when hotspot AI preparation is rejected and reuses the work on retry", async () => {
    useWorkspaceGeneration();
    await mountSocialLaunch();
    await adopted(input("social", "inspiration", "article"));
    await settlePage();
    await vi.waitFor(() => expect(runtime.modelLoading.value).toBe(false));
    const { appMessage } = await vi.importActual<typeof import("@/shared/lib/notification")>("@/shared/lib/notification");
    mocks.error.mockImplementationOnce(appMessage.error);
    mocks.generationPrepare.mockRejectedValueOnce(Object.assign(new Error("Command 状态不正确"), { code: 22002 }));
    vi.useFakeTimers();
    primaryButton().click();
    await vi.advanceTimersByTimeAsync(0);
    expect(mocks.generationPrepare).toHaveBeenCalledOnce();
    expect(mocks.generationStart).not.toHaveBeenCalled();
    expect(mocks.warning).not.toHaveBeenCalled();
    expect(mocks.error).toHaveBeenCalledOnce();
    expect(document.querySelectorAll("[data-pip-message-host] [role=alert]")).toHaveLength(1);
    expect(document.body.textContent).toContain("AI 创作未能启动，工作稿已保留，请重试");
    expect(document.body.textContent).not.toContain("Command 状态不正确");
    expect(document.body.textContent).not.toContain("操作未完成，请核对当前条件");
    expect(runtime.preparationError.value).toBe("");
    expect(mocks.route.query["generationRequestId"]).toBeUndefined();
    await vi.advanceTimersByTimeAsync(5000);
    expect(document.querySelector("[data-pip-message-host] [role=alert]")).toBeNull();
    expect(store.input.sources?.[0]?.hotspotItemId).toBe("73");
    expect((await runtime.prepareGeneration()).kind).toBe("waiting");
    await runtime.startGeneration();
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.generationStart).toHaveBeenCalledOnce();
  });

  async function startSourceCreation() {
    useWorkspaceGeneration();
    await mountSocialLaunch();
    store.changeInput(input("social", "material", "article"));
    mocks.resolveSources.mockResolvedValue({ jobId: "72", status: "queued", briefId: "31", briefVersion: "1",
      snapshotId: null, snapshotHash: null, errorCode: "", message: "读取中" });
    mocks.adoptSources.mockImplementation(async () => {
      savedBrief = { ...savedBrief, version: "2", sourceSnapshotId: "71" };
      return creativeClone(savedBrief);
    });
    await settlePage();
    await vi.waitFor(() => expect(runtime.modelLoading.value).toBe(false));
    primaryButton().click();
    await vi.waitFor(() => expect(store.sourceJob?.status).toBe("queued"));
    await settlePage();
    expect(host.querySelector(".creative-main-column")?.textContent).not.toContain("正在准备创作资料");
    expect(mocks.generationStart).not.toHaveBeenCalled();
    expect(store.panel).toBe("document");
    expect(mocks.create).toHaveBeenCalledOnce();
  }
  function completeSourceReading() {
    store.sourceJob = { ...store.sourceJob!, status: "completed", snapshotId: "71", snapshotHash: "s".repeat(64) };
    store.sourceSnapshot = snapshot(savedBrief);
  }

  it("continues the social AI click after internal source preparation exactly once", async () => {
    await startSourceCreation();
    completeSourceReading();
    await vi.waitFor(() => expect(mocks.generationStart).toHaveBeenCalledOnce());
    expect(mocks.adoptSources).toHaveBeenCalledOnce();
    expect(mocks.adoptSources).toHaveBeenCalledWith(expect.objectContaining({
      snapshotId: "71", snapshotHash: "s".repeat(64),
    }));
    expect(host.textContent).not.toContain("采用已查看资料");
    expect(host.querySelector(".creative-launcher")?.textContent).not.toContain("资料读取");
    await settlePage();
    expect(mocks.generationStart).toHaveBeenCalledOnce();
  });

  it("keeps the editor after a source failure and continues only after an explicit retry", async () => {
    await startSourceCreation();
    store.sourceJob = { ...store.sourceJob!, status: "failed", message: "读取失败" };
    await settlePage();
    expect(store.panel).toBe("document");
    expect(mocks.generationStart).not.toHaveBeenCalled();
    mocks.resolveSources.mockResolvedValue({ ...store.sourceJob, jobId: "73", status: "queued", message: "读取中" });
    const failure = document.querySelector('[role="dialog"]');
    expect(failure?.textContent).toContain("创作资料读取失败");
    const retry = [...failure!.querySelectorAll<HTMLButtonElement>("button")].find((button) => button.textContent?.trim() === "重试创作");
    expect(retry).toBeDefined();
    retry!.click();
    await vi.waitFor(() => expect(mocks.resolveSources).toHaveBeenCalledTimes(2));
    expect(mocks.create).toHaveBeenCalledOnce();
    await settlePage();
    completeSourceReading();
    await vi.waitFor(() => expect(mocks.generationStart).toHaveBeenCalledOnce());
  });

  it.each(["input", "account", "failure", "remount"])(
    "does not continue source generation after %s changes the original click", async (change) => {
      await startSourceCreation();
      if (change === "input") store.changeInput({ intent: "更新后的方向" });
      if (change === "account") store.changeInput({ accountId: "13" });
      if (change === "failure") store.sourceJob = { ...store.sourceJob!, status: "failed", message: "读取失败" };
      if (change === "remount") {
        mocks.resolution.mockResolvedValue(creativeClone(store.sourceJob));
        vi.mocked(workspaceRuntimeModule.useCreativeWorkspaceRuntime).mockRestore();
        await mountPage();
        await vi.waitFor(() => expect(runtime.loading.value).toBe(false));
        expect(store.sourceJob?.status).toBe("queued");
      }
      await settlePage();
      completeSourceReading();
      await settlePage();
      expect(mocks.adoptSources).not.toHaveBeenCalled();
      expect(mocks.generationStart).not.toHaveBeenCalled();
    },
  );

  it("requires a fact conflict decision before continuing internal adoption", async () => {
    await startSourceCreation();
    completeSourceReading();
    store.sourceSnapshot!.conflicts = [{ conflictKey: "count", factType: "数字", factKey: "人数",
      alternatives: [{ sourceOrdinal: 0, value: "10", start: 0, end: 2, evidenceText: "10人" }] }];
    await vi.waitFor(() => expect(host.textContent).toContain("资料事实冲突"));
    await settlePage();
    expect(mocks.adoptSources).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
    runtime.setFactDecision("count", 0, null);
    await settlePage();
    primaryButton().click();
    await vi.waitFor(() => expect(mocks.generationStart).toHaveBeenCalledOnce());
    expect(mocks.adoptSources).toHaveBeenCalledWith(expect.objectContaining({
      factDecisions: [expect.objectContaining({ conflictKey: "count", selectedSourceOrdinal: 0,
        sourceSnapshotId: "71", sourceSnapshotHash: "s".repeat(64) })],
    }));
  });

  it("shows incomplete source warnings only for the current sources", async () => {
    await mountSocialLaunch();
    store.acceptBrief(brief(input("social", "material", "article")));
    store.sourceSnapshot = snapshot(store.brief!);
    store.sourceSnapshot.sources[0]!.readableScope = "summary";
    await settlePage();
    expect(host.textContent).toContain("未取得完整原文");
    store.changeInput({ sources: [] });
    await settlePage();
    expect(host.textContent).not.toContain("未取得完整原文");
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("keeps social preparation visible when the configured model is missing", async () => {
    await mountSocialLaunch();
    store.changeInput(input("social", "material", "article"));
    mocks.modelPreview.mockResolvedValue({ source: "workspace", configurationId: null,
      configurationReady: false, generationReady: false });
    runtime.refreshModels();
    await vi.waitFor(() => {
      expect(runtime.modelLoading.value).toBe(false);
      expect(runtime.creationModels.value.every((model) => !model.configurationReady)).toBe(true);
      expect(runtime.creationModels.value).toHaveLength(2);
    });
    primaryButton().click();
    await settlePage();
    expect(runtime.preparationError.value).toContain("配置创作模型");
    expect(store.panel).toBe("conditions");
    expect(host.textContent).toContain("去设置");
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it.each(["loading", "error", "empty"] as const)("does not create an empty social work while model readiness is %s", async (state) => {
    await mountSocialLaunch();
    store.changeInput(input("social", "material", "article"));
    await settlePage();
    runtime.modelLoading.value = state === "loading";
    runtime.modelError.value = state === "error" ? "读取失败" : "";
    if (state === "empty") runtime.creationModels.value = [];
    primaryButton().click();
    await settlePage();
    expect(store.panel).toBe("conditions");
    expect(runtime.preparationError.value).toContain(state === "loading" ? "正在读取模型配置" : "尚未读取成功");
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.generationPrepare).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("opens the shared platform and account picker when switching social accounts", async () => {
    await mountSocialLaunch();
    mocks.pageAccounts.mockResolvedValue({ records: [{
      id: "12", workspaceId: "11", platformKey: "wechat_mp", name: "原账号", active: false, topicPreview: [],
    }], totalCount: 1 });
    namedButton("切换账号").click();
    await settlePage();
    await vi.waitFor(() => expect(mocks.pageAccounts).toHaveBeenCalledWith(
      expect.objectContaining({ workspaceId: "11", page: 1 }), expect.any(AbortSignal),
    ));
    expect(document.querySelector("[role='dialog'] [aria-label='平台筛选']")).not.toBeNull();
    expect(document.querySelector("[role='dialog'] [aria-label='创作菜单']")).toBeNull();
    expect(document.querySelector("[role='dialog']")?.textContent).toContain("原账号");
    expect(mocks.push).not.toHaveBeenCalled();
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(store.input.accountId).toBe("12");
  });

  it("returns from the editor to preparation before returning to account selection", async () => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    await runtime.prepareEditor();
    await settlePage();
    namedButton("返回").click();
    await settlePage();
    expect(store.panel).toBe("conditions");
    expect(mocks.pageAccounts).not.toHaveBeenCalled();
    expect(mocks.push).not.toHaveBeenCalled();
  });

  it("generates a separate candidate from an existing social work without replacing its text", async () => {
    useWorkspaceGeneration();
    await mountSocialLaunch();
    await adopted(input("social", "material", "article"));
    await runtime.prepareEditor();
    const document = { ...store.document, title: "保留我写好的正文" };
    savedHead = { ...savedHead, working: { ...savedHead.working!, document } };
    store.acceptHead(creativeClone(savedHead));
    store.generationIntent = false;
    runtime.returnToPreparation();
    await settlePage();
    await vi.waitFor(() => expect(runtime.modelLoading.value).toBe(false));
    expect(runtime.creationModels.value).toHaveLength(2);
    primaryButton().click();
    await vi.waitFor(() => expect(mocks.generationStart).toHaveBeenCalledOnce());
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.generationPrepare).toHaveBeenCalledWith(expect.objectContaining({
      contentItemId: savedHead.contentItemId, contentBodyId: savedHead.working!.contentBodyId,
      expectedBodyHash: savedHead.working!.bodyHash,
    }));
    expect(store.document.title).toBe("保留我写好的正文");
    expect(store.head?.contentItemId).toBe(savedHead.contentItemId);
  });

  it("continues into editing after explicit source adoption", async () => {
    await mountSocialLaunch();
    store.changeInput(input("social", "material", "article"));
    mocks.resolveSources.mockResolvedValue({ jobId: "72", status: "queued", briefId: "31", briefVersion: "1",
      snapshotId: null, snapshotHash: null, errorCode: "", message: "读取中" });
    expect(await runtime.prepareEditor()).toEqual({ kind: "waiting", reason: "job" });
    expect(mocks.create).not.toHaveBeenCalled();
    store.sourceJob = { ...store.sourceJob!, status: "completed", snapshotId: "71", snapshotHash: "s".repeat(64) };
    store.sourceSnapshot = snapshot(savedBrief);
    mocks.adoptSources.mockImplementation(async () => {
      savedBrief = { ...savedBrief, version: "2", sourceSnapshotId: "71" };
      return creativeClone(savedBrief);
    });
    await runtime.adoptSources();
    expect(mocks.adoptSources).toHaveBeenCalledOnce();
    expect(store.panel).toBe("document");
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("returns to the same editor after changing factors without replacing writing", async () => {
    await adopted(input("social", "independent", "article"));
    await runtime.prepareEditor();
    store.document.title = "保留正在编写的正文";
    runtime.returnToPreparation();
    store.changeInput({ requirements: { audience: "本次新受众" } });
    await runtime.prepareEditor();
    expect(store.brief?.preview.input.requirements.audience).toBe("本次新受众");
    expect(store.panel).toBe("document");
    expect(store.document.title).toBe("保留正在编写的正文");
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
  });

  it.each([true, false])("returns to a frozen work without reopening it when cached=%s", async (cached) => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    const head = workspace(store.input);
    const frozen: ContentRevision = { ...head.working!, contentBodyId: "61", status: "frozen" };
    savedHead = { ...head, working: null, frozenBodyId: frozen.contentBodyId };
    store.acceptHead(creativeClone(savedHead));
    store.selectedRevision = cached ? creativeClone(frozen) : null;
    mocks.revision.mockResolvedValue(creativeClone(frozen));
    store.generationIntent = false;
    store.panel = "document";
    runtime.returnToPreparation();
    await settlePage();
    expect((await runtime.prepareEditor())?.kind).toBe("done");
    await settlePage();
    expect(store.panel).toBe("document");
    expect(store.head).toEqual(savedHead);
    expect(mocks.revision).toHaveBeenCalledTimes(cached ? 0 : 1);
    expect(mocks.create).not.toHaveBeenCalled();
    expect(mocks.reopen).not.toHaveBeenCalled();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
  });

  it.each(["brief", "contentType", "account"] as const)(
    "rejects entering a frozen work with a mismatched %s", async (mismatch) => {
      await adopted(input("social", "independent", "article"));
      const head = workspace(store.input);
      const frozen: ContentRevision = { ...head.working!, contentBodyId: "61", status: "frozen",
        ...(mismatch === "account" ? { creationAccountId: "99" } : {}) };
      store.acceptHead({ ...head, working: null, frozenBodyId: frozen.contentBodyId });
      store.selectedRevision = frozen;
      if (mismatch === "brief") store.head = { ...store.head!, briefId: "99" };
      if (mismatch === "contentType") store.head = { ...store.head!, contentType: "image" };
      expect((await runtime.prepareEditor())?.kind).toBe("blocked");
      expect(store.panel).toBe("conditions");
      expect(mocks.create).not.toHaveBeenCalled();
      expect(mocks.reopen).not.toHaveBeenCalled();
    },
  );

  it("keeps the same editor input and document when returning to preparation", async () => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    await runtime.prepareEditor();
    store.changeInput({ requirements: { ...store.input.requirements, audience: "临时受众" } });
    store.document.title = "正在编辑的正文";
    const current = creativeClone(store.input);
    runtime.returnToPreparation();
    expect(store.panel).toBe("conditions");
    expect(store.input).toEqual(current);
    expect(store.document.title).toBe("正在编辑的正文");
    expect(mocks.push).not.toHaveBeenCalled();
    expect(mocks.generationStart).not.toHaveBeenCalled();
  });

  it("saves preparation with its original CAS before returning to the source page", async () => {
    await mountSocialLaunch();
    await adopted(input("social", "independent", "article"));
    mocks.route.query["returnTo"] = "/accounts?platform=wechat_mp";
    store.changeInput({ intent: "返回后继续的方向", requirements: { audience: "本次受众" } });
    expect(await runtime.leavePreparation()).toBe(true);
    expect(mocks.saveBrief).toHaveBeenCalledWith(expect.objectContaining({ briefId: "31", expectedVersion: "1",
      input: expect.objectContaining({ intent: "返回后继续的方向", requirements: { audience: "本次受众" } }),
    }));
    expect(mocks.route.query["briefId"]).toBe("31");
    expect(mocks.push).toHaveBeenCalledWith("/accounts?platform=wechat_mp");
    expect(mocks.saveBrief.mock.invocationCallOrder[0]).toBeLessThan(mocks.push.mock.invocationCallOrder[0]!);
    expect(mocks.create).not.toHaveBeenCalled();
  });

  it("stays on preparation and preserves user inputs when saving before return fails", async () => {
    await mountSocialLaunch();
    store.changeInput(input("social", "independent", "article"));
    mocks.saveBrief.mockRejectedValueOnce({ code: 15001, message: "保存被拒绝" });
    const original = creativeClone(store.input);
    expect(await runtime.leavePreparation()).toBe(false);
    expect(store.input).toEqual(original);
    expect(store.inputDirty).toBe(true);
    expect(mocks.push).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
  });

  it("saves dirty preparation when the browser route-leave guard runs", async () => {
    await mountSocialLaunch();
    store.changeInput(input("social", "independent", "article"));
    const leave = mocks.routeLeave.mock.lastCall?.[0] as () => Promise<boolean>;
    expect(await leave()).toBe(true);
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    expect(store.inputDirty).toBe(false);
    expect(mocks.create).not.toHaveBeenCalled();
  });

  async function mountRealRouter() {
    app.unmount();
    mocks.liveRouter = true;
    const page = defineComponent({ setup() { runtime = useCreativeWorkspaceRuntime(); return () => h("main"); } });
    const other = defineComponent({ setup: () => () => h("div") });
    const router = createRouter({ history: createMemoryHistory(), routes: [
      { path: "/", component: other }, { path: "/accounts", component: other }, { path: "/creation", component: page },
    ] });
    app = createApp({ render: () => h(RouterView) });
    app.use(pinia);
    app.use(router);
    app.provide("shellSession", session);
    await router.push("/");
    await router.push("/accounts");
    await router.push("/creation?launchMode=social");
    app.mount(host);
    await settlePage();
    store.changeInput(input("social", "independent", "article"));
    store.profile = creativeClone(accountProfile);
    return router;
  }

  it("debounces condition autosave and stores the newest input with a stable brief locator", async () => {
    vi.useFakeTimers();
    const router = await mountRealRouter();
    await settlePage();
    await vi.advanceTimersByTimeAsync(500);
    store.changeInput({ intent: "本次最新创作目标" });
    await settlePage();
    await vi.advanceTimersByTimeAsync(799);
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(runtime.conditionSaveState.value).toBe("unsaved");
    await vi.advanceTimersByTimeAsync(1);
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    expect(mocks.saveBrief.mock.calls[0]?.[0].input.intent).toBe("本次最新创作目标");
    expect(router.currentRoute.value.query["briefId"]).toBe("31");
    expect(store.inputDirty).toBe(false);
    expect(runtime.conditionSaveState.value).toBe("saved");
    await vi.advanceTimersByTimeAsync(5000);
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
  });

  it("does not autosave while opening or restoring a saved preparation", async () => {
    vi.useFakeTimers();
    await mountSocialLaunch();
    await vi.advanceTimersByTimeAsync(2000);
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    await adopted(input("social", "independent", "article"));
    await runtime.restore();
    await settlePage();
    await vi.advanceTimersByTimeAsync(2000);
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    expect(runtime.conditionSaveState.value).toBe("saved");
  });

  it("keeps edits made during autosave and saves them against the acknowledged server version", async () => {
    vi.useFakeTimers();
    await adopted(input("social", "independent", "article"));
    let resolveSave!: (value: CreativeBriefSnapshot) => void;
    mocks.saveBrief.mockImplementationOnce(() => new Promise<CreativeBriefSnapshot>((resolve) => { resolveSave = resolve; }));
    store.changeInput({ intent: "先提交的目标" });
    await settlePage();
    await vi.advanceTimersByTimeAsync(800);
    expect(runtime.conditionSaveState.value).toBe("saving");
    expect(runtime.inputLocked.value).toBe(false);
    expect(runtime.locked.value).toBe(true);
    store.changeInput({ intent: "保存过程中继续修改的目标" });
    await settlePage();
    const submitted = mocks.saveBrief.mock.calls[0]?.[0].input as CreativeBriefInput;
    resolveSave({ ...brief(submitted), version: "2" });
    await settlePage();
    expect(store.input.intent).toBe("保存过程中继续修改的目标");
    expect(store.brief?.version).toBe("2");
    expect(store.inputDirty).toBe(true);
    await vi.advanceTimersByTimeAsync(800);
    expect(mocks.saveBrief).toHaveBeenCalledTimes(2);
    expect(mocks.saveBrief.mock.calls[1]?.[0]).toMatchObject({ briefId: "31", expectedVersion: "2",
      input: { intent: "保存过程中继续修改的目标" } });
    expect(store.inputDirty).toBe(false);
  });

  it.each([true, false])("preserves autosave failure without automatic retry when deterministic=%s", async (deterministic) => {
    vi.useFakeTimers();
    await adopted(input("social", "independent", "article"));
    const failure = Object.assign(new Error("条件保存失败"), deterministic ? { status: 409 } : {});
    mocks.saveBrief.mockRejectedValueOnce(failure);
    store.changeInput({ intent: "保存失败仍需保留" });
    await settlePage();
    await vi.advanceTimersByTimeAsync(800);
    expect(runtime.conditionSaveState.value).toBe("error");
    expect(runtime.conditionSaveError.value).toBe("条件保存失败");
    expect(store.input.intent).toBe("保存失败仍需保留");
    expect(store.inputDirty).toBe(true);
    await vi.advanceTimersByTimeAsync(5000);
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    expect(runtime.pendingLabel.value).toBe(deterministic ? "" : "保存条件");
  });

  it("waits for a busy input panel before autosaving conditions", async () => {
    vi.useFakeTimers();
    await adopted(input("social", "independent", "article"));
    runtime.inputBusy.value = true;
    store.changeInput({ intent: "等待读取后保存" });
    await settlePage();
    await vi.advanceTimersByTimeAsync(2000);
    expect(mocks.saveBrief).not.toHaveBeenCalled();
    runtime.inputBusy.value = false;
    await settlePage();
    await vi.advanceTimersByTimeAsync(800);
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
  });

  it("clears the autosave error only after an explicit retry acknowledges the original payload", async () => {
    vi.useFakeTimers();
    await adopted(input("social", "independent", "article"));
    mocks.saveBrief.mockRejectedValueOnce(new Error("条件保存结果未返回"));
    store.changeInput({ intent: "等待原请求确认" });
    await settlePage();
    await vi.advanceTimersByTimeAsync(800);
    const original = mocks.saveBrief.mock.calls[0]?.[0];
    expect(runtime.conditionSaveState.value).toBe("error");
    await runtime.retryPending();
    expect(mocks.saveBrief.mock.calls[1]?.[0]).toEqual(original);
    expect(runtime.conditionSaveState.value).toBe("saved");
    expect(runtime.conditionSaveError.value).toBe("");
    expect(runtime.preparationError.value).toBe("");
    await vi.advanceTimersByTimeAsync(2000);
    expect(mocks.saveBrief).toHaveBeenCalledTimes(2);
  });

  it.each(["subscriptionExpansion", "hotspotManagedExpansion"] as const)(
    "keeps the saved brief and local edits when %s changes only page-local query keys", async (prefix) => {
      vi.useFakeTimers();
      const router = await mountRealRouter();
      await runtime.saveConditions();
      expect(router.currentRoute.value.query["briefId"]).toBe("31");
      const restoreCount = mocks.getBrief.mock.calls.length;
      store.changeInput({ intent: "页内发散时保留输入" });
      const baseQuery = { ...router.currentRoute.value.query };
      const query = { ...baseQuery, [`${prefix}RequestId`]: "expansion-request", [`${prefix}ItemId`]: "73",
        [`${prefix}WorkspaceId`]: "11" };
      expect(await router.replace({ path: "/creation", query })).toBeUndefined();
      expect(router.currentRoute.value.query["briefId"]).toBe("31");
      expect(store.input.intent).toBe("页内发散时保留输入");
      expect(mocks.saveBrief).toHaveBeenCalledOnce();
      expect(mocks.getBrief).toHaveBeenCalledTimes(restoreCount);
      expect(await router.replace({ path: "/creation", query: baseQuery })).toBeUndefined();
      expect(mocks.saveBrief).toHaveBeenCalledOnce();
      expect(mocks.getBrief).toHaveBeenCalledTimes(restoreCount);
      expect(store.input.intent).toBe("页内发散时保留输入");
      expect(await router.replace({ path: "/creation", query: { ...baseQuery, returnTo: "/accounts" } })).toBeUndefined();
      expect(mocks.saveBrief).toHaveBeenCalledTimes(2);
    },
  );

  it("saves changed conditions before adopting inspiration and uses the returned brief CAS", async () => {
    await adopted(input("social", "inspiration", "article"));
    store.changeInput({ requirements: { audience: "新的画像受众" } });
    mocks.saveBrief.mockImplementationOnce(async ({ input }: { input: CreativeBriefInput }) => {
      savedBrief = { ...brief(input), version: "2" }; return creativeClone(savedBrief);
    });
    mocks.adoptInspiration.mockImplementationOnce(async () => creativeClone(savedBrief));
    await runtime.adoptHotspot({ hotspotItemId: "75" });
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    expect(mocks.adoptInspiration).toHaveBeenCalledWith(expect.objectContaining({
      briefId: "31", expectedVersion: "2", hotspotItemId: "75",
    }));
    expect(mocks.warning).not.toHaveBeenCalled();
  });

  it("does not adopt inspiration when saving its changed conditions is unresolved", async () => {
    await adopted(input("social", "inspiration", "article"));
    store.changeInput({ requirements: { audience: "保留未确认受众" } });
    mocks.saveBrief.mockRejectedValueOnce(new Error("保存结果未返回"));
    await runtime.adoptHotspot({ hotspotItemId: "75" });
    expect(mocks.adoptInspiration).not.toHaveBeenCalled();
    expect(store.input.requirements?.audience).toBe("保留未确认受众");
  });

  it("finishes a real route change after saving a new preparation without a nested navigation", async () => {
    const router = await mountRealRouter();
    expect(await router.push("/accounts")).toBeUndefined();
    expect(router.currentRoute.value.path).toBe("/accounts");
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    expect(savedBrief.preview.input.intent).toBe("讲解如何使用AI");
    expect(mocks.create).not.toHaveBeenCalled();
  });

  it("preserves prior history when browser back saves preparation", async () => {
    const router = await mountRealRouter();
    router.back();
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe("/accounts"));
    expect(mocks.saveBrief).toHaveBeenCalledOnce();
    router.back();
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe("/"));
  });

  it("blocks a real route change and retains the original recovery key when saving is uncertain", async () => {
    const router = await mountRealRouter();
    mocks.saveBrief.mockRejectedValueOnce(new Error("保存结果未返回"));
    await router.push("/accounts");
    expect(router.currentRoute.value.path).toBe("/creation");
    expect(router.currentRoute.value.query["briefRequestId"])
      .toBe(mocks.saveBrief.mock.calls[0]?.[0].creationRequestId);
    expect(store.input.intent).toBe("讲解如何使用AI");
    expect(store.inputDirty).toBe(true);
    expect(runtime.pendingLabel.value).toBe("保存条件");
  });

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

  it("waits for source reading then automatically adopts the exact snapshot before preparing a quote", async () => {
    const value = input("general", "material", "article");
    savedBrief = brief(value);
    store.acceptBrief(savedBrief);
    mocks.resolveSources.mockResolvedValue({ jobId: "72", status: "queued", briefId: "31", briefVersion: "1",
      snapshotId: null, snapshotHash: null, errorCode: "", message: "读取中" });
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "job" });
    expect(store.panel).toBe("document");
    expect(mocks.create).toHaveBeenCalledOnce();
    expect(mocks.prepareInput).not.toHaveBeenCalled();
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "job" });
    expect(mocks.resolveSources).toHaveBeenCalledOnce();
    store.sourceJob = { ...store.sourceJob!, status: "completed", snapshotId: "71", snapshotHash: "s".repeat(64) };
    store.sourceSnapshot = snapshot(savedBrief);
    mocks.adoptSources.mockImplementation(async () => {
      savedBrief = { ...savedBrief, version: "2", sourceSnapshotId: "71" }; return creativeClone(savedBrief);
    });
    expect(await runtime.flowActions.beginGeneration()).toEqual({ kind: "waiting", reason: "confirmation" });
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
    expect(mocks.create).toHaveBeenCalledOnce();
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

  it("restores the previewed history document into the current working row using its current versions", async () => {
    await mountPage();
    savedHead = workspace(input("general", "independent", "article"));
    store.acceptHead(creativeClone(savedHead));
    store.panel = "document";
    const old = creativeClone(savedHead.working!);
    old.contentBodyId = "99";
    old.status = "superseded";
    old.document.title = "选择的历史标题";
    store.selectedRevision = old;
    await settlePage();
    const restore = [...host.querySelectorAll<HTMLButtonElement>("button")].find(button => button.textContent?.trim() === "恢复此版本");
    expect(restore?.disabled).toBe(false);
    restore!.click();
    await vi.waitFor(() => expect(mocks.save).toHaveBeenCalledOnce());
    expect(mocks.save.mock.calls[0]?.[0]).toMatchObject({ contentItemId: "21", contentBodyId: "41", expectedVersion: "1",
      expectedBodyVersion: "1", document: { title: "选择的历史标题" } });
    await vi.waitFor(() => expect(store.selectedRevision).toBeNull());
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
      .find((button) => button.textContent?.trim() === "生成图片" && !button.disabled);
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
    [...host.querySelectorAll<HTMLButtonElement>("button")]
      .find((button) => button.textContent === "创作记录与检查")!.click();
    await settlePage();
    const drawer = document.querySelector(".creative-record-drawer")!;
    expect(drawer.textContent).toContain("候选尚未就绪");
    expect(drawer.textContent).toContain("下载生成图片");
    expect(drawer.textContent).not.toContain("采用候选");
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

  it("uses the configured image model after the original generate action without a second quota dialog", async () => {
    savedHead = workspace(input("general", "independent", "image"));
    store.acceptHead(creativeClone(savedHead));
    mocks.imagePrepare.mockImplementation(async (payload: ImageEditIntent) => ({
      ...imageQuote(payload), modelSource: "workspace", maximumQuotaUnits: null, quota: null,
    }));
    await runtime.prepareImageEdit({ operation: "appendGallery", role: "gallery" }, "新图片", 1024, 1024,
      false, creativeDocumentKey(store.document));
    expect(mocks.imageStart).toHaveBeenCalledOnce();
    expect(runtime.imageEditOpen.value).toBe(false);
    expect(store.imageEdit?.modelSource).toBe("workspace");
  });

  it("runs the original quality action against the saved revision and keeps its durable recovery locator", async () => {
    savedBrief = brief(input("general", "independent", "article"));
    savedHead = workspace(savedBrief.preview.input);
    store.acceptHead(creativeClone(savedHead));
    mocks.workbenchReviewStart.mockImplementation(async (payload) => {
      expect(mocks.route.query["reviewRequestId"]).toBe(payload.requestId);
      return { workspaceId: "11", commandId: "121", jobId: "122", status: "queued", operation: "quality",
        contentItemId: savedHead.contentItemId, contentBodyId: savedHead.working!.contentBodyId,
        itemVersion: savedHead.version, bodyVersion: savedHead.working!.bodyVersion, bodyHash: savedHead.working!.bodyHash,
        quality: null, document: null, candidateBodyId: null, candidateBodyHash: null, errorMessage: "" };
    });
    await runtime.runWorkbenchReview("quality", { aiTasteMode: "deep" });
    expect(mocks.workbenchReviewStart).toHaveBeenCalledWith(expect.objectContaining({
      contentBodyId: savedHead.working!.contentBodyId, expectedBodyHash: savedHead.working!.bodyHash,
      expectedItemVersion: savedHead.version, expectedBodyVersion: savedHead.working!.bodyVersion,
      operation: "quality", aiTasteMode: "deep",
    }));
    expect(mocks.route.query["reviewCommandId"]).toBe("121");
    expect(mocks.route.query["reviewRequestId"]).toBeUndefined();
    expect(runtime.workbenchReviewRunning.value).toBe(true);
    await runtime.runWorkbenchReview("quality", { aiTasteMode: "deep" });
    expect(mocks.workbenchReviewStart).toHaveBeenCalledOnce();
  });

  it("recovers an uncertain whole-draft action without repeating the paid start", async () => {
    savedBrief = brief(input("general", "independent", "article"));
    savedHead = workspace(savedBrief.preview.input);
    store.acceptHead(creativeClone(savedHead));
    mocks.workbenchReviewStart.mockRejectedValueOnce(new Error("response lost"));
    await runtime.runWorkbenchReview("humanize", { aiTasteMode: "deep", reduceAiTier: "light" });
    const original = mocks.workbenchReviewStart.mock.calls[0]![0];
    expect(runtime.pendingReadOnly.value).toBe(true);
    mocks.workbenchReviewDetail.mockResolvedValue({ workspaceId: "11", commandId: "121", jobId: "122",
      status: "running", operation: "humanize", contentItemId: savedHead.contentItemId,
      contentBodyId: savedHead.working!.contentBodyId, itemVersion: savedHead.version,
      bodyVersion: savedHead.working!.bodyVersion, bodyHash: savedHead.working!.bodyHash,
      quality: null, document: null, candidateBodyId: null, candidateBodyHash: null, errorMessage: "" });
    await runtime.retryPending();
    expect(mocks.workbenchReviewDetail).toHaveBeenCalledWith({ workspaceId: "11", requestId: original.requestId }, expect.anything());
    expect(mocks.workbenchReviewStart).toHaveBeenCalledOnce();
    expect(runtime.workbenchReview.value?.commandId).toBe("121");
  });

  it("retains the full-article candidate but refuses to overwrite changed text", async () => {
    savedHead = workspace(input("general", "independent", "article"));
    store.acceptHead(creativeClone(savedHead));
    runtime.workbenchReview.value = { workspaceId: "11", commandId: "121", jobId: "122", status: "completed",
      operation: "humanize", contentItemId: savedHead.contentItemId, contentBodyId: savedHead.working!.contentBodyId,
      itemVersion: savedHead.version, bodyVersion: savedHead.working!.bodyVersion, bodyHash: savedHead.working!.bodyHash,
      aiTasteMode: "deep", reduceAiTier: "standard", quality: null, document: creativeClone(store.document),
      candidateBodyId: "123", candidateBodyHash: "c".repeat(64), errorMessage: "" };
    store.document.title = "用户在任务期间继续修改的标题";
    expect(runtime.workbenchReviewCurrent.value).toBe(false);
    await runtime.adoptWorkbenchReview();
    expect(mocks.adopt).not.toHaveBeenCalled();
    expect(runtime.workbenchReview.value.document).not.toBeNull();
    expect(store.document.title).toBe("用户在任务期间继续修改的标题");
  });

  it("keeps new typing when its own completed review only appends a candidate", async () => {
    savedHead = workspace(input("general", "independent", "article"));
    store.acceptHead(creativeClone(savedHead));
    const baseVersion = savedHead.version;
    runtime.workbenchReview.value = { workspaceId: "11", commandId: "121", jobId: "122", status: "running",
      operation: "humanize", contentItemId: savedHead.contentItemId, contentBodyId: savedHead.working!.contentBodyId,
      itemVersion: baseVersion, bodyVersion: savedHead.working!.bodyVersion, bodyHash: savedHead.working!.bodyHash,
      aiTasteMode: "deep", reduceAiTier: "standard", quality: null, document: null,
      candidateBodyId: null, candidateBodyHash: null, errorMessage: "" };
    store.document.title = "任务期间继续编辑";
    savedHead = { ...savedHead, version: String(BigInt(baseVersion) + 1n) };
    mocks.workbenchReviewDetail.mockResolvedValue({ ...runtime.workbenchReview.value, status: "completed",
      candidateBodyId: "123", candidateBodyHash: "c".repeat(64), document: creativeClone(savedHead.working!.document),
      quality: { aiTasteScore: 12 } });
    await runtime.refresh();
    expect(store.document.title).toBe("任务期间继续编辑");
    expect(store.documentDirty).toBe(true);
    expect(store.conflict).toBe(false);
    expect(store.head?.version).toBe(savedHead.version);
    expect(runtime.workbenchQuality.value).toBeNull();
    expect(runtime.reviewCandidateOpen.value).toBe(true);
  });

  it("shows a rewritten candidate score only when that candidate is the displayed work", () => {
    savedHead = workspace(input("general", "independent", "article"));
    store.acceptHead(creativeClone(savedHead));
    runtime.workbenchReview.value = { workspaceId: "11", commandId: "121", jobId: "122", status: "completed",
      operation: "humanize", contentItemId: savedHead.contentItemId, contentBodyId: savedHead.working!.contentBodyId,
      itemVersion: savedHead.version, bodyVersion: savedHead.working!.bodyVersion, bodyHash: savedHead.working!.bodyHash,
      aiTasteMode: "deep", reduceAiTier: "standard", quality: { aiTasteScore: 12 },
      document: creativeClone(store.document), candidateBodyId: "123", candidateBodyHash: "c".repeat(64), errorMessage: "" };
    expect(runtime.workbenchQuality.value).toBeNull();
    store.acceptHead({ ...savedHead, working: { ...savedHead.working!, contentBodyId: "123", bodyHash: "c".repeat(64) } });
    expect(runtime.workbenchQuality.value).toEqual({ aiTasteScore: 12 });
  });
});
