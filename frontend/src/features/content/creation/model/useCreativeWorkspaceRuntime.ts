import { usePublishEntryStore } from "@/features/publish";
import { computed, inject, onBeforeUnmount, ref, shallowRef, unref, watch, type MaybeRef } from "vue";
import {
  isNavigationFailure,
  NavigationFailureType,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from "vue-router";
import { useEventListener, useTimeoutPoll } from "@vueuse/core";
import type { UserSessionPayload } from "@/features/user";
import { appMessage } from "@/shared/lib/notification";
import { cancelTask, useTaskFeedStore } from "@/features/execution/task";
import { confirmCommand } from "@/features/execution/command";
import { getImmutableImage, readImmutableImage } from "@/features/material";
import { cropContentImage } from "../api/content-image-crop.api";
import { recoverCreativeRequests } from "../api/creative-recovery.api";
import type { CreativeRecovery, CreativeRecoveryQuery } from "../api/creative-recovery.api";
import { listCreativeRecords } from "../api/creative-record.api";
import type { CreativeRecord, CreativeRecordKind, CreativeRecordPage } from "../api/creative-record.api";
import { adoptCreativeInspiration, adoptCreativeReplicaMethod, saveCreativeBrief, getCreativeBrief } from "../api/creative-brief.api";
import type {
  CreativeBriefSavePayload,
  CreativeBriefSnapshot,
  CreativeFactDecision,
  CreativeInspirationAdoptPayload,
} from "../api/creative-brief.api";
import { prepareCreativeBrief, freezeCreativeBrief, getCreativeBriefVersion } from "../api/creative-brief-version.api";
import type { CreativeBriefVersion } from "../api/creative-brief-version.api";
import {
  resolveCreativeSources,
  getCreativeSourceResolution,
  getCreativeSourceSnapshot,
  adoptCreativeSources,
} from "../api/creative-source.api";
import {
  createContentRevision,
  getContentRevisionWorkspace,
  getContentQualityReport,
  getContentRevision,
  freezeContentRevision,
  reopenContentRevision,
  listContentRevisions,
  adoptContentRevision,
  copyContentRevision,
  copyContentDraft,
  convertContentRevision,
} from "../api/content-revision.api";
import type {
  ContentDocument, ContentMediaRef, ContentRevision, ContentRevisionWorkspace, ContentQualityReport,
} from "../api/content-revision.api";
import {
  prepareCreativeGeneration,
  prepareCreativeImageRetry,
  startCreativeGeneration,
  getCreativeGeneration,
} from "../api/creative-generation.api";
import type { CreativeGeneration } from "../api/creative-generation.api";
import {
  prepareReplicaAnalysis,
  startReplicaAnalysis,
  getReplicaAnalysis,
  recoverReplicaAnalysis,
  adoptReplicaAnalysis,
} from "../api/creative-replica-analysis.api";
import {
  getContentEditAvailability,
  prepareContentEdit,
  startContentEdit,
  getContentEdit,
  recoverContentEdit,
  adoptContentEdit,
} from "../api/content-edit.api";
import type { ContentEditSelection } from "../api/content-edit.api";
import { prepareContentImageEdit, startContentImageEdit, getContentImageEdit, recoverContentImageEdit,
  adoptContentImageEdit } from "../api/content-image-edit.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { creativeDocumentKey } from "../lib/creative-document";
import {
  CREATIVE_AWAITING_CONFIRMATION,
  CREATIVE_PAGE_SIZE,
  CREATIVE_REFRESH_MS,
  creativeClone,
  useCreativeWorkspaceStore,
} from "./creative-workspace.store";
import { sameCreativeHead, useCreativeDocumentPersistence } from "./useCreativeDocumentPersistence";
import type { CreativeDocumentFlowScope } from "./useCreativeDocumentPersistence";
import { deriveCreativeFlow } from "./creative-flow";
import type { FlowContext, FlowStepResult } from "./creative-flow";
import { useCreativeFlowActions } from "./useCreativeFlowActions";
import { effectiveContentDefaults } from "@/features/account";
import { creativeInputStepIssue } from "./creative-input-steps";
import { exportFrozenWork } from "../lib/frozen-work-export";
import { readCreationLaunchPreset } from "./creation-launch";
import { contentWorkspaceRegistry } from "./content-workspace-registry";
import { getDefaultCreationModel } from "../api/creation-model.api";
import type { CreationModelPreview, CreationModelRole } from "../api/creation-model.api";
import { startWorkbenchReview, getWorkbenchReview, quoteWorkbenchReview } from "../api/content-workbench-review.api";
import type { WorkbenchReview, WorkbenchReviewRequest } from "../api/content-workbench-review.api";

/** 路由仅保存稳定定位，不携带正文、画像、Prompt 或确认摘要。 */
const LOCATOR_KEYS = [
  "workspaceId",
  "briefId",
  "itemId",
  "inputVersionId",
  "commandId",
  "candidateBodyId",
  "analysisCommandId",
  "editCommandId",
  "imageEditCommandId",
  "reviewCommandId",
  "sourceJobId",
  "copiedItemId",
] as const;
/** 页内发散只增加自身恢复定位，不切换创作稿或隐式保存条件。 */
const EXPANSION_QUERY_KEYS = new Set([
  "subscriptionExpansionRequestId", "subscriptionExpansionItemId", "subscriptionExpansionWorkspaceId",
  "hotspotManagedExpansionRequestId", "hotspotManagedExpansionItemId", "hotspotManagedExpansionWorkspaceId",
]);
/** 用户停止修改条件后再保存，避免每次按键都写入 Brief。 */
const CONDITION_SAVE_DELAY_MS = 800;
/** 写入前保存永久请求键，响应丢失时只读找回对应记录。 */
const REQUEST_LOCATORS = {
  briefRequestId: "briefId",
  itemRequestId: "itemId",
  inputRequestId: "inputVersionId",
  sourceRequestId: "sourceJobId",
  generationRequestId: "commandId",
  copyRequestId: "copiedItemId",
} as const;
type CreativeRouteKey = (typeof LOCATOR_KEYS)[number] | keyof typeof REQUEST_LOCATORS
  | "analysisRequestId" | "editRequestId" | "imageEditRequestId" | "reviewRequestId";
/** 只消费宿主提供的身份/空间摘要，不依赖 shell 运行时或全局激活账号。 */
type CreativeSession = Pick<UserSessionPayload, "activeWorkspaceId" | "authenticated" | "permissions" | "user">;
/** 不把全局激活账号变化作为本次创作身份变化。 */
const CONTENT_WRITE = "content.write";
/** 同一 Pinia 工作区可能因路由重定向短暂存在多个宿主，只有最新宿主可以改写共享工作状态。 */
const runtimeOwners = new WeakMap<object, symbol>();
/** 明确返回业务码的请求已经被服务端拒绝或收敛，不应继续占用原请求恢复态。 */
function isDeterministicMutationError(error: unknown): boolean {
  if (!error || typeof error !== "object") return false;
  const candidate = error as { code?: unknown; status?: unknown };
  const code = Number(candidate.code);
  if (Number.isFinite(code) && code > 0 && code !== 200) return true;
  const status = Number(candidate.status);
  return Number.isFinite(status) && status >= 400 && status < 500 && status !== 408 && status !== 429;
}

/** 新创作工作区编排；现有后台 Job 是唯一执行事实，不使用旧 NDJSON 生成。 */
export function useCreativeWorkspaceRuntime(options: { flushDocument?: () => boolean | Promise<boolean> } = {}) {
  const store = useCreativeWorkspaceStore();
  const taskFeed = useTaskFeedStore();
  const runtimeOwner = Symbol("creative-workspace-runtime");
  runtimeOwners.set(store, runtimeOwner);
  const ownsRuntime = () => runtimeOwners.get(store) === runtimeOwner;
  const shellSession = inject<MaybeRef<CreativeSession | null> | null>("shellSession", null);
  const session = computed(() => unref(shellSession));
  const route = useRoute();
  const router = useRouter();
  const publishEntry = usePublishEntryStore();
  const busy = ref("");
  const inputBusy = ref(false);
  const loading = ref(false);
  const available = ref(false);
  const pendingLabel = ref("");
  const pendingReadOnly = ref(false);
  const recoveryPending = ref(false);
  const preparationOpen = ref(false);
  const preparationError = ref("");
  const preparingEditor = ref(false);
  const conditionSaving = ref(false);
  const conditionAutosaving = ref(false);
  const conditionSaveError = ref("");
  const conditionAutosaveRequested = ref(false);
  const creationModels = ref<CreationModelPreview[]>([]);
  const modelLoading = ref(false);
  const modelError = ref("");
  const modelRefresh = ref(0);
  const generationOpen = ref(false);
  const analysisOpen = ref(false);
  const editOpen = ref(false);
  const imageEditOpen = ref(false);
  const editAvailable = ref<boolean | null>(null);
  const qualityReport = shallowRef<ContentQualityReport | null>(null);
  const workbenchReview = shallowRef<WorkbenchReview | null>(null);
  const reviewCandidateOpen = ref(false);
  const documentInteracting = ref(false);
  const comparisonOpen = ref(false);
  const comparison = shallowRef<{ head: ContentRevisionWorkspace; revision: ContentRevision | null } | null>(null);
  const recordsOpen = ref(false);
  const recordsLoading = ref(false);
  const recordsError = ref("");
  const recordsKind = ref<CreativeRecordKind>("work");
  const records = ref<CreativeRecordPage>({
    kind: "work",
    records: [],
    hasMore: false,
    nextUpdatedAt: null,
    nextRecordId: null,
  });
  const copiedRoute = ref("");
  const inspirationReturn = computed(() => {
    if (route.query["fromIdeas"] !== "1" || store.brief?.preview.input.entry !== "inspiration") return null;
    const subscriptionId = route.query["ideasSubscriptionItemId"];
    if (typeof subscriptionId === "string" && /^[1-9]\d{0,18}$/.test(subscriptionId)) {
      const type = route.query["ideasType"];
      const validTypes = ["hotlist", "article", "social", "image", "audio", "video"];
      const query: Record<string, string> = {
        type: typeof type === "string" && validTypes.includes(type) ? type : "article",
        view: "subscription", itemId: subscriptionId,
      };
      for (const [origin, destination] of [
        ["ideasChannelId", "channelId"], ["ideasPlatformId", "platformId"],
        ["ideasSubscriptionType", "subscriptionType"],
      ] as const) {
        const value = route.query[origin];
        if (typeof value === "string" && value.length <= 128 && value) query[destination] = value;
      }
      return { path: "/ideas", query };
    }
    const id = route.query["ideasHotspotId"];
    if (typeof id !== "string" || !/^[1-9]\d{0,18}$/.test(id)) return null;
    const query: Record<string, string> = { focusHotspotId: id };
    for (const [origin, destination] of [
      ["ideasPlatformId", "platformId"], ["ideasChannelId", "channelId"],
      ["ideasPlatformKey", "platformKey"], ["ideasChannelKey", "channelKey"],
    ] as const) {
      const value = route.query[origin];
      if (typeof value === "string" && value.length <= 128) query[destination] = value;
    }
    return { path: "/ideas", query };
  });
  const confirmation = ref<{ title: string; description: string; okText: string } | null>(null);
  let confirmResolve: ((answer: boolean) => void) | null = null;
  let pendingRetry: (() => Promise<void>) | null = null;
  let epoch = 0;
  let internalNavigation: { fullPath: string; epoch: number } | null = null;
  let readController = new AbortController();
  let documentFlowScope: CreativeDocumentFlowScope | null = null;
  let activeFlow: { current: () => boolean } | null = null;

  const workspaceId = computed(() => String(session.value?.activeWorkspaceId ?? ""));
  const identity = computed(() =>
    [
      workspaceId.value,
      String(session.value?.user?.id ?? ""),
      session.value?.authenticated,
      [...(session.value?.permissions ?? [])].sort().join(","),
    ].join(":")
  );
  const canWrite = computed(() => available.value && Boolean(session.value?.permissions?.includes(CONTENT_WRITE)));
  watch(
    [identity, available, () => store.input.creationMode, () => store.input.contentType,
      () => store.input.creationMethod, modelRefresh],
    async ([, readable, mode, contentType, method], _previous, onCleanup) => {
      creationModels.value = [];
      modelError.value = "";
      modelLoading.value = false;
      if (!readable || mode !== "social" || method === "independent" || (contentType !== "article" && contentType !== "image")) return;
      const request = new AbortController();
      onCleanup(() => request.abort());
      const roles: CreationModelRole[] = [contentType === "image" ? "image" : "executor"];
      if (contentType === "article" || method === "replica") roles.push("strategy");
      modelLoading.value = true;
      try {
        const models = await Promise.all(roles.map((role) => getDefaultCreationModel({
          workspaceId: workspaceId.value, role,
        }, request.signal)));
        if (!request.signal.aborted) creationModels.value = models;
      } catch (error) {
        if (!request.signal.aborted) modelError.value = error instanceof Error ? error.message : "模型配置读取失败，请重试";
      } finally {
        if (!request.signal.aborted) modelLoading.value = false;
      }
    },
    { immediate: true },
  );
  const operationLocked = computed(() =>
    Boolean(
      busy.value || inputBusy.value || loading.value || pendingLabel.value || recoveryPending.value || !canWrite.value
    )
  );
  const documentPersistence = useCreativeDocumentPersistence({
    workspaceId: () => workspaceId.value,
    enabled: () => !operationLocked.value && store.workspaceSupported,
    flowEnabled: (scope) => scope === documentFlowScope && scope.current() && canWrite.value
      && store.workspaceSupported && !inputBusy.value && !loading.value && !pendingLabel.value && !recoveryPending.value,
    interactive: () =>
      Boolean(
        documentInteracting.value ||
        comparisonOpen.value ||
        confirmation.value ||
        preparationOpen.value ||
        generationOpen.value ||
        analysisOpen.value ||
        editOpen.value ||
        imageEditOpen.value
      ),
  });
  const locked = computed(
    () => operationLocked.value || !store.workspaceSupported || documentPersistence.busy.value || documentPersistence.pending.value
  );
  /**
   * 条件面板使用的输入锁。面板自己的读取/选择 busy 由面板内部管理，不能再次
   * 通过宿主的 busy-change 回传后把同一个请求判定为过期；宿主写动作仍使用 locked。
   */
  const inputLocked = computed(
    () => Boolean(
      (!conditionAutosaving.value && (busy.value || pendingLabel.value))
        || loading.value || recoveryPending.value || !canWrite.value
        || !store.workspaceSupported || documentPersistence.busy.value || documentPersistence.pending.value
    )
  );
  // 在途保存、待核对和冲突均不阻止继续编辑本地稿；有副作用的其他动作仍串行执行。
  const documentReadOnly = computed(
    () =>
      operationLocked.value ||
      !store.workspaceSupported ||
      Boolean(confirmation.value) ||
      comparisonOpen.value ||
      preparationOpen.value ||
      generationOpen.value ||
      analysisOpen.value ||
      editOpen.value ||
      imageEditOpen.value
  );
  const navigationBusy = computed(() =>
    Boolean(busy.value || inputBusy.value || loading.value || documentPersistence.busy.value)
  );
  const canSaveDocument = documentPersistence.canSave;
  const canUseServerDocument = computed(
    () =>
      !operationLocked.value &&
      !documentPersistence.busy.value &&
      Boolean(comparison.value && documentPersistence.canUseRemote(comparison.value.head))
  );
  const hasRunningJob = computed(() =>
    [store.sourceJob?.status, store.generation?.job?.status, store.replicaAnalysis?.job?.status,
      store.edit?.job?.status, store.imageEdit?.job?.status, workbenchReview.value?.status].some(
      (status) => status === "queued" || status === "running"
    )
  );
  // 只在取得真实 Job 或状态变化时刷新。准备报价和确认超时均不增加任务数。
  watch(() => [store.sourceJob, store.generation?.job, store.replicaAnalysis?.job, store.edit?.job,
    store.imageEdit?.job, workbenchReview.value].map((job) => job?.jobId ? job.jobId + ":" + job.status : "").join("|"),
    (current, previous) => {
      if (current !== previous && current.split("|").some(Boolean) && ownsRuntime()) taskFeed.changed(workspaceId.value);
    });
  const generationUnresolved = computed(() =>
    Boolean(
      store.generation &&
      ((!store.generation.job && store.generation.commandStatus === CREATIVE_AWAITING_CONFIRMATION) ||
        store.generation.job?.status === "queued" ||
        store.generation.job?.status === "running")
    )
  );
  const analysisCurrent = computed(() => Boolean(
    store.replicaAnalysis && store.brief
    && store.replicaAnalysis.briefId === store.brief.briefId
    && store.replicaAnalysis.briefVersion === store.brief.version
    && store.replicaAnalysis.sourceSnapshotId === store.brief.sourceSnapshotId
    && store.replicaAnalysis.sourceSnapshotHash === store.sourceSnapshot?.snapshotHash
  ));
  const analysisUnresolved = computed(() => Boolean(store.replicaAnalysis
    && (!store.replicaAnalysis.job && store.replicaAnalysis.commandStatus === CREATIVE_AWAITING_CONFIRMATION
      || store.replicaAnalysis.job?.status === "queued" || store.replicaAnalysis.job?.status === "running")));
  const editUnresolved = computed(() => Boolean(store.edit
    && (!store.edit.job && store.edit.commandStatus === CREATIVE_AWAITING_CONFIRMATION
      || store.edit.job?.status === "queued" || store.edit.job?.status === "running")));
  const editCurrent = computed(() => Boolean(store.edit && store.head?.working
    && store.edit.contentItemId === store.head.contentItemId
    && store.edit.baseBodyId === store.head.working.contentBodyId
    && store.edit.baseItemVersion === store.head.version
    && store.edit.baseBodyVersion === store.head.working.bodyVersion
    && store.edit.baseBodyHash === store.head.working.bodyHash));
  const imageEditCurrent = computed(() => Boolean(store.imageEdit && store.head?.working
    && store.imageEdit.workspaceId === workspaceId.value
    && store.imageEdit.contentItemId === store.head.contentItemId
    && store.imageEdit.baseBodyId === store.head.working.contentBodyId
    && store.imageEdit.baseItemVersion === store.head.version
    && store.imageEdit.baseBodyVersion === store.head.working.bodyVersion
    && store.imageEdit.baseBodyHash === store.head.working.bodyHash));
  const imageEditUnresolved = computed(() => Boolean(store.imageEdit
    && (!store.imageEdit.job && store.imageEdit.commandStatus === CREATIVE_AWAITING_CONFIRMATION
      || store.imageEdit.job?.status === "queued" || store.imageEdit.job?.status === "running")));
  const factConflicts = computed(() => store.sourceSnapshot?.conflicts ?? []);
  const factDecisions = computed(() => store.input.factDecisions ?? []);
  const unresolvedFactConflicts = computed(() => factConflicts.value.filter((conflict) =>
    !factDecisions.value.some((decision) => decision.conflictKey === conflict.conflictKey
      && decision.sourceSnapshotId === store.sourceSnapshot?.snapshotId
      && decision.sourceSnapshotHash === store.sourceSnapshot?.snapshotHash
      && decision.briefVersion === store.brief?.version
      && (decision.selectedSourceOrdinal !== null || Boolean(decision.resolutionNote?.trim())))
  ));
  const qualityCurrent = computed(() => Boolean(qualityReport.value && store.head?.working
    && !store.documentDirty && !store.conflict
    && qualityReport.value.workspaceId === workspaceId.value
    && qualityReport.value.contentItemId === store.head.contentItemId
    && qualityReport.value.contentBodyId === store.head.working.contentBodyId
    && qualityReport.value.itemVersion === store.head.version
    && qualityReport.value.bodyVersion === store.head.working.bodyVersion
    && qualityReport.value.bodyHash === store.head.working.bodyHash));
  const workbenchReviewCurrent = computed(() => Boolean(workbenchReview.value && store.head?.working
    && !store.documentDirty && !store.conflict
    && workbenchReview.value.workspaceId === workspaceId.value
    && workbenchReview.value.contentItemId === store.head.contentItemId
    && workbenchReview.value.contentBodyId === store.head.working.contentBodyId
    && workbenchReview.value.bodyVersion === store.head.working.bodyVersion
    && workbenchReview.value.bodyHash === store.head.working.bodyHash));
  const workbenchReviewRunning = computed(() => Boolean(workbenchReview.value
    && ["queued", "running"].includes(workbenchReview.value.status)));
  const workbenchQuality = computed(() => {
    const review = workbenchReview.value;
    if (!review?.quality || review.workspaceId !== workspaceId.value || !store.head?.working
      || review.contentItemId !== store.head.contentItemId || store.documentDirty || store.conflict)
      return null;
    const analyzedHash = review.operation === "humanize" ? review.candidateBodyHash : review.bodyHash;
    return store.head.working.bodyHash === analyzedHash ? review.quality : null;
  });

  function locator(key: (typeof LOCATOR_KEYS)[number]) {
    const value = route.query[key];
    return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value) ? value : "";
  }
  function routeIdentity() {
    return JSON.stringify([
      ...LOCATOR_KEYS, ...Object.keys(REQUEST_LOCATORS),
      "launchMode", "launchMethod", "launchContentType", "launchAccountId", "launchSourceUrl", "launchSourceLabel",
      "launchIntent", "launchNotes", "launchHotspotItemId", "launchHotspotAngle", "launchSourceExcerpt",
      "analysisRequestId",
      "editRequestId",
      "imageEditRequestId",
      "reviewRequestId",
    ].map((key) => route.query[key] ?? ""));
  }
  function context(signal?: AbortSignal) {
    const original = epoch;
    const id = workspaceId.value;
    const current = () =>
      ownsRuntime() && epoch === original && Boolean(id) && available.value && !signal?.aborted;
    const check = () => {
      if (!current()) throw new Error("创作上下文已变化");
    };
    return {
      id,
      current,
      check,
      async wait<T>(promise: Promise<T>) {
        const result = await promise;
        check();
        return result;
      },
    };
  }
  async function locate(values: Partial<Record<CreativeRouteKey, string | null>>) {
    const ctx = context();
    const query = { ...route.query, workspaceId: workspaceId.value, ...values };
    if ("commandId" in values && values.commandId !== locator("commandId")) delete query.candidateBodyId;
    const navigation = { fullPath: router.resolve({ path: "/creation", query }).fullPath, epoch };
    internalNavigation = navigation;
    try {
      const failure = await router.replace({ path: "/creation", query });
      ctx.check();
      if (failure && !isNavigationFailure(failure, NavigationFailureType.duplicated))
        throw new Error("未能保存创作位置，请重试原操作");
    } finally {
      if (internalNavigation === navigation) internalNavigation = null;
    }
  }
  function isInternalNavigation(fullPath: string) {
    return internalNavigation?.fullPath === fullPath && internalNavigation.epoch === epoch;
  }
  function notify(error: unknown) {
    const reason = error instanceof Error && "code" in error && Number(error.code) === 22002
      && error.message === "Command 状态不正确"
      ? "系统未能确认本次创作请求，请刷新页面后重试。"
      : error instanceof Error ? error.message : "操作未完成，请稍后重试";
    appMessage.error(reason);
    return reason;
  }
  function applyCreationLaunchPreset() {
    if (route.query["briefId"] || route.query["itemId"] || route.query["inputVersionId"]
        || route.query["sourceJobId"] || route.query["commandId"] || route.query["analysisCommandId"]
        || route.query["imageEditCommandId"] || recoveryPending.value) return;
    const launch = readCreationLaunchPreset(route.query);
    if (!launch) return;
    store.changeInput({
      creationMode: launch.mode,
      creationMethod: launch.method ?? (launch.mode === "social" ? null : "independent"),
      contentType: launch.contentType ?? (launch.mode === "social" ? null : "article"),
      presentationSubtype: launch.contentType === "image" ? "imageGallery" : null,
      accountId: null,
      sceneKey: null,
      ...(launch.source ? {
        sources: [
          launch.source,
          ...(launch.sourceExcerpt
            ? [{ kind: "text" as const, text: launch.sourceExcerpt, label: "用户提供的原文摘录" }]
            : []),
        ],
      } : {}),
      ...(launch.intent ? { intent: launch.intent } : {}),
      ...(launch.notes ? { requirements: { notes: launch.notes } } : {}),
    });
  }
  async function readRecords(kind: CreativeRecordKind, reset = true) {
    if (!available.value || recordsLoading.value) return;
    const original = epoch;
    const cursor =
      reset || records.value.kind !== kind
        ? {}
        : {
            beforeUpdatedAt: records.value.nextUpdatedAt ?? undefined,
            beforeRecordId: records.value.nextRecordId ?? undefined,
          };
    recordsLoading.value = true;
    recordsError.value = "";
    try {
      const query = {
        workspaceId: workspaceId.value,
        kind,
        limit: CREATIVE_PAGE_SIZE,
      } as {
        workspaceId: string;
        kind: CreativeRecordKind;
        limit: number;
        beforeUpdatedAt?: string;
        beforeRecordId?: string;
      };
      if (cursor.beforeUpdatedAt && cursor.beforeRecordId) {
        query.beforeUpdatedAt = cursor.beforeUpdatedAt;
        query.beforeRecordId = cursor.beforeRecordId;
      }
      const page = await listCreativeRecords(query, readController.signal);
      if (epoch !== original || !available.value) return;
      records.value =
        reset || records.value.kind !== kind ? page : { ...page, records: [...records.value.records, ...page.records] };
    } catch (error) {
      if (epoch === original && !readController.signal.aborted) {
        recordsError.value = error instanceof Error ? error.message : "记录目录读取失败";
      }
    } finally {
      if (epoch === original) recordsLoading.value = false;
    }
  }
  async function openRecords(kind: CreativeRecordKind = "work") {
    if (navigationBusy.value || !available.value) return;
    recordsKind.value = kind;
    recordsOpen.value = true;
    await readRecords(kind, true);
  }
  async function openRecord(record: CreativeRecord) {
    if (navigationBusy.value || !available.value) return;
    const original = epoch;
    if (!(await allowLeave()) || epoch !== original) return;
    recordsOpen.value = false;
    await router.push({
      path: "/creation",
      query: {
        workspaceId: workspaceId.value,
        briefId: record.briefId,
        ...(record.contentItemId ? { itemId: record.contentItemId } : {}),
        ...(record.commandId ? { commandId: record.commandId } : {}),
      },
    });
  }
  async function perform<T>(
    label: string, action: () => Promise<T>, onError: (error: unknown) => void = notify,
  ): Promise<T | undefined> {
    if (navigationBusy.value || !available.value) return undefined;
    const original = epoch;
    busy.value = label;
    poll.pause();
    readController.abort();
    readController = new AbortController();
    try {
      return await action();
    } catch (error) {
      if (epoch === original) onError(error);
      return undefined;
    } finally {
      if (epoch === original) {
        busy.value = "";
        if (hasRunningJob.value && !pendingLabel.value && !recoveryPending.value) poll.resume();
      }
    }
  }
  // 失败后保留原载荷和请求键；重试不会根据新表单、CAS 或默认值重建写请求。
  async function mutate<T>(
    label: string,
    call: () => Promise<T>,
    accept: (result: T) => Promise<void> | void,
    markers?: Partial<Record<CreativeRouteKey, string | null>>,
    recovery: "retryOriginal" | "readOnly" = "retryOriginal"
  ) {
    const ctx = context();
    const previousMarkers: Partial<Record<CreativeRouteKey, string | null>> = {};
    if (markers) {
      for (const key of Object.keys(markers) as CreativeRouteKey[]) {
        const value = route.query[key];
        previousMarkers[key] = typeof value === "string" ? value : null;
      }
    }
    pendingRetry = recovery === "readOnly"
      ? async () => { await restore(); }
      : () => perform(label, async () => {
        ctx.check();
        await mutate(label, call, accept, markers);
      }).then(() => undefined);
    pendingLabel.value = label;
    pendingReadOnly.value = recovery === "readOnly";
    try {
      if (markers) await ctx.wait(locate(markers));
      const result = await ctx.wait(call());
      await accept(result);
      ctx.check();
      pendingRetry = null;
      pendingLabel.value = "";
      pendingReadOnly.value = false;
      return result;
    } catch (error) {
      /*
       * 业务错误意味着本次请求没有被接受，不能把已写入路由的 requestId
       * 当作 unknown 保留；网络/超时/5xx 没有这个证明，必须保留原键进入恢复态。
       */
      if (isDeterministicMutationError(error) && ctx.current()) {
        if (markers && Object.keys(previousMarkers).length) {
          try {
            await ctx.wait(locate(previousMarkers));
          } catch {
            // 路由回滚失败时仍清理当前动作锁，避免把确定性拒绝伪装成可重试请求。
          }
        }
        pendingRetry = null;
        pendingLabel.value = "";
        pendingReadOnly.value = false;
      } else if (ctx.current()) {
        recoveryPending.value = true;
      }
      throw error;
    }
  }
  function confirm(title: string, description: string, okText = "确认"): Promise<boolean> {
    if (confirmResolve) confirmResolve(false);
    confirmation.value = { title, description, okText };
    return new Promise((resolve) => {
      confirmResolve = resolve;
    });
  }
  function answerConfirmation(answer: boolean) {
    confirmation.value = null;
    confirmResolve?.(answer);
    confirmResolve = null;
  }
  async function allowLeave(updateLocation = true) {
    if (options.flushDocument && !(await options.flushDocument())) return false;
    if (navigationBusy.value) {
      appMessage.info("当前操作尚未返回，请稍候");
      return false;
    }
    if (pendingLabel.value || recoveryPending.value || documentPersistence.pending.value) {
      appMessage.info("请先核对原保存结果，当前填写内容已保留");
      return false;
    }
    if (!store.dirty) return true;
    const saved = await performFlow<CreativeBriefSnapshot | ContentRevisionWorkspace | null>("保存后返回", async () => {
      if (store.inputDirty) {
        const conditions = await saveConditionsCore(updateLocation);
        if (conditions.kind !== "done") return conditions;
      }
      if (store.documentDirty && store.head?.working) return saveWorkForFlow(store.head);
      return { kind: "done", value: store.brief };
    });
    if (saved.kind !== "done" || store.dirty) {
      if (saved.kind === "blocked" && saved.notified) return false;
      preparationError.value ||= saved.kind === "blocked" ? saved.reason : "保存尚未确认，已保留当前内容，请重试";
      return false;
    }
    return true;
  }
  function returnToPreparation() {
    if (navigationBusy.value) return;
    store.panel = "conditions";
  }
  function localReturnPath(value: unknown) {
    if (typeof value !== "string" || !value.startsWith("/") || value.startsWith("//")) return null;
    try {
      const url = new URL(value, window.location.origin);
      return url.origin === window.location.origin && url.pathname !== "/creation"
        ? `${url.pathname}${url.search}${url.hash}` : null;
    } catch { return null; }
  }
  async function leavePreparation() {
    if (!(await allowLeave())) return false;
    const target = inspirationReturn.value
      ?? localReturnPath(route.query["returnTo"])
      ?? localReturnPath(router.options?.history.state["back"])
      ?? "/";
    await router.push(target);
    return true;
  }
  onBeforeRouteLeave(() => allowLeave(false));
  onBeforeRouteUpdate(async (to, from) => {
    if (isInternalNavigation(to.fullPath) || to.fullPath === from.fullPath) return true;
    const keys = new Set([...Object.keys(to.query), ...Object.keys(from.query)]);
    if (to.path === from.path && to.hash === from.hash && JSON.stringify(to.params) === JSON.stringify(from.params)
        && [...keys].every((key) => EXPANSION_QUERY_KEYS.has(key)
          || JSON.stringify(to.query[key]) === JSON.stringify(from.query[key]))) return true;
    return allowLeave(false);
  });
  useEventListener(window, "beforeunload", (event: BeforeUnloadEvent) => {
    if (
      !store.dirty &&
      !pendingLabel.value &&
      !recoveryPending.value &&
      !navigationBusy.value &&
      !documentPersistence.pending.value
    )
      return;
    event.preventDefault();
    event.returnValue = "";
  });

  async function readSources(ctx = context(readController.signal), current?: NonNullable<typeof store.sourceJob>) {
    if (!store.sourceJob) return;
    const job = current ?? await ctx.wait(
      getCreativeSourceResolution({ workspaceId: ctx.id, jobId: store.sourceJob.jobId }, readController.signal)
    );
    store.sourceJob = job;
    if (job.snapshotId && store.sourceSnapshot?.snapshotId !== job.snapshotId) {
      store.sourceSnapshot = await ctx.wait(
        getCreativeSourceSnapshot({ workspaceId: ctx.id, snapshotId: job.snapshotId }, readController.signal)
      );
    }
  }
  async function readRevisions(ctx = context(readController.signal)) {
    if (!store.head) return;
    store.revisions = await ctx.wait(
      listContentRevisions(
        {
          workspaceId: ctx.id,
          contentItemId: store.head.contentItemId,
          page: store.page,
          size: CREATIVE_PAGE_SIZE,
          ...(store.head.contentType === "article" && store.panel === "document" ? { historyOnly: true } : {}),
        },
        readController.signal
      )
    );
  }
  async function readGeneration(ctx = context(readController.signal)) {
    if (!store.generation) return;
    store.generation = await ctx.wait(
      getCreativeGeneration({ workspaceId: ctx.id, commandId: store.generation.commandId }, readController.signal)
    );
    if (store.generation.outcome) {
      await readRevisions(ctx);
    }
  }
  async function readReplicaAnalysis(ctx = context(readController.signal)) {
    if (!store.replicaAnalysis) return;
    store.replicaAnalysis = await ctx.wait(
      getReplicaAnalysis({ workspaceId: ctx.id, commandId: store.replicaAnalysis.commandId }, readController.signal)
    );
  }
  async function readEdit(ctx = context(readController.signal)) {
    if (!store.edit || editAvailable.value !== true) return;
    store.edit = await ctx.wait(
      getContentEdit({ workspaceId: ctx.id, commandId: store.edit.commandId }, readController.signal)
    );
  }
  async function readImageEdit(ctx = context(readController.signal)) {
    if (!store.imageEdit) return;
    store.imageEdit = await ctx.wait(getContentImageEdit(
      { workspaceId: ctx.id, commandId: store.imageEdit.commandId }, readController.signal));
  }
  async function readWorkbenchReview(ctx = context(readController.signal)) {
    const previous = workbenchReview.value;
    if (!previous) return;
    const result = await ctx.wait(getWorkbenchReview({ workspaceId: ctx.id, commandId: previous.commandId }, readController.signal));
    if (!result || result.contentItemId !== previous.contentItemId) throw new Error("原检测任务与作品不匹配。");
    await acceptWorkbenchReview(result, ctx);
  }
  async function acceptWorkbenchReview(result: WorkbenchReview, ctx = context(readController.signal)) {
    const newlyCompleted = result.status === "completed" && (workbenchReview.value?.commandId !== result.commandId
      || workbenchReview.value.status !== "completed");
    if (newlyCompleted && result.candidateBodyId && store.head?.contentItemId === result.contentItemId) {
      const base = store.head;
      const head = await ctx.wait(getContentRevisionWorkspace(
        { workspaceId: ctx.id, contentItemId: result.contentItemId }, readController.signal));
      // 本任务只追加候选且工作行未变时，推进自己的头版本，保留任务期间继续输入的文字。
      if (store.head === base && store.documentDirty && !store.conflict && !documentPersistence.pending.value
        && base.version === result.itemVersion && head.version === String(BigInt(result.itemVersion) + 1n)
        && head.workspaceId === base.workspaceId && head.contentItemId === base.contentItemId
        && head.frozenBodyId === base.frozenBodyId
        && head.working?.contentBodyId === base.working?.contentBodyId
        && head.working?.bodyVersion === base.working?.bodyVersion
        && head.working?.bodyHash === base.working?.bodyHash)
        store.head = head;
      else documentPersistence.observe(head);
      await readRevisions(ctx);
    }
    workbenchReview.value = result;
    if (newlyCompleted && result.document) reviewCandidateOpen.value = true;
  }
  async function readCurrent(ctx = context(readController.signal)) {
    if (store.brief) {
      const value = await ctx.wait(
        getCreativeBrief({ workspaceId: ctx.id, briefId: store.brief.briefId }, readController.signal)
      );
      if (!store.inputDirty) store.acceptBrief(value);
      // 有本地修改时连头 CAS 也不替换，避免随后以新 CAS 覆盖他人更新。
    }
    await readWorkbenchReview(ctx);
    if (store.head) {
      const value = await ctx.wait(
        getContentRevisionWorkspace(
          { workspaceId: ctx.id, contentItemId: store.head.contentItemId },
          readController.signal
        )
      );
      documentPersistence.observe(value);
      await readRevisions(ctx);
    }
    await readSources(ctx);
    await readGeneration(ctx);
    await readReplicaAnalysis(ctx);
    await readEdit(ctx);
    await readImageEdit(ctx);
  }
  const pollDelay = ref(CREATIVE_REFRESH_MS);
  const pollPaused = ref(false);
  function resumeProgress() {
    if (navigationBusy.value || pendingLabel.value || recoveryPending.value || !available.value) return;
    pollDelay.value = CREATIVE_REFRESH_MS;
    pollPaused.value = false;
    poll.resume();
  }
  const poll = useTimeoutPoll(
    async () => {
      if (
        document.hidden ||
        busy.value ||
        loading.value ||
        pendingLabel.value ||
        recoveryPending.value ||
        !available.value
      )
        return;
      const original = epoch;
      const signal = readController.signal;
      try {
        const ctx = context(signal);
        const source = store.sourceJob;
        if (source && (["queued", "running"].includes(source.status)
            || (source.snapshotId && store.sourceSnapshot?.snapshotId !== source.snapshotId))) await readSources(ctx);
        await readGeneration(ctx);
        await readReplicaAnalysis(ctx);
        await readEdit(ctx);
        await readImageEdit(ctx);
        await readWorkbenchReview(ctx);
        pollDelay.value = CREATIVE_REFRESH_MS;
        pollPaused.value = false;
        if (!hasRunningJob.value) poll.pause();
      } catch (error) {
        if (epoch === original && !signal.aborted) {
          // 查询异常只影响读取频率，不能把任务标为失败或重新提交生成。
          const status = error && typeof error === "object" && "status" in error ? Number(error.status) : 0;
          const code = error && typeof error === "object" && "code" in error ? Number(error.code) : 0;
          if ([401, 403, 404].includes(status) || code === 15066) {
            pollPaused.value = true;
            poll.pause();
          } else {
            pollDelay.value = Math.min(30000, pollDelay.value * 2);
          }
        }
      }
    },
    pollDelay,
    { immediate: false }
  );

  async function restore() {
    if (!ownsRuntime()) return;
    pollDelay.value = CREATIVE_REFRESH_MS;
    pollPaused.value = false;
    epoch++;
    activeFlow = null;
    documentFlowScope = null;
    documentPersistence.reset();
    const original = epoch;
    readController.abort();
    readController = new AbortController();
    poll.pause();
    answerConfirmation(false);
    pendingRetry = null;
    pendingLabel.value = "";
    pendingReadOnly.value = false;
    busy.value = "";
    inputBusy.value = false;
    loading.value = false;
    recoveryPending.value = false;
    generationOpen.value = false;
    analysisOpen.value = false;
    editOpen.value = false;
    imageEditOpen.value = false;
    workbenchReview.value = null;
    reviewCandidateOpen.value = false;
    editAvailable.value = null;
    preparationOpen.value = false;
    conditionSaving.value = false;
    conditionAutosaving.value = false;
    conditionSaveError.value = "";
    conditionAutosaveRequested.value = false;
    preparationError.value = "";
    preparingEditor.value = false;
    documentInteracting.value = false;
    comparisonOpen.value = false;
    comparison.value = null;
    copiedRoute.value = "";
    recordsOpen.value = false;
    recordsLoading.value = false;
    recordsError.value = "";
    recordsKind.value = "work";
    records.value = {
      kind: "work",
      records: [],
      hasMore: false,
      nextUpdatedAt: null,
      nextRecordId: null,
    };
    store.reset();
    available.value = Boolean(
      workspaceId.value &&
      session.value?.authenticated &&
      (!route.query["workspaceId"] || locator("workspaceId") === workspaceId.value)
    );
    if (!available.value) return;
    for (const key of LOCATOR_KEYS) {
      if (route.query[key] && !locator(key)) {
        available.value = false;
        appMessage.error("创作位置无效");
        return;
      }
    }
    // 先显示入口要求的目标形式，避免异步恢复期间把图片入口短暂显示成默认图文。
    applyCreationLaunchPreset();
    loading.value = true;
    const ctx = context(readController.signal);
    try {
      try {
        editAvailable.value = (await ctx.wait(
          getContentEditAvailability({ workspaceId: ctx.id }, readController.signal)
        )).available;
      } catch {
        ctx.check();
        editAvailable.value = false;
      }
      const recoveryQuery: CreativeRecoveryQuery = { workspaceId: ctx.id };
      for (const key of Object.keys(REQUEST_LOCATORS) as (keyof typeof REQUEST_LOCATORS)[]) {
        const value = route.query[key];
        if (value == null) continue;
        if (typeof value !== "string" || !/^[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}$/.test(value))
          throw new Error("原请求定位无效");
        if (!locator(REQUEST_LOCATORS[key])) recoveryQuery[key] = value;
      }
      const analysisRequestId = route.query["analysisRequestId"];
      if (analysisRequestId != null) {
        if (typeof analysisRequestId !== "string"
            || !/^[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}$/.test(analysisRequestId))
          throw new Error("原分析请求定位无效");
        if (!locator("analysisCommandId")) {
          const recoveredAnalysis = await ctx.wait(
            recoverReplicaAnalysis({ workspaceId: ctx.id, requestId: analysisRequestId }, readController.signal)
          );
          if (recoveredAnalysis.observed && recoveredAnalysis.analysis) {
            store.replicaAnalysis = recoveredAnalysis.analysis;
            await ctx.wait(locate({ analysisCommandId: recoveredAnalysis.analysis.commandId, analysisRequestId: null }));
          } else recoveryPending.value = true;
        }
      }
      const editRequestId = route.query["editRequestId"];
      if (editRequestId != null) {
        if (typeof editRequestId !== "string"
            || !/^[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}$/.test(editRequestId))
          throw new Error("原编辑请求定位无效");
        if (!locator("editCommandId") && editAvailable.value) {
          const recoveredEdit = await ctx.wait(
            recoverContentEdit({ workspaceId: ctx.id, requestId: editRequestId }, readController.signal)
          );
          if (recoveredEdit.observed && recoveredEdit.edit) {
            store.edit = recoveredEdit.edit;
            await ctx.wait(locate({ editCommandId: recoveredEdit.edit.commandId, editRequestId: null }));
          } else recoveryPending.value = true;
        }
      }
      const imageEditRequestId = route.query["imageEditRequestId"];
      if (imageEditRequestId != null) {
        if (typeof imageEditRequestId !== "string" || !/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(imageEditRequestId))
          throw new Error("原图片请求定位无效");
        if (!locator("imageEditCommandId")) {
          const recoveredImageEdit = await ctx.wait(recoverContentImageEdit(
            { workspaceId: ctx.id, requestId: imageEditRequestId }, readController.signal));
          if (recoveredImageEdit.observed && recoveredImageEdit.edit) {
            store.imageEdit = recoveredImageEdit.edit;
            await ctx.wait(locate({ imageEditCommandId: recoveredImageEdit.edit.commandId, imageEditRequestId: null }));
          } else recoveryPending.value = true;
        }
      }
      const reviewRequestId = route.query["reviewRequestId"];
      if (reviewRequestId != null && !locator("reviewCommandId")) {
        if (typeof reviewRequestId !== "string" || !/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(reviewRequestId))
          throw new Error("原检测请求定位无效");
        const recoveredReview = await ctx.wait(getWorkbenchReview({ workspaceId: ctx.id, requestId: reviewRequestId }, readController.signal));
        if (recoveredReview) {
          workbenchReview.value = recoveredReview;
          await ctx.wait(locate({ reviewCommandId: recoveredReview.commandId, reviewRequestId: null }));
        } else recoveryPending.value = true;
      }
      const recovered: Partial<CreativeRecovery> =
        Object.keys(recoveryQuery).length > 1
          ? await ctx.wait(recoverCreativeRequests(recoveryQuery, readController.signal))
          : {};
      const refs: Partial<Record<CreativeRouteKey, string>> = {};
      for (const key of Object.keys(REQUEST_LOCATORS) as (keyof typeof REQUEST_LOCATORS)[]) {
        const value = recovered[REQUEST_LOCATORS[key]];
        if (value) refs[REQUEST_LOCATORS[key]] = value;
        else if (recoveryQuery[key]) recoveryPending.value = true;
      }
      if (Object.keys(refs).length) await ctx.wait(locate(refs));
      if (locator("commandId")) {
        store.generation = await ctx.wait(
          getCreativeGeneration({ workspaceId: ctx.id, commandId: locator("commandId") }, readController.signal)
        );
      }
      if (locator("analysisCommandId")) {
        store.replicaAnalysis = await ctx.wait(
          getReplicaAnalysis({ workspaceId: ctx.id, commandId: locator("analysisCommandId") }, readController.signal)
        );
      }
      if (locator("editCommandId") && editAvailable.value) {
        store.edit = await ctx.wait(
          getContentEdit({ workspaceId: ctx.id, commandId: locator("editCommandId") }, readController.signal)
        );
      }
      if (locator("imageEditCommandId")) {
        store.imageEdit = await ctx.wait(getContentImageEdit(
          { workspaceId: ctx.id, commandId: locator("imageEditCommandId") }, readController.signal));
      }
      if (locator("reviewCommandId")) {
        workbenchReview.value = await ctx.wait(getWorkbenchReview({ workspaceId: ctx.id, commandId: locator("reviewCommandId") }, readController.signal));
        if (!workbenchReview.value) throw new Error("原检测任务不存在，请保留当前作品后重新发起检测。");
      }
      const itemId = locator("itemId") || store.generation?.request.contentItemId
        || store.edit?.contentItemId || store.imageEdit?.contentItemId || workbenchReview.value?.contentItemId;
      if (itemId) {
        const head = await ctx.wait(
          getContentRevisionWorkspace({ workspaceId: ctx.id, contentItemId: itemId }, readController.signal)
        );
        if (store.generation && store.generation.request.contentItemId !== head.contentItemId)
          throw new Error("任务与作品不匹配");
        if (store.edit && store.edit.contentItemId !== head.contentItemId)
          throw new Error("编辑任务与作品不匹配");
        if (store.imageEdit && store.imageEdit.contentItemId !== head.contentItemId)
          throw new Error("图片任务与作品不匹配");
        if (workbenchReview.value && workbenchReview.value.contentItemId !== head.contentItemId)
          throw new Error("检测任务与作品不匹配");
        store.acceptHead(head);
        store.panel = "document";
      }
      if (locator("sourceJobId")) {
        store.sourceJob = await ctx.wait(
          getCreativeSourceResolution({ workspaceId: ctx.id, jobId: locator("sourceJobId") }, readController.signal)
        );
      }
      const briefId = locator("briefId") || store.head?.briefId
        || store.generation?.inputVersion.preparation.briefId || store.replicaAnalysis?.briefId || store.sourceJob?.briefId;
      if (briefId) {
        if (store.head && store.head.briefId !== briefId) throw new Error("条件与作品不匹配");
        store.acceptBrief(await ctx.wait(getCreativeBrief({ workspaceId: ctx.id, briefId }, readController.signal)));
        if (store.replicaAnalysis && store.replicaAnalysis.briefId !== briefId)
          throw new Error("复刻分析与当前创作条件不匹配");
        if (store.brief?.sourceSnapshotId) {
          store.sourceSnapshot = await ctx.wait(
            getCreativeSourceSnapshot(
              { workspaceId: ctx.id, snapshotId: store.brief.sourceSnapshotId },
              readController.signal
            )
          );
        }
      }
      if (locator("inputVersionId")) {
        const version = await ctx.wait(
          getCreativeBriefVersion({ workspaceId: ctx.id, versionId: locator("inputVersionId") }, readController.signal)
        );
        if (version.preparation.briefId !== store.brief?.briefId) throw new Error("输入版本与条件不匹配");
        if (
          JSON.stringify(version.preparation.input) === JSON.stringify(store.brief.preview.input) &&
          JSON.stringify(version.preparation.accountProfile) === JSON.stringify(store.brief.preview.accountProfile) &&
          (version.preparation.source?.snapshotId ?? null) === store.brief.sourceSnapshotId
        )
          store.inputVersion = version;
      }
      if (store.sourceJob) {
        if (store.sourceJob.briefId !== store.brief?.briefId || store.sourceJob.jobId !== locator("sourceJobId"))
          throw new Error("来源任务与条件不匹配");
        await readSources(ctx, store.sourceJob);
      }
      await readRevisions(ctx);
      // 从任务页只读打开这一次的候选，禁止按最新版本猜测或自动覆盖工作稿。
      const candidateBodyId = locator("candidateBodyId");
      if (candidateBodyId) {
        const original = store.generation;
        if (original?.outcome?.candidateBodyId !== candidateBodyId)
          throw new Error("候选版本与原任务不匹配");
        const candidate = await ctx.wait(getContentRevision({ workspaceId: ctx.id, contentBodyId: candidateBodyId },
          readController.signal));
        if (candidate.contentItemId !== store.head?.contentItemId || candidate.workspaceId !== ctx.id
            || candidate.contentBodyId !== candidateBodyId || candidate.bodyHash !== original.outcome.bodyHash
            || candidate.generation?.commandId !== original.commandId || candidate.generation.jobId !== original.job?.jobId)
          throw new Error("候选版本与原作品不匹配");
        store.selectedRevision = candidate;
      }
      if (locator("copiedItemId")) {
        const copied = await ctx.wait(
          getContentRevisionWorkspace(
            { workspaceId: ctx.id, contentItemId: locator("copiedItemId") },
            readController.signal
          )
        );
        copiedRoute.value = router.resolve({
          path: "/creation",
          query: {
            workspaceId: copied.workspaceId,
            briefId: copied.briefId,
            itemId: copied.contentItemId,
          },
        }).fullPath;
      }
      if (!briefId && !itemId && !locator("inputVersionId") && !locator("sourceJobId")
          && !locator("commandId") && !locator("analysisCommandId") && !locator("imageEditCommandId") && !recoveryPending.value) {
        applyCreationLaunchPreset();
      }
      store.generationIntent = !store.head || Boolean(store.generation
        && (store.generation.outcome ? generationWorkingCurrent.value : generationBaseCurrent.value)
        && (store.generation.commandStatus === CREATIVE_AWAITING_CONFIRMATION || store.generation.job));
      if (hasRunningJob.value && !recoveryPending.value) poll.resume();
      if (store.replicaAnalysis?.commandStatus === CREATIVE_AWAITING_CONFIRMATION
          && !store.replicaAnalysis.job && !recoveryPending.value) analysisOpen.value = true;
    } catch (error) {
      if (epoch === original) {
        store.reset();
        available.value = false;
        notify(error);
      }
    } finally {
      if (epoch === original) loading.value = false;
    }
  }

  async function saveConditionsCore(updateLocation = true): Promise<FlowStepResult<CreativeBriefSnapshot>> {
    if (store.input.accountId && !store.profile) {
      return { kind: "blocked", reason: "请重新选择账号并查看画像" };
    }
    if (store.brief && !store.inputDirty) return { kind: "done", value: store.brief };
    const ctx = context();
    const payload: CreativeBriefSavePayload = {
      workspaceId: ctx.id,
      input: creativeClone(store.input),
      ...(store.input.accountId
        ? {
            expectedIdentityVersion: store.profile?.identityVersion ?? null,
            expectedProfileVersion: store.profile?.profileVersion ?? null,
          }
        : {}),
      ...(store.brief
        ? { briefId: store.brief.briefId, expectedVersion: store.brief.version }
        : { creationRequestId: crypto.randomUUID() }),
    };
    // 离页守卫已有目的地，成功保存不能用 replace 启动另一条导航并取消它。
    let locateResult = updateLocation;
    conditionSaving.value = true;
    if (conditionSaveError.value && preparationError.value === conditionSaveError.value) preparationError.value = "";
    conditionSaveError.value = "";
    try {
      const value = await mutate(
        "保存条件",
        () => saveCreativeBrief(payload),
        async (value) => {
          const localInput = creativeClone(store.input);
          const localProfile = store.profile;
          const changedSinceSubmission = JSON.stringify(localInput) !== JSON.stringify(payload.input);
          store.acceptBrief(value);
          if (changedSinceSubmission) {
            store.changeInput(localInput);
            store.profile = localProfile;
          }
          store.preparation = null;
          store.inputVersion = null;
          if (locateResult) await locate({ briefId: value.briefId, inputVersionId: null, inputRequestId: null });
          if (conditionSaveError.value && preparationError.value === conditionSaveError.value) preparationError.value = "";
          conditionSaveError.value = "";
        },
        updateLocation && payload.creationRequestId ? { briefRequestId: payload.creationRequestId, briefId: null } : undefined
      );
      return { kind: "done", value };
    } catch (error) {
      if (ctx.current()) conditionSaveError.value = error instanceof Error ? error.message : "条件保存失败，请重试";
      if (!updateLocation && ctx.current() && !isDeterministicMutationError(error)) {
        // 结果不明会阻止离页，此时仍写入原请求定位；后续重试继续使用原载荷和请求键。
        locateResult = true;
        try {
          await locate(payload.creationRequestId
            ? { briefRequestId: payload.creationRequestId, briefId: null }
            : { briefId: payload.briefId! });
        } catch { /* 保留原保存错误及内存中的同请求重试。 */ }
      }
      throw error;
    } finally {
      if (ctx.current()) conditionSaving.value = false;
    }
  }
  function saveConditions() {
    if (locked.value) return;
    return performFlow("保存条件", saveConditionsCore);
  }
  const conditionSaveState = computed<"idle" | "unsaved" | "saving" | "saved" | "error">(() => {
    if (conditionSaving.value) return "saving";
    if (conditionSaveError.value) return "error";
    if (store.inputDirty) return "unsaved";
    return store.brief ? "saved" : "idle";
  });
  watch(() => JSON.stringify(store.input), () => {
    if (!available.value || loading.value || !store.inputDirty || !store.input.creationMethod || !store.input.contentType
        || store.panel !== "conditions") return;
    conditionSaveError.value = "";
    conditionAutosaveRequested.value = true;
  }, { flush: "post" });
  watch([
    conditionAutosaveRequested, conditionSaveError, () => JSON.stringify(store.input), () => store.inputDirty, locked,
    () => store.conflict, () => store.panel, hasRunningJob, generationUnresolved, analysisUnresolved,
    preparationOpen,
  ], (_, _previous, onCleanup) => {
    if (!conditionAutosaveRequested.value || conditionSaveError.value || !store.inputDirty || locked.value || store.conflict
        || hasRunningJob.value || generationUnresolved.value || analysisUnresolved.value
        || preparationOpen.value || store.panel !== "conditions"
        || !store.input.creationMethod || !store.input.contentType
        || store.input.accountId && !store.profile) return;
    const timer = window.setTimeout(async () => {
      conditionAutosaveRequested.value = false;
      conditionAutosaving.value = true;
      const ctx = context();
      const result = await performFlow("自动保存条件", saveConditionsCore);
      if (!ctx.current()) return;
      conditionAutosaving.value = false;
      if (result.kind === "blocked") conditionSaveError.value ||= result.reason;
      else if (result.kind === "done" && store.inputDirty) conditionAutosaveRequested.value = true;
    }, CONDITION_SAVE_DELAY_MS);
    onCleanup(() => window.clearTimeout(timer));
  });
  async function adoptHotspot(selection: { hotspotItemId?: string; channelItemId?: string;
    sessionId?: string; sessionKind?: "hotspot" | "subscription"; candidateId?: string; userAngle?: string }) {
    const legacyDirection = store.brief?.preview.input.sources?.some((source) =>
      source.kind === "inspiration" && Boolean(source.direction?.trim()) && !source.adoptionRequestId
        && Boolean(source.hotspotItemId || source.channelItemId)
    );
    if (locked.value || (store.head && !legacyDirection) || store.input.creationMethod !== "inspiration") return;
    if (!selection.channelItemId && !selection.hotspotItemId && !(selection.sessionId && selection.candidateId)) return;
    if (store.brief && store.inputDirty) {
      const ctx = context();
      const saved = await saveConditions();
      if (saved?.kind !== "done" || !ctx.current() || store.inputDirty) return;
    }
    if (store.input.accountId && !store.profile) {
      appMessage.warning("请重新选择账号并查看画像");
      return;
    }
    const input = creativeClone(store.input);
    const payload: CreativeInspirationAdoptPayload = {
      workspaceId: workspaceId.value,
      requestId: crypto.randomUUID(),
      creationMode: input.creationMode,
      accountId: input.accountId ?? null,
      contentType: input.contentType ?? null,
      ...(selection.userAngle?.trim() ? { userAngle: selection.userAngle.trim() } : {}),
      ...(input.accountId
        ? {
            expectedIdentityVersion: store.profile!.identityVersion,
            expectedProfileVersion: store.profile!.profileVersion,
          }
        : {}),
      ...(store.brief
        ? { briefId: store.brief.briefId, expectedVersion: store.brief.version }
        : { initialInput: input }),
      ...(selection.sessionId && selection.candidateId
        ? { sessionId: selection.sessionId, candidateId: selection.candidateId,
            ...(selection.sessionKind ? { sessionKind: selection.sessionKind } : {}) }
        : selection.channelItemId
          ? { channelItemId: selection.channelItemId }
          : selection.hotspotItemId
            ? { hotspotItemId: selection.hotspotItemId }
            : {}),
    };
    return perform("采用灵感", () =>
      mutate(
        "采用灵感",
        () => adoptCreativeInspiration(payload),
        async (value) => {
          store.acceptBrief(value);
          store.sourceJob = null;
          store.sourceSnapshot = null;
          store.preparation = null;
          store.inputVersion = null;
          await locate({
            briefId: value.briefId,
            briefRequestId: null,
            sourceJobId: null,
            sourceRequestId: null,
            inputVersionId: null,
            inputRequestId: null,
          });
          appMessage.success("灵感已采用，继续完善创作条件");
        },
        store.brief ? undefined : { briefRequestId: `inspiration-adopt:${payload.requestId}`, briefId: null }
      )
    );
  }
  async function readSourceCore(explicitReread = false): Promise<FlowStepResult<CreativeBriefSnapshot>> {
    if (!store.brief || store.inputDirty || !store.input.sources?.length)
      return { kind: "blocked", reason: "请先保存条件并选择资料" };
    if (store.sourceJob?.briefId === store.brief.briefId && store.sourceJob.briefVersion === store.brief.version) {
      if (["queued", "running"].includes(store.sourceJob.status)) return { kind: "waiting", reason: "job" };
      if (!explicitReread) {
        if (store.sourceJob.status === "completed" && store.sourceSnapshot) return { kind: "waiting", reason: "review" };
        return { kind: "blocked", reason: store.sourceJob.message || "资料读取未完成，请补充资料后重新读取" };
      }
    }
    const payload = {
      workspaceId: workspaceId.value,
      briefId: store.brief.briefId,
      briefVersion: store.brief.version,
      requestId: crypto.randomUUID(),
    };
    await mutate(
        "读取资料",
        () => resolveCreativeSources(payload),
        async (value) => {
          store.sourceJob = value;
          store.sourceSnapshot = null;
          await locate({ sourceJobId: value.jobId });
        },
        { sourceRequestId: payload.requestId, sourceJobId: null }
      );
    return { kind: "waiting", reason: "job" };
  }
  function readSourceInput() {
    if (locked.value) return;
    return performFlow("读取资料", async () => {
      const saved = await saveConditionsCore();
      if (saved.kind !== "done") return saved;
      return readSourceCore(true);
    });
  }
  async function adoptSourcesCore(): Promise<FlowStepResult<CreativeBriefSnapshot>> {
    if (!store.brief || !store.sourceSnapshot)
      return { kind: "blocked", reason: "请先读取并审阅本次资料" };
    if (store.sourceSnapshot.workspaceId !== workspaceId.value || store.sourceSnapshot.briefId !== store.brief.briefId)
      return { kind: "blocked", reason: "资料与当前创作条件不匹配" };
    if (store.inputDirty) {
      const saved = await saveConditionsCore();
      if (saved.kind !== "done") return saved;
    }
    const payload = {
      workspaceId: workspaceId.value,
      briefId: store.brief.briefId,
      expectedVersion: store.brief.version,
      snapshotId: store.sourceSnapshot.snapshotId,
      snapshotHash: store.sourceSnapshot.snapshotHash,
      factDecisions: (store.input.factDecisions ?? []).map((decision) => ({
        ...decision,
        sourceSnapshotId: store.sourceSnapshot!.snapshotId,
        sourceSnapshotHash: store.sourceSnapshot!.snapshotHash,
        briefVersion: store.brief!.version,
      })),
    };
    const value = await mutate(
        "采用资料",
        () => adoptCreativeSources(payload),
        async (value) => {
          store.acceptBrief(value);
          store.inputVersion = null;
          store.preparation = null;
          await locate({ inputVersionId: null, inputRequestId: null });
        }
      );
    return { kind: "done", value };
  }
  async function adoptSources() {
    if (locked.value) return;
    const result = await performFlow("采用资料", adoptSourcesCore);
    if (result.kind === "done" && preparingEditor.value) await prepareEditor();
    return result;
  }
  /**
   * 更新当前来源快照的一条事实冲突处理结果；只修改工作区输入，不声称事实已核实。
   */
  function setFactDecision(
    conflictKey: string,
    selectedSourceOrdinal: number | null,
    resolutionNote: string | null,
  ) {
    if (!store.sourceSnapshot || !store.brief
        || !factConflicts.value.some((item) => item.conflictKey === conflictKey)) return;
    const next: CreativeFactDecision[] = (store.input.factDecisions ?? [])
      .filter((item) => item.conflictKey !== conflictKey);
    next.push({
      conflictKey,
      selectedSourceOrdinal,
      resolutionNote: resolutionNote?.trim() || null,
      sourceSnapshotId: store.sourceSnapshot.snapshotId,
      sourceSnapshotHash: store.sourceSnapshot.snapshotHash,
      briefVersion: store.brief.version,
    });
    store.changeInput({ factDecisions: next });
  }
  async function adoptReplicaMethod(mode: "user" | "skip", method: string) {
    if (locked.value || !store.brief || store.inputDirty || !store.sourceSnapshot
        || store.brief.sourceSnapshotId !== store.sourceSnapshot.snapshotId
        || store.input.creationMethod !== "replica") return;
    const payload = {
      workspaceId: workspaceId.value,
      briefId: store.brief.briefId,
      expectedVersion: store.brief.version,
      sourceSnapshotId: store.sourceSnapshot.snapshotId,
      sourceSnapshotHash: store.sourceSnapshot.snapshotHash,
      mode,
      method: mode === "user" ? method.trim() : null,
    };
    if (mode === "user" && !payload.method) {
      appMessage.warning("请先填写自己的创作方法");
      return;
    }
    const result = await perform("确认复刻方法", () =>
      mutate("确认复刻方法", () => adoptCreativeReplicaMethod(payload), async (value) => {
        store.acceptBrief(value);
        store.inputVersion = null;
        store.preparation = null;
        await locate({ inputVersionId: null, inputRequestId: null });
      })
    );
    if (result && preparingEditor.value) await prepareEditor();
    return result;
  }
  async function prepareAnalysisCore(): Promise<FlowStepResult<CreativeBriefSnapshot>> {
    if (!store.brief || store.inputDirty || !store.sourceSnapshot
        || store.input.creationMethod !== "replica" || (!store.input.contentType || !contentWorkspaceRegistry.supports(store.input.contentType, store.input.presentationSubtype))
        || store.brief.sourceSnapshotId !== store.sourceSnapshot.snapshotId
        || analysisUnresolved.value || generationUnresolved.value)
      return { kind: "blocked", reason: "请核对已采用资料和原分析任务" };
    const payload = {
      workspaceId: workspaceId.value,
      briefId: store.brief.briefId,
      expectedVersion: store.brief.version,
      requestId: crypto.randomUUID(),
    };
    await mutate(
        "准备原文分析",
        () => prepareReplicaAnalysis(payload),
        async (value) => {
          store.replicaAnalysis = value;
          await locate({ analysisCommandId: value.commandId, analysisRequestId: null });
          analysisOpen.value = true;
        },
        { analysisRequestId: payload.requestId, analysisCommandId: null }
      );
    return { kind: "waiting", reason: "confirmation" };
  }
  function prepareAnalysis() {
    if (locked.value) return;
    return performFlow("准备原文分析", prepareAnalysisCore);
  }
  function startAnalysis() {
    const original = store.replicaAnalysis;
    if (locked.value || !original || !analysisCurrent.value || store.inputDirty
        || original.job || original.commandStatus !== CREATIVE_AWAITING_CONFIRMATION) return;
    const ctx = context();
    const payload = { workspaceId: ctx.id, commandId: original.commandId, expectedScopeHash: original.scopeHash };
    return perform("确认原文分析费用", async () => {
      await ctx.wait(locate({ analysisCommandId: original.commandId, analysisRequestId: null }));
      await mutate("确认原文分析费用", () => startReplicaAnalysis(payload), (value) => {
        store.replicaAnalysis = value;
        analysisOpen.value = false;
        if (value.job?.status === "queued" || value.job?.status === "running") poll.resume();
      });
    });
  }
  function rejectAnalysis() {
    const original = store.replicaAnalysis;
    if (locked.value || !original || original.job || original.commandStatus !== CREATIVE_AWAITING_CONFIRMATION) return;
    const ctx = context();
    return perform("放弃原文分析", () =>
      mutate(
        "放弃原文分析",
        () => confirmCommand({ workspaceId: ctx.id, commandId: original.commandId, decision: "rejected" }),
        async () => {
          await readReplicaAnalysis(ctx);
          analysisOpen.value = false;
        }
      )
    );
  }
  async function cancelAnalysis() {
    const original = store.replicaAnalysis;
    if (locked.value || !original?.job || !["queued", "running"].includes(original.job.status)) return;
    const ctx = context();
    if (!(await confirm("取消原文分析？", "已发出的模型调用可能产生费用；取消不表示退还全部额度。", "取消分析"))) return;
    if (!ctx.current()) return;
    return perform("取消原文分析", () =>
      mutate("取消原文分析", () => cancelTask(original.job!.jobId), () => readReplicaAnalysis(ctx))
    );
  }
  async function prepareEdit(selection: ContentEditSelection, instruction: string, expectedBase: string,
    operation: "replace" | "insertAfter" = "replace") {
    const head = store.head;
    if (editAvailable.value !== true || locked.value || editUnresolved.value || store.documentDirty || store.conflict
        || !head?.working || head.contentType !== "article"
        || ![2, 3].includes(head.working.document.schemaVersion)
        || `${head.version}:${head.working.bodyVersion}:${head.working.bodyHash}` !== expectedBase
        || !instruction.trim() || instruction.length > 1000) return;
    const ctx = context();
    const payload = {
      workspaceId: ctx.id,
      contentItemId: head.contentItemId,
      contentBodyId: head.working.contentBodyId,
      expectedItemVersion: head.version,
      expectedBodyVersion: head.working.bodyVersion,
      expectedBodyHash: head.working.bodyHash,
      ...selection,
      operation,
      instruction: instruction.trim(),
      requestId: crypto.randomUUID(),
    };
    const prepared = await perform("准备选区修改", () =>
      mutate(
        "准备选区修改",
        () => prepareContentEdit(payload),
        async (value) => {
          store.edit = value;
          await locate({ editCommandId: value.commandId, editRequestId: null });
          editOpen.value = value.modelSource !== "workspace";
        },
        { editRequestId: payload.requestId, editCommandId: null }
      )
    );
    if (prepared?.modelSource === "workspace" && ctx.current()) await startEdit();
    return prepared;
  }
  function startEdit() {
    const original = store.edit;
    if (editAvailable.value !== true || locked.value || !original || !editCurrent.value || store.documentDirty
        || original.job || original.commandStatus !== CREATIVE_AWAITING_CONFIRMATION) return;
    const ctx = context();
    return perform("确认选区编辑费用", async () => {
      await ctx.wait(locate({ editCommandId: original.commandId, editRequestId: null }));
      await mutate("确认选区编辑费用", () => startContentEdit({
        workspaceId: ctx.id, commandId: original.commandId, expectedScopeHash: original.scopeHash,
      }), (value) => {
        store.edit = value;
        editOpen.value = false;
        if (value.job?.status === "queued" || value.job?.status === "running") poll.resume();
      });
    });
  }
  function rejectEdit() {
    const original = store.edit;
    if (locked.value || !original || original.job || original.commandStatus !== CREATIVE_AWAITING_CONFIRMATION) return;
    const ctx = context();
    return perform("放弃选区编辑", () =>
      mutate("放弃选区编辑",
        () => confirmCommand({ workspaceId: ctx.id, commandId: original.commandId, decision: "rejected" }),
        async () => {
          await readEdit(ctx);
          editOpen.value = false;
        }
      )
    );
  }
  async function cancelEdit() {
    const original = store.edit;
    if (locked.value || !original?.job || !["queued", "running"].includes(original.job.status)) return;
    const ctx = context();
    if (!(await confirm("取消选区编辑？", "已发出的模型调用可能产生费用；取消不会修改当前工作稿。", "取消编辑"))) return;
    if (!ctx.current()) return;
    return perform("取消选区编辑", () =>
      mutate("取消选区编辑", () => cancelTask(original.job!.jobId), () => readEdit(ctx))
    );
  }
  async function adoptEdit() {
    const original = store.edit;
    if (locked.value || !original?.candidate || original.candidate.adoptedBodyId
        || !editCurrent.value || store.documentDirty || store.conflict) return;
    const ctx = context();
    const payload = {
      workspaceId: ctx.id,
      candidateId: original.candidate.candidateId,
      expectedDocumentHash: original.candidate.documentHash,
      expectedItemVersion: original.baseItemVersion,
    };
    if (!(await confirm("采用选区修改？", "原工作稿保留为历史，新候选成为工作稿；不会发送平台。", "采用修改"))) return;
    if (!ctx.current()) return;
    return perform("采用选区修改", () =>
      mutate("采用选区修改", () => adoptContentEdit(payload), async (value) => {
        store.acceptHead(value);
        await readEdit(ctx);
        await readRevisions(ctx);
      })
    );
  }
  async function prepareImageEdit(target: ImageEditTarget, prompt: string, widthPx: number, heightPx: number,
    useSourceAsReference: boolean, expectedDocumentKey: string) {
    if (locked.value || editUnresolved.value || imageEditUnresolved.value || generationUnresolved.value
      || analysisUnresolved.value || store.conflict || !store.head?.working || !store.workspaceSupported
      || store.document.schemaVersion === 1 || !prompt.trim() || !Number.isInteger(widthPx)
      || !Number.isInteger(heightPx) || widthPx <= 0 || heightPx <= 0 || widthPx * heightPx > 16_000_000)
      return;
    const actionContext = context();
    const result = await performFlow("准备图片创作", async () => {
      const original = store.head!;
      const saved = await saveWorkForFlow(original);
      if (saved.kind !== "done") return saved;
      const head = saved.value;
      if (!head.working || creativeDocumentKey(head.working.document) !== expectedDocumentKey
        || store.documentDirty || store.conflict || store.head?.contentItemId !== head.contentItemId)
        return { kind: "blocked", reason: "原图片位置或工作稿已变化，请重新选择" };
      const ctx = context();
      const payload = {
        workspaceId: ctx.id, contentItemId: head.contentItemId, contentBodyId: head.working.contentBodyId,
        expectedItemVersion: head.version, expectedBodyVersion: head.working.bodyVersion,
        expectedBodyHash: head.working.bodyHash, target, prompt: prompt.trim(), widthPx, heightPx,
        useSourceAsReference, requestId: crypto.randomUUID(),
      };
      const value = await mutate("准备图片创作", () => prepareContentImageEdit(payload), async (prepared) => {
        store.imageEdit = prepared;
        await locate({ imageEditCommandId: prepared.commandId, imageEditRequestId: null });
        imageEditOpen.value = prepared.modelSource !== "workspace";
      }, { imageEditRequestId: payload.requestId, imageEditCommandId: null }, "readOnly");
      return { kind: "waiting", reason: value.commandStatus === CREATIVE_AWAITING_CONFIRMATION ? "confirmation" : "recovery" };
    });
    if (result?.kind === "waiting" && result.reason === "confirmation"
      && store.imageEdit?.modelSource === "workspace" && actionContext.current()) await startImageEdit();
    return result;
  }
  function cropImage(target: ImageEditTarget, x: number, y: number, width: number, height: number,
    expectedDocumentKey: string) {
    if (locked.value || imageEditUnresolved.value || editUnresolved.value || generationUnresolved.value
      || store.conflict || !store.head?.working || !store.workspaceSupported
      || target.operation !== "crop" || !Number.isInteger(x) || !Number.isInteger(y)
      || !Number.isInteger(width) || !Number.isInteger(height) || x < 0 || y < 0 || width <= 0 || height <= 0
      || width * height > 16_000_000 || creativeDocumentKey(store.document) !== expectedDocumentKey) return;
    const ctx = context();
    return perform("裁切图片", async () => {
      const original = store.head!;
      const saved = await saveWorkForFlow(original);
      if (saved.kind !== "done") return saved;
      const head = saved.value;
      if (!head.working || creativeDocumentKey(head.working.document) !== expectedDocumentKey
        || store.documentDirty || store.conflict) return { kind: "blocked", reason: "工作稿已变化，请重新选择图片" };
      const value = await mutate("裁切图片", () => cropContentImage({
        workspaceId: ctx.id, contentItemId: head.contentItemId, contentBodyId: head.working!.contentBodyId,
        expectedItemVersion: head.version, expectedBodyVersion: head.working!.bodyVersion,
        expectedBodyHash: head.working!.bodyHash, target, x, y, width, height, requestId: crypto.randomUUID(),
      }), async (next) => {
        store.acceptHead(next);
        await readRevisions(ctx);
      }, undefined, "readOnly");
      return { kind: "done", value };
    });
  }
  function startImageEdit() {
    const original = store.imageEdit;
    if (locked.value || !original || !imageEditCurrent.value || store.documentDirty || store.conflict
      || original.job || original.commandStatus !== CREATIVE_AWAITING_CONFIRMATION) return;
    const ctx = context();
    return perform("确认单图费用", async () => {
      await ctx.wait(locate({ imageEditCommandId: original.commandId, imageEditRequestId: null }));
      await mutate("确认单图费用", () => startContentImageEdit({
        workspaceId: ctx.id, commandId: original.commandId, expectedScopeHash: original.scopeHash,
      }), (value) => {
        store.imageEdit = value;
        imageEditOpen.value = false;
        if (value.job && ["queued", "running"].includes(value.job.status)) poll.resume();
      }, undefined, "readOnly");
    });
  }
  function rejectImageEdit() {
    const original = store.imageEdit;
    if (locked.value || !original || original.job || original.commandStatus !== CREATIVE_AWAITING_CONFIRMATION) return;
    const ctx = context();
    return perform("放弃单图报价", () => mutate("放弃单图报价",
      () => confirmCommand({ workspaceId: ctx.id, commandId: original.commandId, decision: "rejected" }),
      async () => { await readImageEdit(ctx); imageEditOpen.value = false; }));
  }
  async function cancelImageEdit() {
    const original = store.imageEdit;
    if (locked.value || !original?.job || !["queued", "running"].includes(original.job.status)) return;
    const ctx = context();
    if (!(await confirm("取消图片创作？", "已发出的模型调用可能产生费用；原工作稿不会改变。", "取消任务"))) return;
    if (!ctx.current()) return;
    return perform("取消单图任务", () => mutate("取消单图任务",
      () => cancelTask(original.job!.jobId), () => readImageEdit(ctx)));
  }
  async function adoptImageEdit() {
    const original = store.imageEdit;
    if (locked.value || !original?.candidate || original.candidate.adoptedBodyId || !imageEditCurrent.value
      || store.documentDirty || store.conflict) return;
    const ctx = context();
    const payload = { workspaceId: ctx.id, candidateId: original.candidate.candidateId,
      expectedDocumentHash: original.candidate.documentHash, expectedItemVersion: original.baseItemVersion };
    if (!(await confirm("采用图片修改？", "原工作稿保留为历史，本次只修改选定位置，不会发送平台。", "采用图片"))) return;
    if (!ctx.current()) return;
    return perform("采用图片", () => mutate("采用图片", () => adoptContentImageEdit(payload), async (value) => {
      store.acceptHead(value);
      await readImageEdit(ctx);
      await readRevisions(ctx);
    }, undefined, "readOnly"));
  }
  function downloadImageEditAsset() {
    const assetId = store.imageEdit?.candidate?.generatedAssetId ?? store.imageEdit?.generatedAssetId;
    if (!assetId || locked.value || !store.imageEdit || store.imageEdit.workspaceId !== workspaceId.value) return;
    const ctx = context();
    return perform("下载生成图片", async () => {
      const image = await ctx.wait(getImmutableImage({ workspaceId: ctx.id, assetId }, readController.signal));
      if (image.assetId !== assetId || image.workspaceId !== ctx.id) throw new Error("图片与当前空间不匹配");
      const blob = await ctx.wait(readImmutableImage(image, readController.signal));
      const url = URL.createObjectURL(blob);
      try {
        ctx.check();
        const link = document.createElement("a");
        link.href = url;
        link.download = image.fileName || `图片-${assetId}.png`;
        link.click();
      } finally { window.setTimeout(() => URL.revokeObjectURL(url), 0); }
    });
  }
  async function adoptAnalyzedMethod(method: string) {
    const original = store.replicaAnalysis;
    if (locked.value || !analysisCurrent.value || !store.brief || !original?.candidateId || !original.candidate
        || original.job?.status !== "completed" || original.commandStatus !== "succeeded" || store.inputDirty) return;
    const trimmed = method.trim();
    if (!trimmed) {
      appMessage.warning("请先确认自己的原创方法");
      return;
    }
    const ctx = context();
    const payload = {
      workspaceId: ctx.id,
      briefId: original.briefId,
      expectedVersion: original.briefVersion,
      commandId: original.commandId,
      candidateId: original.candidateId,
      sourceSnapshotId: original.sourceSnapshotId,
      sourceSnapshotHash: original.sourceSnapshotHash,
      method: trimmed,
    };
    const result = await perform("采用分析方法", () =>
      mutate("采用分析方法", () => adoptReplicaAnalysis(payload), async (value) => {
        store.acceptBrief(value);
        store.inputVersion = null;
        store.preparation = null;
        await locate({ inputVersionId: null, inputRequestId: null });
        appMessage.success("方法已采用，可以继续创作");
      })
    );
    if (result && preparingEditor.value) await prepareEditor();
    return result;
  }
  async function createWorkCore(): Promise<FlowStepResult<ContentRevisionWorkspace>> {
    if (!store.brief || store.inputDirty ||
        !store.input.contentType || !contentWorkspaceRegistry.supports(store.input.contentType, store.input.presentationSubtype))
      return { kind: "blocked", reason: "请先核对本次内容形式和已保存条件" };
    if (store.head) {
      if (store.head.workspaceId !== workspaceId.value || store.head.briefId !== store.brief.briefId
          || store.head.contentType !== store.input.contentType)
        return { kind: "blocked", reason: "已有作品与本次条件不匹配，请另建创作" };
      if (!store.head.working) return { kind: "blocked", reason: "请先选择继续编辑原定稿" };
      return { kind: "done", value: store.head };
    }
    const payload = {
      workspaceId: workspaceId.value,
      briefId: store.brief.briefId,
      expectedBriefVersion: store.brief.version,
      requestId: crypto.randomUUID(),
      document: contentWorkspaceRegistry.createDocument(store.input.contentType, store.input.presentationSubtype),
    };
    const value = await mutate(
        "建立工作稿",
        () => createContentRevision(payload),
        async (value) => {
          store.acceptHead(value);
          store.panel = "document";
          await locate({ itemId: value.contentItemId });
        },
        { itemRequestId: payload.requestId, itemId: null }
      );
    return { kind: "done", value };
  }
  function createWork() {
    if (locked.value) return;
    return performFlow("建立工作稿", createWorkCore);
  }
  function saveDocument() {
    if (!canSaveDocument.value) return;
    return documentPersistence.save();
  }
  async function readComparison(ctx = context(readController.signal)) {
    if (!store.head) return;
    const head = await ctx.wait(
      getContentRevisionWorkspace(
        {
          workspaceId: ctx.id,
          contentItemId: store.head.contentItemId,
        },
        readController.signal
      )
    );
    documentPersistence.observe(head);
    const revision =
      head.working ??
      (head.frozenBodyId
        ? await ctx.wait(
            getContentRevision(
              {
                workspaceId: ctx.id,
                contentBodyId: head.frozenBodyId,
              },
              readController.signal
            )
          )
        : null);
    if (
      revision &&
      (revision.contentItemId !== head.contentItemId ||
        revision.workspaceId !== head.workspaceId ||
        (!head.working && revision.status !== "frozen"))
    )
      throw new Error("服务器正文与作品不匹配");
    comparison.value = { head: creativeClone(head), revision: creativeClone(revision) };
  }
  function compareDocuments() {
    if (operationLocked.value || documentPersistence.busy.value || !store.head || documentInteracting.value) return;
    comparisonOpen.value = true;
    comparison.value = null;
    return perform("读取服务器版本", () => readComparison());
  }
  async function useServerDocument() {
    if (!canUseServerDocument.value || !comparison.value) return;
    const ctx = context();
    const displayed = comparison.value;
    if (
      !(await confirm(
        "使用服务器稿？",
        "当前本地正文将被替换，尚未保存的正文修改将丢失。创作条件保持不变。",
        "使用服务器稿"
      ))
    )
      return;
    if (!ctx.current() || comparison.value !== displayed || !comparisonOpen.value) return;
    return perform("核对服务器版本", async () => {
      const latest = await ctx.wait(
        getContentRevisionWorkspace(
          {
            workspaceId: ctx.id,
            contentItemId: displayed.head.contentItemId,
          },
          readController.signal
        )
      );
      if (!sameCreativeHead(displayed.head, latest)) {
        comparison.value = null;
        await readComparison(ctx);
        appMessage.info("服务器稿再次变化，请重新查看后选择。");
        return;
      }
      if (!documentPersistence.canUseRemote(latest)) {
        appMessage.info("原保存仍未确认，请先核对或重试原保存。");
        return;
      }
      documentPersistence.reset();
      store.acceptHead(latest);
      store.selectedRevision = latest.working ? null : displayed.revision;
      comparisonOpen.value = false;
      comparison.value = null;
    });
  }
  async function copyLocalDocument() {
    if (operationLocked.value || documentPersistence.busy.value || !store.head?.working || documentInteracting.value)
      return;
    const ctx = context();
    const payload = {
      workspaceId: ctx.id,
      sourceContentItemId: store.head.contentItemId,
      requestId: crypto.randomUUID(),
      document: creativeClone(store.document),
    };
    if (
      !(await confirm(
        "另存本地稿？",
        "把当前本地正文保存为新作品，不覆盖原作品；未保存的创作条件不会复制。",
        "另存本地稿"
      ))
    )
      return;
    if (!ctx.current()) return;
    return perform("另存本地稿", () =>
      mutate(
        "另存本地稿",
        () => copyContentDraft(payload),
        async (value) => {
          copiedRoute.value = router.resolve({
            path: "/creation",
            query: { workspaceId: value.workspaceId, briefId: value.briefId, itemId: value.contentItemId },
          }).fullPath;
          await locate({ copiedItemId: value.contentItemId });
          comparisonOpen.value = false;
          appMessage.success("副本已保存，原作品和当前输入保持不变");
        },
        { copyRequestId: payload.requestId, copiedItemId: null }
      )
    );
  }
  function convertDocument(document: Extract<ContentDocument, { schemaVersion: 2 | 3 }>) {
    if (
      locked.value ||
      !store.head?.working ||
      store.documentDirty ||
      store.conflict ||
      store.head.working.document.schemaVersion === 3
    )
      return;
    const payload = {
      workspaceId: workspaceId.value,
      contentItemId: store.head.contentItemId,
      expectedVersion: store.head.version,
      contentBodyId: store.head.working.contentBodyId,
      expectedBodyVersion: store.head.working.bodyVersion,
      expectedBodyHash: store.head.working.bodyHash,
      document: creativeClone(document),
    };
    return perform("转换正文", () =>
      mutate(
        "转换正文",
        () => convertContentRevision(payload),
        async (value) => {
          store.acceptHead(value);
          appMessage.success("已转换，原稿保留在历史版本中");
          await readRevisions();
        }
      )
    );
  }
  async function prepareInputCore(): Promise<FlowStepResult<CreativeBriefVersion>> {
    if (!store.brief || store.inputDirty || generationUnresolved.value ||
        (!store.input.contentType || !contentWorkspaceRegistry.supports(store.input.contentType, store.input.presentationSubtype)))
      return { kind: "blocked", reason: "请核对创作条件和原生成任务" };
    // 已执行过的文章输入包含当时的模型配置。重新创作时需要按当前配置重新检查并冻结。
    const usedArticleInput = store.input.contentType === "article" && store.generation?.job
      && store.generation.request.briefVersionId === store.inputVersion?.versionId;
    if (store.inputVersion && !usedArticleInput) return { kind: "done", value: store.inputVersion };
    const ctx = context();
    const model = await ctx.wait(getDefaultCreationModel({ workspaceId: ctx.id,
      role: store.input.contentType === "image" ? "image" : "executor" }, readController.signal));
    if (model.reason === "endpointUnavailable")
      return { kind: "blocked", reason: "模型服务地址无效，请检查模型设置。" };
    if (!model.configurationReady || !model.configurationId)
      return { kind: "blocked", reason: "请先到设置中配置本次创作需要的模型。" };
    if (!model.generationReady)
      return { kind: "blocked", reason: "当前模型配置不支持这次创作，请到设置中检查模型类型与配置。" };
    if (store.input.contentType === "article" && model.source === "workspace") {
      const planner = await ctx.wait(getDefaultCreationModel({ workspaceId: ctx.id, role: "strategy" }, readController.signal));
      if (planner.reason === "endpointUnavailable")
        return { kind: "blocked", reason: "策略模型服务地址无效，请检查模型设置。" };
      if (planner.source !== "workspace" || !planner.configurationReady || !planner.configurationId || !planner.generationReady)
        return { kind: "blocked", reason: "请先到设置中配置本次文章规划需要的策略模型。" };
    }
    const payload = { workspaceId: ctx.id, briefId: store.brief.briefId, expectedVersion: store.brief.version,
      modelSource: model.source, ...(model.source === "workspace" ? { workspaceProfileId: model.configurationId } : {}) };
    store.preparation = await ctx.wait(prepareCreativeBrief(payload, readController.signal));
    return freezeInputCore();
  }
  function prepareInput() {
    if (locked.value) return;
    return performFlow("检查创作条件", prepareInputCore);
  }
  async function freezeInputCore(): Promise<FlowStepResult<CreativeBriefVersion>> {
    if (!store.preparation || store.inputDirty || !store.brief
        || store.preparation.briefId !== store.brief.briefId
        || store.preparation.briefHeadVersion !== store.brief.version)
      return { kind: "blocked", reason: "创作条件已经变化，请重新检查" };
    const ctx = context();
    const preparation = store.preparation;
    const executionModel = preparation.textSteps.find((step) => step.model.role === "executor")?.model
      ?? preparation.textSteps[0]?.model;
    const payload = {
      preparation: {
        workspaceId: ctx.id, briefId: preparation.briefId, expectedVersion: preparation.briefHeadVersion,
        ...(executionModel?.source === "workspace" ? {
          modelSource: "workspace" as const,
          workspaceProfileId: executionModel.configurationId,
        } : {}),
      },
      expectedInputHash: preparation.inputHash,
      requestId: crypto.randomUUID(),
    };
    const value = await mutate(
        "确认创作条件",
        () => freezeCreativeBrief(payload),
        async (value) => {
          store.inputVersion = value;
          preparationOpen.value = false;
          await locate({ inputVersionId: value.versionId });
          store.acceptBrief(
            await ctx.wait(
              getCreativeBrief({ workspaceId: ctx.id, briefId: preparation.briefId }, readController.signal)
            )
          );
        },
        { inputRequestId: payload.requestId, inputVersionId: null }
      );
    return { kind: "done", value };
  }
  function freezeInput() {
    if (locked.value) return;
    return performFlow<ContentRevisionWorkspace | CreativeGeneration>("确认创作条件", async () => {
      preparationOpen.value = false;
      const input = await freezeInputCore();
      if (input.kind !== "done") return input;
      const work = await createWorkCore();
      if (work.kind !== "done") return work;
      const saved = await saveWorkForFlow(work.value);
      if (saved.kind !== "done") return saved;
      return prepareGenerationCore(saved.value, input.value);
    });
  }
  async function prepareGenerationCore(
    head: ContentRevisionWorkspace, input: CreativeBriefVersion, direct = false
  ): Promise<FlowStepResult<CreativeGeneration>> {
    if (
      !store.head || !sameCreativeHead(store.head, head) || !contentWorkspaceRegistry.resolve(store.document) ||
      store.inputVersion?.versionId !== input.versionId ||
      !head.working ||
      store.dirty ||
      store.conflict ||
      generationUnresolved.value
    )
      return { kind: "blocked", reason: "工作稿或输入已经变化，请核对原生成条件" };
    const payload = {
      workspaceId: workspaceId.value,
      briefVersionId: input.versionId,
      expectedInputHash: input.preparation.inputHash,
      contentItemId: head.contentItemId,
      expectedVersion: head.version,
      contentBodyId: head.working.contentBodyId,
      expectedBodyVersion: head.working.bodyVersion,
      expectedBodyHash: head.working.bodyHash,
      requestId: crypto.randomUUID(),
    };
    const value = await mutate(
        "准备生成费用",
        async () => {
          try {
            return await prepareCreativeGeneration(payload);
          } catch (error) {
            if (error instanceof Error && "code" in error && Number(error.code) === 22002) {
              throw Object.assign(new Error("AI 创作未能启动，工作稿已保留，请重试。"), { code: error.code });
            }
            throw error;
          }
        },
        async (value) => {
          store.generation = value;
          await locate({ commandId: value.commandId });
          // 本次点击可直接启动时，整个请求期间都不挂载确认弹窗。
          generationOpen.value = !(direct && value.modelSource === "workspace" && currentQuote.value);
        },
        { generationRequestId: payload.requestId, commandId: null }
      );
    return { kind: "done", value };
  }
  function prepareGeneration() {
    return flowActions.beginGeneration();
  }
  /** 仅终态且连续已结算前缀之后的未发送图片允许用户提出新意图，服务端再核对完整父链。 */
  function retryableImageStep() {
    const generation = store.generation;
    if (!generation?.job || !["completed", "failed", "canceled"].includes(generation.job.status) ||
        store.head?.contentType !== "image" || store.head.contentItemId !== generation.request.contentItemId) return null;
    const steps = generation.inputVersion.preparation.imageSteps;
    if (!steps.length || !generation.imageSteps?.length) return null;
    if (!generation.request.retryOfCommandId) {
      const index = generation.imageSteps.findIndex((step) => step.status !== "settled");
      if (index < 0 || generation.imageSteps.slice(0, index).some((step) => step.status !== "settled") ||
          generation.imageSteps.slice(index + 1).some((step) => !["pending", "released"].includes(step.status)))
        return null;
      const next = generation.imageSteps[index];
      return next && ["pending", "released"].includes(next.status) ? next.stepKey : null;
    }
    const index = steps.findIndex((step) => step.stepKey === generation.request.retryStepKey);
    if (index < 0 || generation.imageSteps.length !== 1) return null;
    const last = generation.imageSteps[0];
    if (last?.status === "settled") return steps[index + 1]?.stepKey ?? null;
    return last && ["pending", "released"].includes(last.status) ? steps[index]?.stepKey ?? null : null;
  }
  function prepareImageRetry() {
    const original = store.generation;
    const stepKey = retryableImageStep();
    if (locked.value || !original || !stepKey || !store.head?.working || store.dirty || store.conflict ||
        generationUnresolved.value) return;
    const payload = {
      workspaceId: workspaceId.value,
      parentCommandId: original.commandId,
      expectedParentScopeHash: original.scopeHash,
      stepKey,
      expectedVersion: store.head.version,
      contentBodyId: store.head.working.contentBodyId,
      expectedBodyVersion: store.head.working.bodyVersion,
      expectedBodyHash: store.head.working.bodyHash,
      requestId: crypto.randomUUID(),
    };
    return perform("准备单图生成费用", () =>
      mutate(
        "准备单图生成费用",
        () => prepareCreativeImageRetry(payload),
        async (value) => {
          store.generation = value;
          await locate({ commandId: value.commandId });
          generationOpen.value = true;
        },
        { generationRequestId: payload.requestId, commandId: null }
      )
    );
  }
  function returnToRetryParent() {
    const parentCommandId = store.generation?.request.retryOfCommandId;
    if (locked.value || !parentCommandId || store.generation?.job || store.generation?.commandStatus !== "canceled")
      return;
    const ctx = context();
    return perform("返回上次图片任务", async () => {
      const parent = await ctx.wait(getCreativeGeneration({ workspaceId: ctx.id, commandId: parentCommandId }, readController.signal));
      if (parent.request.contentItemId !== store.head?.contentItemId) throw new Error("原任务与当前作品不匹配。");
      await ctx.wait(locate({ commandId: parentCommandId }));
      store.generation = parent;
    });
  }
  async function startGenerationCore(): Promise<FlowStepResult<CreativeGeneration>> {
    if (!currentQuote.value || !store.generation || store.dirty || store.conflict)
      return { kind: "blocked", reason: "当前报价已经失效，请核对工作稿和创作条件" };
    const value = store.generation;
    const ctx = context();
    const payload = { workspaceId: workspaceId.value, commandId: value.commandId, expectedScopeHash: value.scopeHash };
    // 即使上次路由写入失败，也必须先保存原 Command 定位才允许产生费用。
    await ctx.wait(locate({ commandId: value.commandId }));
    const result = await mutate(
        "确认并生成",
        () => startCreativeGeneration(payload),
        (result) => {
          store.generation = result;
          generationOpen.value = false;
          if (result.job && ["queued", "running"].includes(result.job.status)) {
            poll.resume();
            appMessage.success("已开始生成，可在「任务」中查看进度");
          }
        }
      );
    return { kind: "done", value: result };
  }
  function startGeneration() {
    return flowActions.confirmGeneration();
  }
  function rejectGeneration() {
    if (locked.value || !store.generation || store.generation.job) return;
    const ctx = context();
    const id = store.generation.commandId;
    return perform("放弃本次生成", () =>
      mutate(
        "放弃本次生成",
        () => confirmCommand({ workspaceId: ctx.id, commandId: id, decision: "rejected" }),
        async () => {
          store.generation = await ctx.wait(
            getCreativeGeneration({ workspaceId: ctx.id, commandId: id }, readController.signal)
          );
          generationOpen.value = false;
        }
      )
    );
  }
  async function cancelGeneration() {
    if (locked.value || !store.generation?.job) return;
    const ctx = context();
    const id = store.generation.job.jobId;
    if (!(await confirm("取消生成？", "已开始的模型调用可能产生费用。取消不代表退还全部额度。", "取消生成"))) return;
    if (!ctx.current()) return;
    return perform("取消生成", () =>
      mutate(
        "取消生成",
        () => cancelTask(id),
        async () => {
          await readGeneration(ctx);
        }
      )
    );
  }
  async function recoverGeneratedImages() {
    const original = store.generation;
    const head = store.head;
    const job = original?.job;
    const initial = context();
    if (
      locked.value || store.documentDirty || store.conflict || documentPersistence.pending.value ||
      !original || !job || !["failed", "canceled"].includes(job.status) || original.outcome ||
      !original.imageSteps?.some((step) => step.status === "settled" && step.assetId) ||
      !head?.working || head.contentType !== "image" || store.document.schemaVersion !== 4
    )
      return;
    if (!(await confirm("恢复已生成图片？", "只读取本次已结算的原图，加入当前工作稿。不重新调用模型或扣费；未完成图片仍需单独处理。", "恢复图片")))
      return;
    if (!initial.current() || locked.value || store.documentDirty || store.conflict ||
        !store.head || !sameCreativeHead(head, store.head) || store.generation?.commandId !== original.commandId)
      return;
    return perform("恢复已生成图片", async () => {
      const ctx = context();
      const signal = readController.signal;
      const latest = await ctx.wait(getCreativeGeneration({ workspaceId: ctx.id, commandId: original.commandId }, signal));
      if (!latest.job || latest.job.jobId !== job.jobId ||
          !["failed", "canceled"].includes(latest.job.status) || latest.outcome)
        throw new Error("生成记录已变化，请刷新后再处理。");
      const current = await ctx.wait(getContentRevisionWorkspace({
        workspaceId: ctx.id, contentItemId: head.contentItemId,
      }, signal));
      if (!sameCreativeHead(head, current) || !sameCreativeHead(head, store.head!) ||
          store.documentDirty || store.conflict || store.document.schemaVersion !== 4)
        throw new Error("工作稿已变化，请先检查当前内容。");
      const existing = new Set(store.document.media.map((item) => item.assetId));
      const recovered: ContentMediaRef[] = [];
      for (const step of latest.imageSteps ?? []) {
        if (step.status !== "settled" || !step.assetId || existing.has(step.assetId)) continue;
        const image = await ctx.wait(getImmutableImage({ workspaceId: ctx.id, assetId: step.assetId }, signal));
        if (image.workspaceId !== ctx.id || image.assetId !== step.assetId)
          throw new Error("图片归属已变化，请重新读取。");
        const { schemaVersion, contentType, sizeBytes, width, height, checksum } = image;
        recovered.push({ role: "gallery", assetId: image.assetId,
          image: { schemaVersion, contentType, sizeBytes, width, height, checksum } });
        existing.add(step.assetId);
      }
      if (!recovered.length) throw new Error("已生成图片均在当前工作稿中。");
      if (store.document.media.length + recovered.length > 20 ||
          !sameCreativeHead(head, store.head!) || store.documentDirty || store.conflict ||
          store.document.schemaVersion !== 4 || store.generation?.commandId !== original.commandId)
        throw new Error("工作稿已变化或图片数量超限，请检查后重试。");
      store.document = { ...store.document, media: [...store.document.media, ...recovered] };
      store.generation = latest;
      appMessage.success(`已将 ${recovered.length} 张原图加入工作稿，请检查并保存。`);
    });
  }
  function viewRevision(contentBodyId: string) {
    if (busy.value || !available.value) return;
    const ctx = context();
    return perform("读取版本", async () => {
      const value = await ctx.wait(getContentRevision({ workspaceId: ctx.id, contentBodyId }, readController.signal));
      if (value.contentItemId !== store.head?.contentItemId) throw new Error("版本与作品不匹配");
      store.selectedRevision = value;
      await readCurrent(ctx);
    });
  }
  async function adoptCandidate() {
    if (
      locked.value ||
      store.documentDirty ||
      store.conflict ||
      store.selectedRevision?.status !== "candidate" ||
      !store.head
    )
      return;
    if (!selectedCandidateCurrent.value) {
      appMessage.warning("原工作稿已变化，请对比候选或复制为新作品，不会覆盖当前稿");
      return;
    }
    const ctx = context();
    const value = store.selectedRevision;
    const payload = {
      workspaceId: ctx.id,
      contentItemId: store.head.contentItemId,
      expectedVersion: store.head.version,
      candidateBodyId: value.contentBodyId,
      expectedBodyHash: value.bodyHash,
    };
    if (!(await confirm("采用这份候选稿？", "当前已保存工作稿将保留为历史，候选稿将成为新的工作稿。", "采用"))) return;
    if (!ctx.current()) return;
    return perform("采用候选稿", () =>
      mutate(
        "采用候选稿",
        () => adoptContentRevision(payload),
        async (result) => {
          store.acceptHead(result);
          store.selectedRevision = null;
          retainOriginalWork();
          await readRevisions(ctx);
        }
      )
    );
  }
  function copyRevision() {
    if (locked.value || !store.selectedRevision || !["candidate", "frozen"].includes(store.selectedRevision.status))
      return;
    const payload = {
      workspaceId: workspaceId.value,
      sourceBodyId: store.selectedRevision.contentBodyId,
      requestId: crypto.randomUUID(),
    };
    return perform("复制为新作品", () =>
      mutate(
        "复制为新作品",
        () => copyContentRevision(payload),
        async (value) => {
          copiedRoute.value = router.resolve({
            path: "/creation",
            query: {
              workspaceId: value.workspaceId,
              briefId: value.briefId,
              itemId: value.contentItemId,
            },
          }).fullPath;
          await locate({ copiedItemId: value.contentItemId });
          appMessage.success("副本已保存，当前输入保持不变");
        },
        { copyRequestId: payload.requestId, copiedItemId: null }
      )
    );
  }
  /** 只冻结已核对的精确保存头；原按钮和Flow共用，不取最新头替代本次保存凭证。 */
  async function freezeSavedDocument(head: ContentRevisionWorkspace): Promise<FlowStepResult<ContentRevision>> {
    if (!documentFlowScope?.current() || !store.head || !sameCreativeHead(store.head, head)
      || !head.working || store.documentDirty || store.conflict)
      return { kind: "blocked", reason: "保存基线已变化，请重新核对工作稿" };
    const ctx = context();
    const payload = {
      workspaceId: ctx.id,
      contentItemId: head.contentItemId,
      expectedVersion: head.version,
      contentBodyId: head.working.contentBodyId,
      expectedBodyVersion: head.working.bodyVersion,
      expectedBodyHash: head.working.bodyHash,
    };
    const value = await mutate("保存定稿", () => freezeContentRevision(payload), async (result) => {
      store.selectedRevision = result;
      await readCurrent(ctx);
      retainOriginalWork();
    });
    return { kind: "done", value };
  }

  /** 单层UI锁内保存再冻结；保存未知、冲突或迟到响应不会继续冻结。 */
  async function freezeDocument() {
    if (locked.value || imageEditUnresolved.value || !store.head?.working || store.conflict) return;
    const ctx = context();
    if (!(await confirm("保存定稿版本？", "正文将成为只读版本。平台准备和发送仍需单独完成。", "保存定稿"))) return;
    if (!ctx.current()) return;
    return flowActions.saveFrozenWork();
  }
  function downloadFrozenWork() {
    if (!available.value || navigationBusy.value || !store.head?.frozenBodyId) return;
    const ctx = context();
    const { contentItemId, frozenBodyId } = store.head;
    return perform("导出定稿", async () => {
      const revision = await ctx.wait(
        getContentRevision({ workspaceId: ctx.id, contentBodyId: frozenBodyId }, readController.signal)
      );
      if (revision.contentItemId !== contentItemId || revision.contentBodyId !== frozenBodyId)
        throw new Error("定稿与当前作品不匹配。");
      const { blob, fileName } = await exportFrozenWork(ctx.id, revision, readController.signal, ctx.check);
      ctx.check();
      const url = URL.createObjectURL(blob);
      try {
        const link = document.createElement("a");
        link.href = url;
        link.download = fileName;
        document.body.appendChild(link);
        link.click();
        link.remove();
      } finally {
        window.setTimeout(() => URL.revokeObjectURL(url), 250);
      }
      appMessage.success("定稿已导出到本地");
    });
  }
  function reopenDocument() {
    if (locked.value || !store.head || store.head.working || !store.head.frozenBodyId) return;
    const payload = {
      workspaceId: workspaceId.value,
      contentItemId: store.head.contentItemId,
      expectedVersion: store.head.version,
      sourceBodyId: store.head.frozenBodyId,
    };
    return perform("继续编辑", () =>
      mutate(
        "继续编辑",
        () => reopenContentRevision(payload),
        (value) => {
          store.acceptHead(value);
        }
      )
    );
  }
  async function discardLocal() {
    if (navigationBusy.value || !available.value) return;
    const ctx = context();
    if (
      !(await confirm(
        "重新读取已保存内容？",
        "本地未保存输入将被替换。此操作不会撤销已经成功的服务器操作。",
        "重新读取"
      ))
    )
      return;
    if (!ctx.current()) return;
    // 已确认过费用的 Command 仍在路由中，恢复只能查询它，不会重新生成。
    await restore();
  }
  function refresh() {
    if (recoveryPending.value) return recheckRecovery();
    return perform("刷新状态", () => readCurrent());
  }
  function checkSavedQuality() {
    if (locked.value || store.documentDirty || store.conflict || !store.head?.working
        || store.head.contentType !== "article") return;
    const ctx = context();
    const head = store.head;
    const body = head.working;
    if (!body) return;
    qualityReport.value = null;
    return perform("检查文字", async () => {
      const report = await ctx.wait(getContentQualityReport({
        workspaceId: ctx.id,
        contentItemId: head.contentItemId,
        contentBodyId: body.contentBodyId,
        itemVersion: head.version,
        bodyVersion: body.bodyVersion,
        bodyHash: body.bodyHash,
      }, readController.signal));
      qualityReport.value = report;
    });
  }
  function runWorkbenchReview(operation: "quality" | "humanize",
    settings: { aiTasteMode: "fast" | "deep"; reduceAiTier?: "light" | "standard" | "deep" }) {
    if (locked.value || workbenchReviewRunning.value || store.documentDirty || store.conflict || !store.head?.working
      || store.head.contentType !== "article") return;
    const head = store.head;
    const body = head.working!;
    const payload: WorkbenchReviewRequest = { workspaceId: workspaceId.value, contentItemId: head.contentItemId,
      contentBodyId: body.contentBodyId, expectedItemVersion: head.version, expectedBodyVersion: body.bodyVersion,
      expectedBodyHash: body.bodyHash, requestId: crypto.randomUUID(), operation, ...settings };
    const label = operation === "quality" ? "AIGC 检测" : "调整全文表达";
    return perform(label, async () => {
      const ctx = context();
      if (operation === "humanize") {
        const quote = await ctx.wait(quoteWorkbenchReview(payload, readController.signal));
        if (quote.hash) {
          if (!(await ctx.wait(confirm("使用平台文本模型降 AI？",
            `将使用 ${quote.model} 分析和修改全文，最多调用 ${quote.maximumCalls} 次，预占上限 ${quote.maximumUnits} 额度。完成后按实际调用结算。`,
            "确认并开始")))) return;
          payload.confirmedQuote = quote.hash;
        }
      }
      return mutate(label,
      () => startWorkbenchReview(payload), async (result) => {
        await acceptWorkbenchReview(result);
        await locate({ reviewCommandId: result.commandId, reviewRequestId: null });
      }, { reviewCommandId: null, reviewRequestId: payload.requestId }, "readOnly");
    });
  }
  function cancelWorkbenchReview() {
    const review = workbenchReview.value;
    if (locked.value || !review?.jobId || !workbenchReviewRunning.value) return;
    return perform("停止检测或调整", () => mutate("停止检测或调整",
      () => cancelTask(review.jobId), () => readWorkbenchReview()));
  }
  function adoptWorkbenchReview() {
    const review = workbenchReview.value;
    if (locked.value || !workbenchReviewCurrent.value || !review?.candidateBodyId || !review.candidateBodyHash || !store.head) return;
    const ctx = context();
    return perform("采用全文修改稿", async () => {
      // 写入候选会推进作品头；仍按原工作行三项基线校验，并采用此刻读取的头 CAS。
      const head = await ctx.wait(getContentRevisionWorkspace({ workspaceId: ctx.id, contentItemId: review.contentItemId }, readController.signal));
      if (!workbenchReviewCurrent.value || head.working?.contentBodyId !== review.contentBodyId
        || head.working.bodyVersion !== review.bodyVersion || head.working.bodyHash !== review.bodyHash)
        throw new Error("工作稿已变化，修改稿保留供查看，不能覆盖当前正文。");
      documentPersistence.observe(head);
      const payload = { workspaceId: ctx.id, contentItemId: head.contentItemId, expectedVersion: head.version,
        candidateBodyId: review.candidateBodyId!, expectedBodyHash: review.candidateBodyHash! };
      return mutate("采用全文修改稿", () => adoptContentRevision(payload), async (result) => {
        store.acceptHead(result);
        reviewCandidateOpen.value = false;
        await readRevisions();
        appMessage.success("已采用修改稿，原稿保留在历史版本中");
      });
    });
  }
  async function recheckRecovery() {
    if (navigationBusy.value) return;
    if (store.dirty || pendingLabel.value || documentPersistence.pending.value) return discardLocal();
    await restore();
  }
  function retryPending() {
    const retry = pendingRetry;
    if (!retry || busy.value || loading.value || inputBusy.value) return;
    if (pendingReadOnly.value) return retry();
    /*
     * pendingLabel 是当前未知请求的恢复锁。重试必须先释放这一层锁，
     * 否则 retry 内部再次进入 perform() 时会被 navigationBusy 自己拦截；
     * 原请求闭包仍然保留，mutate() 会在重试失败时重新建立恢复锁。
     */
    pendingRetry = null;
    pendingLabel.value = "";
    pendingReadOnly.value = false;
    recoveryPending.value = false;
    return retry();
  }
  function changePage(page: number) {
    if (navigationBusy.value || page < 1) return;
    store.page = page;
    return perform("读取版本目录", () => readRevisions());
  }
  async function openNew() {
    if (navigationBusy.value) return;
    const target = { path: "/creation", query: { workspaceId: workspaceId.value } };
    if (router.resolve(target).fullPath === route.fullPath) {
      const original = epoch;
      if ((await allowLeave()) && epoch === original) await restore();
      return;
    }
    await router.push(target);
  }

  const inputIssue = computed(() => creativeInputStepIssue(store.input, 0)
    || creativeInputStepIssue(store.input, 1)
    || creativeInputStepIssue(store.input, 2)
    || creativeInputStepIssue(store.input, 3, effectiveContentDefaults(store.profile).image?.imageCount ?? 1));
  const generationBelongsHere = computed(() => {
    const value = store.generation;
    return Boolean(value && store.brief && store.head
      && value.workspaceId === workspaceId.value && value.commandId === locator("commandId")
      && value.inputVersion.preparation.briefId === store.brief.briefId
      && value.request.contentItemId === store.head.contentItemId);
  });
  // 保存候选会推进作品版本，恢复候选只比较原工作稿。启动生成仍须核对作品版本。
  const generationWorkingCurrent = computed(() => {
    const request = store.generation?.request;
    const head = store.head;
    return Boolean(generationBelongsHere.value && request && head?.working
      && request.baseBodyId === head.working.contentBodyId
      && request.baseBodyVersion === head.working.bodyVersion && request.baseBodyHash === head.working.bodyHash);
  });
  const generationBaseCurrent = computed(() => generationWorkingCurrent.value
    && store.generation?.request.baseItemVersion === store.head?.version);
  const selectedCandidateCurrent = computed(() => {
    const selected = store.selectedRevision;
    const head = store.head;
    if (!selected || selected.status !== "candidate" || !head?.working
        || selected.workspaceId !== workspaceId.value || selected.contentItemId !== head.contentItemId) return false;
    const request = selected.generation?.request;
    // 生成候选本身会在 content Owner 中推进作品头版本；这里要比较的是
    // 候选生成时的工作稿基线，而不是要求作品头版本仍停留在生成开始前。
    // 后端 adopt 会用当前头版本做 CAS，并再次校验这三个工作稿基线字段。
    return !request || request.contentItemId === head.contentItemId
      && request.baseBodyId === head.working.contentBodyId
      && request.baseBodyVersion === head.working.bodyVersion
      && request.baseBodyHash === head.working.bodyHash;
  });
  const currentQuote = computed(() => Boolean(generationBaseCurrent.value && store.generation
    && !store.generation.job && store.generation.commandStatus === CREATIVE_AWAITING_CONFIRMATION
    && !store.dirty && !store.conflict && store.inputVersion
    && store.generation.request.briefVersionId === store.inputVersion.versionId
    && store.generation.request.inputHash === store.inputVersion.preparation.inputHash
    && JSON.stringify(store.inputVersion.preparation.input) === JSON.stringify(store.brief?.preview.input)
    && JSON.stringify(store.inputVersion.preparation.accountProfile) === JSON.stringify(store.brief?.preview.accountProfile)
    && (store.inputVersion.preparation.source?.snapshotId ?? null) === store.brief?.sourceSnapshotId));
  const currentCandidate = computed(() => Boolean(generationBelongsHere.value && store.generation?.outcome
    && store.generationIntent && store.retainedGenerationCommand !== store.generation.commandId));
  const sourceAdopted = computed(() => Boolean(!store.inputDirty && store.brief?.sourceSnapshotId
    && store.sourceSnapshot?.snapshotId === store.brief.sourceSnapshotId
    && store.sourceSnapshot.workspaceId === workspaceId.value
    && store.sourceSnapshot.briefId === store.brief.briefId));
  const methodReady = computed(() => store.input.creationMethod !== "replica" || Boolean(sourceAdopted.value
    && store.brief?.preview.input.replicaMethod?.sourceSnapshotId === store.sourceSnapshot?.snapshotId
    && store.brief?.preview.input.replicaMethod?.sourceSnapshotHash === store.sourceSnapshot?.snapshotHash));
  const preparationNotice = computed(() => {
    if (!preparingEditor.value) return "";
    if (store.sourceJob && ["queued", "running"].includes(store.sourceJob.status)) return "正在准备创作资料…";
    if (store.input.sources?.length && !sourceAdopted.value) return "正在准备创作资料；如有缺失或冲突，会在这里提示。";
    if (!methodReady.value) return "请确认复刻方法：可以审阅 AI 分析、自行填写，或明确跳过。确认后会继续核对。";
    return "准备尚未完成，当前输入已保留，可继续核对创作条件。";
  });
  const flowContext = computed<FlowContext>(() => ({
    blockedReason: !available.value ? "当前创作不可读取" : !canWrite.value ? "当前空间没有创作权限"
      : !store.workspaceSupported ? "当前文档尚无可用工作区"
      : store.generationIntent && store.generation?.commandStatus === CREATIVE_AWAITING_CONFIRMATION
        && !store.generation.job && !currentQuote.value ? "原生成报价已失效，请放弃原报价后重新准备" : null,
    recoveryPending: Boolean(recoveryPending.value || pendingLabel.value || documentPersistence.pending.value),
    recoveryStage: documentPersistence.pending.value || locator("editCommandId") || locator("imageEditCommandId") ? "work" : "input",
    runningStage: store.sourceJob && ["queued", "running"].includes(store.sourceJob.status)
      || store.replicaAnalysis?.job && ["queued", "running"].includes(store.replicaAnalysis.job.status) ? "input"
      : store.generation?.job && generationBelongsHere.value && ["queued", "running"].includes(store.generation.job.status)
        || store.edit?.job && ["queued", "running"].includes(store.edit.job.status)
        || store.imageEdit?.job && ["queued", "running"].includes(store.imageEdit.job.status) ? "work" : null,
    conflict: store.conflict,
    // 平台准备/Plan事实属于publish；此页只交接精确定稿，不持有第二份Plan。
    deliveryEntered: false, currentPlan: false,
    currentCandidate: currentCandidate.value,
    generationIntent: store.generationIntent,
    inputComplete: !inputIssue.value,
    sourceRequired: Boolean(store.input.sources?.length),
    sourceResolved: sourceAdopted.value || Boolean(store.sourceSnapshot && store.sourceJob?.status === "completed"
      && store.sourceSnapshot.briefId === store.brief?.briefId && store.sourceJob.briefVersion === store.brief?.version),
    sourceAdopted: sourceAdopted.value,
    replicaMethodReady: methodReady.value,
    currentQuote: currentQuote.value,
    working: Boolean(store.head?.working), frozen: Boolean(store.head?.frozenBodyId),
    actionLocked: navigationBusy.value || !canWrite.value || documentInteracting.value,
  }));
  const flow = computed(() => deriveCreativeFlow(flowContext.value));

  /** 一个外层锁拥有整个编排；内部步骤不再调用公开按钮或临时清空busy。 */
  async function performFlow<T>(label: string, action: () => Promise<FlowStepResult<T>>): Promise<FlowStepResult<T>> {
    if (locked.value || documentInteracting.value || !canWrite.value)
      return { kind: "blocked", reason: "当前操作尚不可执行，请核对权限和工作稿" };
    const ctx = context();
    const ticket = { current: ctx.current };
    let failure = "";
    const result = await perform(label, async () => {
      activeFlow = ticket;
      try {
        const value = await action();
        ctx.check();
        if (value.kind === "blocked" && !value.notified) {
          appMessage.warning(value.reason);
          return { ...value, notified: true };
        }
        return value;
      } finally {
        if (activeFlow === ticket) {
          activeFlow = null;
          documentFlowScope = null;
        }
      }
    }, (error) => { failure = notify(error); });
    if (result) return result;
    if (pendingLabel.value || documentPersistence.pending.value) return { kind: "waiting", reason: "recovery" };
    if (failure) return { kind: "blocked", reason: failure, notified: true };
    return { kind: "blocked", reason: ctx.current() ? "正在处理当前操作" : "创作上下文已变化" };
  }
  async function saveWorkForFlow(head: ContentRevisionWorkspace): Promise<FlowStepResult<ContentRevisionWorkspace>> {
    const ticket = activeFlow;
    if (!ticket?.current() || !store.head || !sameCreativeHead(store.head, head))
      return { kind: "blocked", reason: "工作稿基线已变化" };
    const scope: CreativeDocumentFlowScope = {
      workspaceId: workspaceId.value, contentItemId: head.contentItemId,
      current: () => activeFlow === ticket && ticket.current() && documentFlowScope === scope
        && store.head?.contentItemId === head.contentItemId,
    };
    documentFlowScope = scope;
    return documentPersistence.ensureSavedForFlow(scope);
  }
  async function ensureSourcesReviewed(brief: CreativeBriefSnapshot): Promise<FlowStepResult<CreativeBriefSnapshot>> {
    if (!store.input.sources?.length || sourceAdopted.value) return { kind: "done", value: brief };
    const snapshot = store.sourceSnapshot;
    if (snapshot?.workspaceId === workspaceId.value && snapshot.briefId === brief.briefId
        && JSON.stringify(snapshot.sources.map((source) => source.input)) === JSON.stringify(store.input.sources)) {
      const unresolved = snapshot.conflicts.some((conflict) => !(store.input.factDecisions ?? []).some((decision) =>
        decision.conflictKey === conflict.conflictKey && decision.sourceSnapshotId === snapshot.snapshotId
        && decision.sourceSnapshotHash === snapshot.snapshotHash
        && (decision.selectedSourceOrdinal !== null || Boolean(decision.resolutionNote?.trim()))));
      if (unresolved) {
        store.panel = "conditions";
        return { kind: "blocked", reason: "资料存在事实冲突，请选择采用的版本或填写处理说明。" };
      }
      return adoptSourcesCore();
    }
    return readSourceCore(store.sourceJob?.status === "failed");
  }
  async function ensureMethodReviewed(brief: CreativeBriefSnapshot): Promise<FlowStepResult<CreativeBriefSnapshot>> {
    if (methodReady.value) return { kind: "done", value: brief };
    store.panel = "conditions";
    if (preparingEditor.value) return { kind: "waiting", reason: "review" };
    if (analysisCurrent.value) {
      if (store.replicaAnalysis?.job && ["queued", "running"].includes(store.replicaAnalysis.job.status))
        return { kind: "waiting", reason: "job" };
      if (store.replicaAnalysis?.candidate) return { kind: "waiting", reason: "review" };
      if (!store.replicaAnalysis?.job && store.replicaAnalysis?.commandStatus === CREATIVE_AWAITING_CONFIRMATION) {
        analysisOpen.value = true;
        return { kind: "waiting", reason: "confirmation" };
      }
      return { kind: "blocked", reason: "原分析未产出方法，请选择重新分析、填写方法或明确跳过" };
    }
    return prepareAnalysisCore();
  }
  const flowActions = useCreativeFlowActions({
    context: () => flowContext.value,
    perform: performFlow,
    ensureConditionsSaved: async () => inputIssue.value
      ? { kind: "blocked", reason: inputIssue.value } : saveConditionsCore(),
    ensureSourcesReviewed,
    ensureMethodReviewed,
    enterPreparedWork,
    ensureSavedForFlow: saveWorkForFlow,
    ensureFrozenInput: () => prepareInputCore(),
    prepareGeneration: prepareGenerationCore,
    startGeneration: startGenerationCore,
    currentWork: () => store.head,
    freezeWork: freezeSavedDocument,
  });
  async function prepareEditor() {
    if (locked.value) return;
    preparationError.value = "";
    preparingEditor.value = true;
    store.panel = "conditions";
    const result = await flowActions.prepareEditor();
    if (result.kind === "blocked" && !result.notified) preparationError.value ||= result.reason;
    return result;
  }
  async function enterPreparedWork(reviewed: CreativeBriefSnapshot): Promise<FlowStepResult<ContentRevisionWorkspace>> {
    if (store.inputDirty || !store.brief || reviewed.workspaceId !== workspaceId.value
        || reviewed.briefId !== store.brief.briefId || reviewed.version !== store.brief.version)
      return { kind: "blocked", reason: "创作条件已经变化，请保存后重试" };
  let result: FlowStepResult<ContentRevisionWorkspace>;
  const head = store.head;
  if (head) {
    const ctx = context();
    if (head.workspaceId !== ctx.id || head.briefId !== reviewed.briefId
        || head.contentType !== reviewed.preview.input.contentType
        || head.presentationSubtype !== reviewed.preview.input.presentationSubtype)
      return { kind: "blocked", reason: "已有作品与本次条件不匹配，请另建创作" };
    const frozen = store.selectedRevision?.contentBodyId === head.frozenBodyId ? store.selectedRevision : null;
    const revision = head.working ?? frozen ?? (head.frozenBodyId
      ? await ctx.wait(getContentRevision({ workspaceId: ctx.id, contentBodyId: head.frozenBodyId }, readController.signal))
      : null);
    if (!revision || !store.head || !sameCreativeHead(store.head, head)
        || revision.workspaceId !== ctx.id || revision.contentItemId !== head.contentItemId
        || revision.creationAccountId !== (reviewed.preview.input.accountId ?? null)
        || !head.working && (revision.status !== "frozen" || revision.contentBodyId !== head.frozenBodyId))
      return { kind: "blocked", reason: "已有作品与本次账号或版本不匹配，请重新核对" };
    result = { kind: "done", value: head };
  } else result = await createWorkCore();
  if (result.kind === "done") {
    store.panel = "document";
    preparingEditor.value = false;
  }
  return result;
  }
  function retainOriginalWork() {
    store.generationIntent = false;
    store.retainedGenerationCommand = store.generation?.commandId ?? "";
  }
  function generateAnotherVersion() {
    if (locked.value || generationUnresolved.value || analysisUnresolved.value || editUnresolved.value || imageEditUnresolved.value) return;
    store.generationIntent = true;
    store.retainedGenerationCommand = store.generation?.commandId ?? "";
    store.panel = "conditions";
  }
  async function enterDelivery() {
    if (locked.value || !store.head?.frozenBodyId || store.head.working || store.documentDirty || store.conflict) return;
    const ctx = context();
    const head = store.head;
    const bodyId = head.frozenBodyId;
    if (!bodyId) return;
    const loaded = await perform("读取定稿", async () => {
      const frozen = await ctx.wait(getContentRevision({ workspaceId: ctx.id, contentBodyId: bodyId }, readController.signal));
      if (frozen.status !== "frozen" || !store.head || !sameCreativeHead(head, store.head)
          || frozen.contentItemId !== head.contentItemId || frozen.workspaceId !== ctx.id)
        throw new Error("定稿与当前作品不匹配");
      return frozen;
    });
    if (!loaded || !ctx.current()) return;
    retainOriginalWork();
    publishEntry.begin(loaded);
    try {
      const failure = await router.push({ path: "/publish/plan", query: { workspaceId: ctx.id, bodyId: loaded.contentBodyId } });
      if (failure || router.currentRoute.value.path !== "/publish/plan") publishEntry.take();
    } catch (reason) {
      publishEntry.take();
      throw reason;
    }
  }
  async function executeMainAction() {
    if (flow.value.disabledReason && flow.value.mainAction !== "repair") return;
    const action = flow.value.mainAction;
    switch (action) {
      case "repair":
        store.panel = "conditions";
        if (store.generation?.commandStatus === CREATIVE_AWAITING_CONFIRMATION && !store.generation.job)
          generationOpen.value = true;
        return;
      case "recover": return documentPersistence.pending.value ? documentPersistence.inspect() : recheckRecovery();
      case "observe": return refresh();
      case "compare": return compareDocuments();
      case "reviewDelivery": return enterDelivery();
      case "adoptCandidate":
        if (!store.generation?.outcome) return;
        if (store.selectedRevision?.contentBodyId !== store.generation.outcome.candidateBodyId)
          return viewRevision(store.generation.outcome.candidateBodyId);
        return adoptCandidate();
      case "nextInput":
        store.panel = "conditions";
        if (inputIssue.value) { appMessage.info(inputIssue.value); return; }
        return flowActions.beginGeneration();
      case "readSources": return readSourceInput();
      case "adoptSources": {
        const ctx = context();
        const snapshot = store.sourceSnapshot;
        const originalVersion = store.brief?.version;
        store.panel = "conditions";
        if (await confirm("使用已查看的资料？", "仅采用实际读取的范围，缺失内容不会被当成全文。", "采用资料"))
          if (ctx.current() && snapshot?.snapshotId === store.sourceSnapshot?.snapshotId
              && snapshot?.snapshotHash === store.sourceSnapshot?.snapshotHash && originalVersion === store.brief?.version)
            return adoptSources();
        return;
      }
      case "reviewMethod":
        return performFlow("分析创作思路", async () => {
          const saved = await saveConditionsCore();
          if (saved.kind !== "done") return saved;
          return ensureMethodReviewed(saved.value);
        });
      case "prepareGeneration": return flowActions.beginGeneration();
      case "startGeneration": generationOpen.value = true; return;
      case "freezeWork": return freezeDocument();
      case "enterDelivery": return enterDelivery();
      default: {
        const unreachable: never = action;
        throw new Error(`不支持的创作动作：${unreachable}`);
      }
    }
  }

  watch(identity, () => {
    qualityReport.value = null;
    void restore();
  }, { immediate: true, flush: "sync" });
  watch(
    routeIdentity,
    () => {
      if (!isInternalNavigation(route.fullPath)) void restore();
    },
    { flush: "sync" }
  );
  onBeforeUnmount(() => {
    epoch++;
    if (ownsRuntime()) runtimeOwners.delete(store);
    documentPersistence.reset();
    poll.pause();
    readController.abort();
    answerConfirmation(false);
    pendingRetry = null;
    store.reset();
  });
  return {
    store,
    flow,
    flowActions,
    pollPaused,
    resumeProgress,
    prepareEditor,
    conditionSaveState,
    conditionSaveError,
    returnToPreparation,
    leavePreparation,
    preparationError,
    preparationNotice,
    creationModels,
    modelLoading,
    modelError,
    refreshModels: () => { modelRefresh.value++; },
    currentQuote,
    currentCandidate,
    generationBaseCurrent,
    selectedCandidateCurrent,
    executeMainAction,
    generateAnotherVersion,
    retainOriginalWork,
    enterDelivery,
    workspaceId,
    identity,
    busy,
    inputBusy,
    loading,
    available,
    canWrite,
    locked,
    inputLocked,
    operationLocked,
    navigationBusy,
    documentReadOnly,
    documentInteracting,
    documentPersistence,
    canSaveDocument,
    comparisonOpen,
    comparison,
    canUseServerDocument,
    pendingLabel,
    pendingReadOnly,
    recoveryPending,
    preparationOpen,
    generationOpen,
    analysisOpen,
    editOpen,
    imageEditOpen,
    editAvailable,
    qualityReport,
    qualityCurrent,
    workbenchReview,
    workbenchReviewCurrent,
    workbenchReviewRunning,
    workbenchQuality,
    reviewCandidateOpen,
    runWorkbenchReview,
    cancelWorkbenchReview,
    adoptWorkbenchReview,
    confirmation,
    copiedRoute,
    inspirationReturn,
    generationUnresolved,
    analysisCurrent,
    analysisUnresolved,
    editUnresolved,
    editCurrent,
    imageEditUnresolved,
    imageEditCurrent,
    answerConfirmation,
    saveConditions,
    adoptHotspot,
    readSourceInput,
    adoptSources,
    factConflicts,
    factDecisions,
    unresolvedFactConflicts,
    setFactDecision,
    adoptReplicaMethod,
    prepareAnalysis,
    startAnalysis,
    rejectAnalysis,
    cancelAnalysis,
    prepareEdit,
    startEdit,
    rejectEdit,
    cancelEdit,
    adoptEdit,
    prepareImageEdit,
    cropImage,
    startImageEdit,
    rejectImageEdit,
    cancelImageEdit,
    adoptImageEdit,
    downloadImageEditAsset,
    adoptAnalyzedMethod,
    createWork,
    saveDocument,
    compareDocuments,
    useServerDocument,
    copyLocalDocument,
    convertDocument,
    prepareInput,
    freezeInput,
    prepareGeneration,
    prepareImageRetry,
    retryableImageStep,
    returnToRetryParent,
    startGeneration,
    rejectGeneration,
    cancelGeneration,
    recoverGeneratedImages,
    viewRevision,
    adoptCandidate,
    copyRevision,
    freezeDocument,
    downloadFrozenWork,
    reopenDocument,
    discardLocal,
    refresh,
    checkSavedQuality,
    recheckRecovery,
    retryPending,
    changePage,
    openNew,
    recordsOpen,
    recordsLoading,
    recordsError,
    recordsKind,
    records,
    readRecords,
    openRecords,
    openRecord,
    restore,
  };
}
