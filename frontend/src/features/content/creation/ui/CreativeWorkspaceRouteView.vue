<script setup lang="ts">
import { TaskReferenceLink, useTaskFeedStore } from "@/features/execution/task";
import { useRoute } from "vue-router";
import { useAssistantStore } from "@/features/agent/assistant/model";
import { computed, inject, nextTick, ref, watch } from "vue";
import { appMessage } from "@/shared/lib/notification";
import type { CreativeArticleWorkbenchActions } from "../model/creative-article-workbench";
import {
  FileText,
  Images,
  RefreshCw,
  Save,
  Sparkles,
  Copy,
  Check,
  ChevronLeft,
  ChevronRight,
  History,
  Download,
} from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppModal, AppTextarea, AppInputNumber, AppSelect, AppDrawer } from "@/shared/ui";
import type { CreativeInputPanelNavigation } from "../model/creative-input-steps";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { creativeDocumentKey } from "../lib/creative-document";
import { useCreativeWorkspaceRuntime } from "../model/useCreativeWorkspaceRuntime";
import {
  CREATIVE_AWAITING_CONFIRMATION,
  CREATIVE_JOB_LABELS,
  CREATIVE_PAGE_SIZE,
} from "../model/creative-workspace.store";
import CreativeInputPanel from "./CreativeInputPanel.vue";
import CreativeDocumentWorkspace from "./CreativeDocumentWorkspace.vue";
import CreativeInputSummary from "./CreativeInputSummary.vue";
import CreativeDocumentComparison from "./CreativeDocumentComparison.vue";
import ArticleRevisionCheck from "./ArticleRevisionCheck.vue";

const documentWorkspace = ref<InstanceType<typeof CreativeDocumentWorkspace> | null>(null);
const runtime = useCreativeWorkspaceRuntime({ flushDocument: flushEditor });
const {
  store,
  flow,
  currentQuote,
  selectedCandidateCurrent,
  workspaceId,
  identity,
  busy,
  inputBusy,
  loading,
  available,
  locked,
  inputLocked,
  pendingLabel,
  pendingReadOnly,
  recoveryPending,
  pollPaused,
  conditionSaveState,
  conditionSaveError,
  preparationError,
  preparationNotice,
  creationModels,
  modelLoading,
  modelError,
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
  confirmation,
  copiedRoute,
  generationUnresolved,
  analysisCurrent,
  analysisUnresolved,
  editUnresolved,
  editCurrent,
  imageEditCurrent,
  imageEditUnresolved,
  operationLocked,
  navigationBusy,
  documentReadOnly,
  documentInteracting,
  documentPersistence,
  canSaveDocument,
  comparisonOpen,
  comparison,
  canUseServerDocument,
  recordsOpen,
  recordsLoading,
  recordsError,
  recordsKind,
  records,
  factConflicts,
  unresolvedFactConflicts,
} = runtime;
const { error: documentSaveError, pending: documentSavePending } = documentPersistence;
async function flushEditor() {
  if (documentWorkspace.value?.flush() === false) return false;
  await nextTick();
  return true;
}
async function returnFromWorkspace() {
  if (!(await flushEditor())) return;
  if (store.head && store.panel === "document") runtime.returnToPreparation();
  else if (store.input.creationMode === "social" && store.panel === "conditions")
    inputPanel.value?.openAccountPicker();
  else await runtime.leavePreparation();
}
const manualCreation = computed(() => store.input.creationMethod === "independent");
const writerActions: CreativeArticleWorkbenchActions = {
  save: async () => {
    await runtime.saveDocument();
    return !store.documentDirty && !store.conflict && !documentSavePending.value && !documentSaveError.value;
  },
  generate: async () => {
    if (manualCreation.value) return;
    store.generationIntent = true;
    if (store.input.creationMode === "social") await enterEditor();
    else await runtime.prepareGeneration();
  },
  cancelGeneration: () => runtime.cancelGeneration(),
  back: returnFromWorkspace,
  publish: async () => {
    await runtime.freezeDocument();
    if (!store.head?.working && store.head?.frozenBodyId) await runtime.enterDelivery();
  },
  checkQuality: (options) => runtime.runWorkbenchReview("quality", options),
  humanize: (options) => runtime.runWorkbenchReview("humanize", options),
  cancelReview: () => runtime.cancelWorkbenchReview(),
  handoffSelection,
  editSelection: async (selection, instruction, operation) => {
    await runtime.prepareEdit(selection, instruction, currentEditBase.value, operation);
  },
  editImage: async (target, prompt) => {
    await runtime.prepareImageEdit(target, prompt, 1024, 1024, false, creativeDocumentKey(store.document));
  },
};
const toolsOpen = ref(false);
const taskFeed = useTaskFeedStore();
const taskRoute = useRoute();
const candidateSection = ref<HTMLElement>();
watch(candidateSection, (element) => {
  if (element && taskRoute.query["candidateBodyId"] === store.selectedRevision?.contentBodyId)
    element.scrollIntoView({ block: "start" });
}, { flush: "post" });
const historyOpen = ref(false);
const articleWorkbench = computed(() => store.panel === "document" && store.head?.contentType === "article" && Boolean(store.head.working));
const assistant = useAssistantStore();
const openAssistant = inject("openAssistant", () => {});
const applyingAssistant = ref(false);
const controlsLocked = computed(() => locked.value || inputBusy.value || applyingAssistant.value);
watch(() => [store.head?.contentItemId, assistant.workspaceId, workspaceId.value] as const,
  ([item, space, current], _previous, cleanup) => {
    if (!item || !space || current !== space) return;
    cleanup(assistant.connectEditor({
      contentItemId: item,
      ready: (id, hash) => store.head?.working?.contentBodyId === id && store.head.working.bodyHash === hash
        && !controlsLocked.value && !documentInteracting.value && !documentReadOnly.value
        && documentWorkspace.value?.flush() !== false && !store.documentDirty && !store.conflict && !documentSavePending.value,
      apply: (head) => { store.acceptHead(head); void runtime.refresh(); },
      lock: (value) => { applyingAssistant.value = value; },
    }));
  }, { immediate: true });
const mainActionDisabled = computed(() => navigationBusy.value || inputBusy.value || documentInteracting.value
  || Boolean(flow.value.disabledReason && flow.value.mainAction !== "repair"));
const mainActionIcon = computed(() => ({
  repair: RefreshCw, recover: RefreshCw, observe: History, compare: Copy, reviewDelivery: Check,
  adoptCandidate: Check, nextInput: ChevronRight, readSources: FileText, adoptSources: Check,
  reviewMethod: Sparkles, prepareGeneration: Sparkles, startGeneration: Sparkles,
  freezeWork: Save, enterDelivery: Check,
})[flow.value.mainAction]);
const inputPanel = ref<CreativeInputPanelNavigation | null>(null);
const accountName = ref("");
const platformKey = ref("");
const mainActionLabel = computed(() => {
  if (!store.head) return store.input.creationMode === "social" && !manualCreation.value ? "AI创作" : "进入编辑器";
  if (flow.value.mainAction === "adoptCandidate"
      && store.selectedRevision?.contentBodyId !== store.generation?.outcome?.candidateBodyId) return "查看候选稿";
  return articleWorkbench.value && flow.value.mainAction === "freezeWork" ? "下一步" : flow.value.label;
});
async function handleMainAction() {
  if (mainActionDisabled.value) return;
  if (!(await flushEditor())) return;
  const action = flow.value.mainAction;
  if (articleWorkbench.value && action === "freezeWork") {
    await documentWorkspace.value?.openDelivery();
    return;
  }
  if (articleWorkbench.value && action === "observe") {
    toolsOpen.value = true;
    return;
  }
  if (!store.head) {
    await enterEditor();
    return;
  }
  if (action === "repair" || action === "readSources" || action === "adoptSources"
      || action === "reviewMethod") {
    store.panel = "conditions";
    const targetStep = action === "repair"
      ? undefined
      : action === "readSources" || action === "adoptSources" || action === "reviewMethod"
        ? store.input.creationMode === "social" ? 1 : 2
        : 1;
    inputPanel.value?.revealInputStep(targetStep);
  }
  await runtime.executeMainAction();
}
async function openHistory() {
  if (!(await flushEditor())) return;
  if (store.documentDirty && !(await writerActions.save())) return;
  historyOpen.value = true;
  await runtime.changePage(1);
}
async function restoreRevision() {
  if (!(await flushEditor())) return;
  if (store.documentDirty && !(await writerActions.save())) return;
  const revision = store.selectedRevision;
  if (!revision || revision.contentItemId !== store.head?.contentItemId || !store.head.working || store.documentDirty || store.conflict || store.head.working.document.schemaVersion !== revision.document.schemaVersion) return;
  store.document = JSON.parse(JSON.stringify(revision.document));
  await nextTick();
  await runtime.saveDocument();
  if (!store.documentDirty) store.selectedRevision = null;
}
const failureOpen = ref(false);
const pendingSourceCreation = ref<{ identity: string; input: string; jobId: string; briefId: string } | null>(null);
async function prepareAiCreation() {
  preparationError.value = "";
  store.generationIntent = true;
  const direct = store.input.creationMode === "social";
  const result = await runtime.flowActions.beginGeneration(direct);
  if (result.kind === "waiting" && result.reason === "job" && store.sourceJob
      && ["queued", "running"].includes(store.sourceJob.status) && store.brief) {
    pendingSourceCreation.value = { identity: identity.value, input: JSON.stringify(store.input),
      jobId: store.sourceJob.jobId, briefId: store.brief.briefId };
  }
  if (result.kind === "blocked") {
    if (!result.notified) appMessage.warning(result.reason);
    return;
  }
  if (direct && result.kind === "waiting" && result.reason === "confirmation"
      && store.generation?.modelSource === "workspace" && currentQuote.value)
    await runtime.startGeneration();
}
async function enterEditor() {
  if (navigationBusy.value || inputBusy.value || documentInteracting.value) return;
  if (store.input.creationMode === "social" && !manualCreation.value) {
    if (modelLoading.value || modelError.value || !creationModels.value.length || missingModels.value.length) {
      store.panel = "conditions";
      preparationError.value = modelLoading.value ? "正在读取模型配置，请稍候再试。"
        : modelError.value || !creationModels.value.length ? "模型配置尚未读取成功，请重新读取配置。"
          : modelIssue.value;
      return;
    }
    return prepareAiCreation();
  }
  preparationError.value = "";
  const saved = await runtime.saveConditions();
  if (saved?.kind === "blocked" || !store.brief || store.inputDirty) return;
  const work = await runtime.createWork();
  if (work?.kind === "done" && manualCreation.value) {
    runtime.retainOriginalWork();
    store.panel = "document";
  }
}
// 仅延续当前页面这次 AI 创作点击；刷新、换账号或修改条件后不会自动发起生成。
watch([pendingSourceCreation, () => store.sourceJob?.status, () => store.sourceSnapshot?.snapshotId,
  () => JSON.stringify(store.input), identity, navigationBusy, recoveryPending, loading], async () => {
  const pending = pendingSourceCreation.value;
  if (!pending) return;
  if (pending.identity !== identity.value || pending.input !== JSON.stringify(store.input)
      || pending.jobId !== store.sourceJob?.jobId || pending.briefId !== store.brief?.briefId) {
    pendingSourceCreation.value = null;
    return;
  }
  if (navigationBusy.value || recoveryPending.value || loading.value) return;
  if (store.sourceJob?.status === "failed" || store.sourceJob?.status === "canceled") {
    if (store.sourceJob.status === "failed" && store.panel === "document") failureOpen.value = true;
    pendingSourceCreation.value = null;
    return;
  }
  if (store.sourceJob?.status === "completed" && store.sourceSnapshot?.snapshotId === store.sourceJob.snapshotId) {
    pendingSourceCreation.value = null;
    await enterEditor();
  }
}, { flush: "post" });
const sourceSnapshotCurrent = computed(() => store.sourceSnapshot?.workspaceId === workspaceId.value
  && store.sourceSnapshot?.briefId === store.brief?.briefId
  && JSON.stringify(store.sourceSnapshot?.sources.map((source) => source.input)) === JSON.stringify(store.input.sources));
const sourceFailed = computed(() => store.sourceJob?.briefId === store.brief?.briefId
  && store.sourceJob?.briefVersion === store.brief?.version
  && ["failed", "canceled"].includes(store.sourceJob?.status ?? ""));
const sourceProblems = computed(() => (sourceSnapshotCurrent.value ? store.sourceSnapshot?.sources ?? [] : []).flatMap((source) => {
  const label = source.title || source.input.label || `资料 ${source.ordinal + 1}`;
  if (source.readableScope === "unavailable") return [`${label}：暂时无法获取内容，请更换来源或上传可读取的资料。`];
  if (source.readableScope === "title" || source.readableScope === "summary")
    return [`${label}：未取得完整原文，将使用现有${source.readableScope === "title" ? "标题" : "摘要"}和你填写的方向${store.input.contentType === "article" ? "，并尝试通过模型联网补充资料" : "进行创作"}。`];
  return source.warnings.filter((warning) => ["excerptOnly", "mediaNotRead", "visualNotInterpreted"].includes(warning.code))
    .map((warning) => `${label}：${warning.message}`);
}));
async function saveBeforeExpansion() {
  const result = await runtime.saveConditions();
  return result?.kind === "done" && Boolean(store.brief) && !store.inputDirty;
}
const missingModels = computed(() => {
  const executor = creationModels.value.find(model => model.role === "executor");
  return creationModels.value.filter(model => {
    if (model.role === "strategy" && store.input.creationMethod !== "replica" && executor?.source === "managed" && executor.configurationReady) return false;
    if (model.role === "strategy" && executor?.source === "workspace" && model.source !== "workspace") return true;
    return !model.configurationReady || !model.generationReady;
  });
});
const modelIssue = computed(() => missingModels.value.some((model) => model.reason === "endpointUnavailable")
  ? "模型服务地址无效"
  : "请先配置创作模型");
const modelSettingsPath = computed(() => `/settings?section=models&modelType=${missingModels.value.some((model) => model.role === "image") ? "image" : "llm"}`);
const selected = computed(() => store.selectedRevision);
const sourceNeeded = computed(() => Boolean(store.input.sources?.length && !store.brief?.sourceSnapshotId));
const factChoice = ref<Record<string, string>>({});
const factNote = ref<Record<string, string>>({});
const replicaMethodText = ref("");
const analysisMethodText = ref("");
const editPromptOpen = ref(false);
const editCandidateOpen = ref(false);
const editSelection = ref<NeutralTextSelection | null>(null);
const editBase = ref("");
const editInstruction = ref("");
const imageTarget = ref<ImageEditTarget | null>(null);
const imageDocumentKey = ref("");
const imagePromptOpen = ref(false);
const imageCandidateOpen = ref(false);
const imagePrompt = ref("");
const imageWidth = ref(1024);
const imageHeight = ref(1024);
const cropOpen = ref(false);
const cropTarget = ref<Extract<ImageEditTarget, { operation: "crop" }> | null>(null);
const cropDocumentKey = ref("");
const cropX = ref(0);
const cropY = ref(0);
const cropWidth = ref(1);
const cropHeight = ref(1);
const imageCanReference = computed(() => Boolean(imageTarget.value && "sourceAssetId" in imageTarget.value
  && imageTarget.value.sourceAssetId));
const imageQuoteAwaiting = computed(() => store.imageEdit?.commandStatus === CREATIVE_AWAITING_CONFIRMATION
  && !store.imageEdit.job);
watch(() => creativeDocumentKey(store.document), (key) => {
  if (imagePromptOpen.value && imageDocumentKey.value !== key) imagePromptOpen.value = false;
});
function requestImageEdit(target: ImageEditTarget) {
  if (!store.head?.working || controlsLocked.value || store.conflict || documentSavePending.value
    || imageEditUnresolved.value || editUnresolved.value || generationUnresolved.value) return;
  imageTarget.value = target;
  imageDocumentKey.value = creativeDocumentKey(store.document);
  imagePrompt.value = "";
  imageWidth.value = 1024;
  imageHeight.value = 1024;
  imagePromptOpen.value = true;
}
function requestCrop(target: ImageEditTarget) {
  if (target.operation !== "crop" || !store.head?.working || controlsLocked.value || store.conflict
    || documentSavePending.value || imageEditUnresolved.value) return;
  const item = store.document.media.find((media) => media.assetId === target.sourceAssetId);
  if (!item) return;
  cropTarget.value = target;
  cropDocumentKey.value = creativeDocumentKey(store.document);
  cropX.value = 0;
  cropY.value = 0;
  cropWidth.value = item.image.width;
  cropHeight.value = item.image.height;
  cropOpen.value = true;
}
async function submitCrop() {
  if (!cropTarget.value || cropDocumentKey.value !== creativeDocumentKey(store.document)
    || cropWidth.value <= 0 || cropHeight.value <= 0) return;
  cropOpen.value = false;
  await runtime.cropImage(cropTarget.value, cropX.value, cropY.value, cropWidth.value, cropHeight.value,
    cropDocumentKey.value);
}
async function quoteImageEdit() {
  if (!imageTarget.value || !imagePrompt.value.trim() || imageDocumentKey.value !== creativeDocumentKey(store.document)) return;
  const target = imageTarget.value;
  const key = imageDocumentKey.value;
  imagePromptOpen.value = false;
  await runtime.prepareImageEdit(target, imagePrompt.value, imageWidth.value, imageHeight.value,
    false, key);
}
const currentEditBase = computed(() => store.head?.working
  ? `${store.head.version}:${store.head.working.bodyVersion}:${store.head.working.bodyHash}` : "");
watch(() => currentEditBase.value, () => {
  if (editPromptOpen.value && editBase.value !== currentEditBase.value) editPromptOpen.value = false;
});
function requestEditSelection(selection: NeutralTextSelection, instruction = "") {
  if (editAvailable.value !== true || !store.head?.working || controlsLocked.value || store.documentDirty || store.conflict
      || documentSavePending.value || editUnresolved.value) return;
  editSelection.value = selection;
  editBase.value = currentEditBase.value;
  editInstruction.value = instruction;
  editPromptOpen.value = true;
}
function handoffSelection(selection: NeutralTextSelection, instruction: string) {
  const head = store.head;
  if (!head?.working || editAvailable.value !== true || !assistant.canWrite || assistant.workspaceId !== workspaceId.value
      || store.documentDirty || store.conflict || controlsLocked.value || documentSavePending.value || editUnresolved.value
      || documentReadOnly.value) {
    appMessage.warning("请先确认已保存工作稿，并处理未完成的编辑。");
    return false;
  }
  const attached = assistant.edit({ ...selection, contentItemId: head.contentItemId, contentBodyId: head.working.contentBodyId,
    expectedItemVersion: head.version, expectedBodyVersion: head.working.bodyVersion, expectedBodyHash: head.working.bodyHash },
    instruction.trim());
  if (attached) openAssistant();
  return attached;
}
function sendToAssistant() {
  if (editSelection.value && editBase.value === currentEditBase.value && handoffSelection(editSelection.value, editInstruction.value)) {
    editPromptOpen.value = false;
  }
}
async function submitEdit() {
  if (!editSelection.value || !editInstruction.value.trim() || editBase.value !== currentEditBase.value) return;
  await runtime.prepareEdit(editSelection.value, editInstruction.value, editBase.value);
  if (editOpen.value) editPromptOpen.value = false;
}
watch(() => [store.brief?.briefId, store.brief?.preview.input.replicaMethod] as const,
  ([, method]) => { replicaMethodText.value = method?.mode === "user" ? method.method ?? "" : ""; },
  { immediate: true });
watch(() => store.replicaAnalysis?.candidateId, () => {
  const candidate = store.replicaAnalysis?.candidate;
  analysisMethodText.value = candidate ? [
    candidate.originalBrief, candidate.method.angle, candidate.method.structure,
    candidate.method.rhythm, candidate.method.expression,
  ].filter(Boolean).join("\n") : "";
}, { immediate: true });
const replicaSourceReadable = computed(() => Boolean(
  store.sourceSnapshot?.sources.some((source) => source.input.kind === "link"
    && source.readableScope === "extractedText" && source.fragments.some((fragment) => fragment.text.trim()))
));
const awaitingGeneration = computed(
  () => store.generation?.commandStatus === CREATIVE_AWAITING_CONFIRMATION && !store.generation.job
);
const awaitingAnalysis = computed(() =>
  store.replicaAnalysis?.commandStatus === CREATIVE_AWAITING_CONFIRMATION && !store.replicaAnalysis.job
);
const awaitingEdit = computed(() =>
  store.edit?.commandStatus === CREATIVE_AWAITING_CONFIRMATION && !store.edit.job
);
const analyzedMethodAdopted = computed(() => Boolean(
  store.brief?.preview.input.replicaMethod?.mode === "ai"
  && store.brief.preview.input.replicaMethod.analysisCandidateId === store.replicaAnalysis?.candidateId
));
const candidateAvailable = computed(() => store.generation?.outcome?.candidateBodyId);
const currentJob = computed(() => store.generation?.job);
const generationProgress = computed(() => {
  const job = currentJob.value;
  if (!job || !["queued", "running"].includes(job.status)) return "";
  if (job.cancelRequested) return "已请求取消";
  if (job.status === "queued") return "已排队";
  const reference = taskFeed.related(null, store.generation?.commandId);
  if (reference?.jobId === job.jobId) return reference.stageLabel;
  const steps = store.generation?.imageSteps;
  if (!steps?.length) return "查看进度";
  const done = steps.filter((step) => step.status === "settled" && step.assetId).length;
  return `已生成 ${done}/${steps.length} 张`;
});
watch(() => store.generation?.commandId, (commandId) => {
  if (commandId && taskRoute.query["commandId"] === commandId && taskRoute.query["taskView"] === "usage")
    toolsOpen.value = true;
});
const showRecreate = computed(() => articleWorkbench.value && !manualCreation.value
  && store.generation?.request.contentItemId === store.head?.contentItemId
  && ["failed", "completed", "canceled"].includes(currentJob.value?.status ?? ""));
const recreateDisabled = computed(() => controlsLocked.value || documentReadOnly.value || documentInteracting.value
  || store.conflict || generationUnresolved.value || analysisUnresolved.value || editUnresolved.value
  || imageEditUnresolved.value || workbenchReviewRunning.value || flow.value.state === "running"
  || store.generation?.quota?.status === "reconciliationRequired");
async function recreateArticle() {
  const commandId = store.generation?.commandId;
  if (!showRecreate.value || recreateDisabled.value || !(await flushEditor())) return;
  if (!showRecreate.value || recreateDisabled.value || store.generation?.commandId !== commandId) return;
  await prepareAiCreation();
}
const generationFailure = computed(() => {
  const generation = store.generation;
  if (generation?.job?.status !== "failed" || generation.request.contentItemId !== store.head?.contentItemId) return null;
  const reason = generation.errorMessage?.trim() || generation.job.message?.trim();
  if (["15067", "CREATIVE_GENERATION_OUTPUT_INVALID"].includes(generation.errorCode))
    return { reason: "AI 返回的内容格式有误，请重新创作。", settings: "" };
  const textFailure = ["20008", "TEXT_MODEL_REQUEST_FAILED"].includes(generation.errorCode) || reason === "文本模型请求失败";
  if (textFailure && generation.modelSource === "workspace") {
    const steps = generation.inputVersion.preparation.textSteps;
    const invalid = creationModels.value.find((model) => model.reason === "endpointUnavailable"
      && steps.some((step) => step.model.configurationId === model.configurationId && step.model.role === model.role));
    return {
      reason: invalid ? "模型服务地址无效" : "文本模型请求失败，请检查模型配置。",
      settings: "/settings?section=models&modelType=llm",
    };
  }
  return {
    reason: reason || "未收到具体失败原因。请稍后重试，若仍失败，请联系管理员查看任务记录。",
    settings: "",
  };
});
const creationFailure = computed(() => sourceFailed.value && store.sourceJob?.status === "failed"
  ? { reason: "创作资料读取失败，请重试。", settings: "" } : generationFailure.value);
// 只提醒当前任务进入失败状态的那一次。恢复历史记录、取消和查询中断均不弹窗。
watch([() => store.generation?.commandId, () => currentJob.value?.status], ([id, status], [previousId]) => {
  if (id && id === previousId && status === "failed" && generationFailure.value
      && !loading.value && store.panel === "document") failureOpen.value = true;
});
watch([identity, () => store.head?.contentItemId, () => store.panel, loading], () => {
  failureOpen.value = false;
});
async function retryFailedCreation() {
  failureOpen.value = false;
  if (sourceFailed.value) await enterEditor();
  else await recreateArticle();
}
/** 图片步骤反映持久账本，不把部分候选解释为全量成功。 */
const imageStepLabel = (status: string) =>
  ({
    pending: "等待生成",
    prepared: "等待调用",
    dispatched: "调用中，结果待确认",
    unknown: "结果未知，需核对",
    settled: "图片已生成",
    released: "未调用，额度已释放",
    reconciliationRequired: "费用待核对",
  })[status] ?? "状态待核对";
const revisionLabels = { working: "工作稿", candidate: "候选稿", frozen: "定稿", superseded: "历史工作稿" };

watch(
  () => [store.sourceSnapshot?.snapshotId, store.brief?.version, JSON.stringify(store.input.factDecisions)] as const,
  () => {
    const choices: Record<string, string> = {};
    const notes: Record<string, string> = {};
    for (const decision of store.input.factDecisions ?? []) {
      choices[decision.conflictKey] = decision.selectedSourceOrdinal === null
        ? ""
        : String(decision.selectedSourceOrdinal);
      notes[decision.conflictKey] = decision.resolutionNote ?? "";
    }
    factChoice.value = choices;
    factNote.value = notes;
  },
  { immediate: true },
);

function factChoiceOptions(conflict: { alternatives: { sourceOrdinal: number; value: string }[] }) {
  return [
    { label: "填写人工处理说明", value: "" },
    ...conflict.alternatives.map((alternative) => ({
      label: `来源 ${alternative.sourceOrdinal + 1}：${alternative.value}`,
      value: String(alternative.sourceOrdinal),
    })),
  ];
}

function applyFactChoice(conflictKey: string, value: string | null) {
  const selected = value ?? "";
  factChoice.value[conflictKey] = selected;
  factNote.value[conflictKey] = "";
  runtime.setFactDecision(conflictKey, selected ? Number(selected) : null, selected ? null : factNote.value[conflictKey]);
}

function applyFactNote(conflictKey: string, value: string | null) {
  const note = value ?? "";
  factNote.value[conflictKey] = note;
  factChoice.value[conflictKey] = "";
  runtime.setFactDecision(conflictKey, null, note);
}
</script>

<template>
  <main class="creative-workspace">
    <header class="creative-row creative-header">
      <h1><component :is="store.input.creationMode === 'social' || store.input.contentType !== 'image' ? FileText : Images"
        class="size-5" aria-hidden="true" />{{ store.input.creationMode === "social"
          ? "社交媒体创作"
          : store.input.contentType === "image" ? "图片创作" : "图文创作" }}</h1>
      <AppButton :icon="store.input.creationMode === 'social' && store.panel === 'conditions' ? RefreshCw : ChevronLeft" :disabled="navigationBusy"
        @click="returnFromWorkspace">{{ store.input.creationMode === "social" && store.panel === "conditions" ? "切换账号" : "返回" }}</AppButton>
    </header>
    <p v-if="loading" role="status">正在读取创作记录…</p>
    <section v-else-if="!available">
      <p>当前创作不可读取，请确认登录身份与工作空间。</p>
      <AppButton @click="runtime.restore">重新读取</AppButton>
    </section>
    <template v-else>
      <div v-if="!articleWorkbench" class="studio-workspace-tabbar" :class="{ 'is-hidden': store.panel === 'conditions' }">
        <div class="studio-workspace-tabs" role="group" aria-label="创作工作区">
          <button
            type="button"
            :class="{ active: flow.stage === 'input' && store.panel === 'conditions' }"
            :aria-pressed="flow.stage === 'input' && store.panel === 'conditions'"
            @click="returnFromWorkspace"
          >
            <span class="studio-workspace-tab-label">条件</span>
          </button>
          <button
            type="button"
            :disabled="!store.head"
            :class="{ active: store.panel === 'document' }"
            :aria-pressed="store.panel === 'document'"
            @click="store.panel = 'document'"
          >
            <span class="studio-workspace-tab-label">创作</span>
          </button>
          <button type="button" :disabled="controlsLocked || !store.head?.frozenBodyId || Boolean(store.head?.working)"
            @click="runtime.enterDelivery">
            <span class="studio-workspace-tab-label">平台准备</span>
          </button>
        </div>
      </div>
      <div v-if="store.panel !== 'conditions' && !articleWorkbench" class="creative-row creative-header">
        <div class="creative-row">
          <AppButton
            type="primary"
            data-testid="workspace-main-action"
            :icon="mainActionIcon"
            :disabled="mainActionDisabled"
            @click="handleMainAction">{{ mainActionLabel }}</AppButton>
          <AppButton v-if="store.head && !store.generationIntent && !manualCreation" :icon="Sparkles"
            :disabled="controlsLocked || generationUnresolved || analysisUnresolved || editUnresolved"
            @click="runtime.generateAnotherVersion">生成另一版</AppButton>
          <AppButton v-if="store.generationIntent && store.head?.working" :disabled="controlsLocked"
            @click="runtime.retainOriginalWork">保留原稿</AppButton>
          <AppButton v-if="store.head?.frozenBodyId" :icon="Download" :disabled="navigationBusy"
            @click="runtime.downloadFrozenWork">导出定稿</AppButton>
        </div>
        <span v-if="flow.disabledReason" role="status">{{ flow.disabledReason }}</span>
      </div>
      <section v-if="pendingLabel && !busy" class="creative-input-section">
        <AppAlert type="warning" :message="pendingReadOnly
          ? `${pendingLabel}结果未确认，请按原位置只读核对；不会再次发送图片请求。`
          : `${pendingLabel}结果未确认，请重试原操作或核对服务器记录。`" />
        <div class="creative-row">
          <AppButton :icon="pendingReadOnly ? RefreshCw : undefined" @click="runtime.retryPending">
            {{ pendingReadOnly ? '核对原图片请求' : '重试原操作' }}
          </AppButton>
          <AppButton v-if="!pendingReadOnly" @click="runtime.discardLocal">重新读取已保存内容</AppButton>
        </div>
      </section>
      <section v-if="recoveryPending" class="creative-input-section">
        <AppAlert
          type="warning"
          message="部分原请求尚未查到结果，不能确定是否已成功。当前创作暂不可修改；重新查询不会重复生成或收费。"
        />
        <AppButton :icon="RefreshCw" :disabled="navigationBusy" @click="runtime.recheckRecovery">
          重新查询原请求
        </AppButton>
      </section>
      <p v-if="copiedRoute"><RouterLink :to="copiedRoute">打开已保存副本</RouterLink></p>
      <div v-show="store.panel === 'conditions'" class="creative-launcher">
        <CreativeInputPanel
          ref="inputPanel"
          :workspace-id="workspaceId"
          :identity="identity"
          :locked="inputLocked || Boolean(pendingSourceCreation)"
          :before-prepare="saveBeforeExpansion"
          :action-locked="navigationBusy"
          :save-state="conditionSaveState"
          :save-error="conditionSaveError"
          @busy-change="inputBusy = $event"
          @finish="enterEditor"
          @adopt-hotspot="runtime.adoptHotspot"
          @account-name-change="accountName = $event"
          @platform-key-change="platformKey = $event"
          @save="runtime.saveConditions"
        >
          <template #review>
            <p v-if="pendingSourceCreation" role="status">正在准备创作资料，完成后自动继续…</p>
            <p v-else-if="preparationNotice" role="status">{{ preparationNotice }}</p>
            <AppAlert v-if="preparationError" type="error" show-icon :message="preparationError">
              <RouterLink v-if="!manualCreation && missingModels.length" :to="modelSettingsPath">去设置</RouterLink>
              <AppButton v-else-if="modelError" type="link" @click="runtime.refreshModels">重新读取配置</AppButton>
            </AppAlert>
            <p v-else-if="!manualCreation && !modelLoading && missingModels.length" class="creative-factor-help" role="status">
              {{ modelIssue }}
              <RouterLink :to="modelSettingsPath">去设置</RouterLink>
            </p>
            <p v-else-if="!manualCreation && modelError" role="status">{{ modelError }}
              <AppButton type="link" @click="runtime.refreshModels">重新读取配置</AppButton>
            </p>
            <section v-if="!manualCreation && store.input.sources?.length && (sourceFailed || sourceProblems.length || (sourceSnapshotCurrent && factConflicts.length))" class="creative-input-section">
              <div v-if="sourceFailed" role="alert" class="creative-row">
                <span>资料暂时未能处理完成，请重试或更换资料。</span>
                <AppButton type="link" :disabled="controlsLocked" @click="runtime.readSourceInput">重试</AppButton>
              </div>
              <p v-for="problem in sourceProblems" :key="problem" role="status">{{ problem }}</p>
              <section v-if="sourceSnapshotCurrent && factConflicts.length" class="creative-fact-conflicts">
                <h3>资料事实冲突</h3>
                <p>不同资料对同一事实给出了不同版本。请选择采用的来源，或填写人工处理说明；这不是系统对事实真实性的证明。</p>
                <article v-for="conflict in factConflicts" :key="conflict.conflictKey" class="creative-fact-conflict">
                  <h4>{{ conflict.factType }} · {{ conflict.factKey }}</h4>
                  <AppSelect
                    :value="factChoice[conflict.conflictKey] ?? ''"
                    :options="factChoiceOptions(conflict)"
                    :disabled="controlsLocked"
                    placeholder="请选择处理方式"
                    @update:value="applyFactChoice(conflict.conflictKey, String($event ?? ''))"
                  />
                  <AppTextarea
                    v-if="!(factChoice[conflict.conflictKey] ?? '')"
                    :value="factNote[conflict.conflictKey] ?? ''"
                    :maxlength="2000"
                    :rows="3"
                    placeholder="例如：以最新公告为准，生成时不要把两份数字合并"
                    @update:value="applyFactNote(conflict.conflictKey, String($event ?? ''))"
                  />
                  <ul class="creative-issues">
                    <li v-for="alternative in conflict.alternatives" :key="`${conflict.conflictKey}-${alternative.sourceOrdinal}`">
                      来源 {{ alternative.sourceOrdinal + 1 }}：{{ alternative.value }} · {{ alternative.evidenceText }}
                    </li>
                  </ul>
                </article>
                <p v-if="unresolvedFactConflicts.length" role="status">
                  还有 {{ unresolvedFactConflicts.length }} 项事实冲突未处理。处理完成后继续创作。
                </p>
              </section>
            </section>
            <section v-if="store.input.creationMethod === 'replica' && store.brief?.sourceSnapshotId
                && store.sourceSnapshot?.snapshotId === store.brief.sourceSnapshotId"
              class="creative-input-section">
              <h3>复刻方法确认</h3>
              <p v-if="!replicaSourceReadable">当前链接没有可读正文，不能据此分析原文。请补充可使用的资料并重新读取。</p>
              <template v-else>
                <div class="creative-row">
                  <AppButton :icon="Sparkles"
                    :disabled="controlsLocked || store.inputDirty || analysisUnresolved"
                    @click="runtime.prepareAnalysis">AI 分析创作思路</AppButton>
                  <AppButton v-if="awaitingAnalysis" :disabled="controlsLocked"
                    @click="analysisOpen = true">查看分析费用</AppButton>
                  <AppButton v-if="store.replicaAnalysis?.job && ['queued', 'running'].includes(store.replicaAnalysis.job.status)"
                    :disabled="controlsLocked" @click="runtime.cancelAnalysis">取消分析</AppButton>
                </div>
                <p v-if="store.replicaAnalysis?.job" role="status">
                  原文分析：{{ CREATIVE_JOB_LABELS[store.replicaAnalysis.job.status] || store.replicaAnalysis.job.status }}
                  <span v-if="store.replicaAnalysis.quota?.status === 'reconciliationRequired'">，费用待核对</span>
                </p>
                <p v-if="store.replicaAnalysis && !analysisCurrent && !analyzedMethodAdopted">
                  分析来自旧创作条件，不能直接采用。请核对来源和本次要求。
                </p>
                <template v-if="store.replicaAnalysis?.candidate">
                  <h3>原文事实线索</h3>
                  <p v-if="!store.replicaAnalysis.candidate.sourceFacts.length">没有可定位的事实线索。</p>
                  <ul v-else class="creative-issues">
                    <li v-for="(fact, index) in store.replicaAnalysis.candidate.sourceFacts" :key="`fact-${index}`">
                      {{ fact.claim }} <q>{{ fact.evidenceExcerpt }}</q>
                    </li>
                  </ul>
                  <h3>原文观点</h3>
                  <p v-if="!store.replicaAnalysis.candidate.sourceOpinions.length">没有可定位的原文观点。</p>
                  <ul v-else class="creative-issues">
                    <li v-for="(opinion, index) in store.replicaAnalysis.candidate.sourceOpinions" :key="`opinion-${index}`">
                      {{ opinion.claim }} <q>{{ opinion.evidenceExcerpt }}</q>
                    </li>
                  </ul>
                  <h3>方法推断与原创建议</h3>
                  <dl class="creative-metrics">
                    <dt>切入</dt><dd>{{ store.replicaAnalysis.candidate.method.angle }}</dd>
                    <dt>结构</dt><dd>{{ store.replicaAnalysis.candidate.method.structure }}</dd>
                    <dt>节奏</dt><dd>{{ store.replicaAnalysis.candidate.method.rhythm }}</dd>
                    <dt>表达</dt><dd>{{ store.replicaAnalysis.candidate.method.expression }}</dd>
                    <dt>原创方向</dt><dd>{{ store.replicaAnalysis.candidate.originalBrief }}</dd>
                  </dl>
                  <h3>待核实项</h3>
                  <ul class="creative-issues">
                    <li v-for="(warning, index) in store.replicaAnalysis.candidate.uncertainties"
                      :key="`warning-${index}`">{{ warning }}</li>
                  </ul>
                  <AppTextarea v-model:value="analysisMethodText" :maxlength="4000" :rows="6"
                    aria-label="审阅后的原创创作方法" />
                  <AppButton :icon="Check" :disabled="controlsLocked || store.inputDirty
                    || !analysisCurrent || !analysisMethodText.trim() || analyzedMethodAdopted"
                    @click="runtime.adoptAnalyzedMethod(analysisMethodText)">采用我审阅的方法</AppButton>
                </template>
                <p>也可以不进行收费分析，自行确认方法或跳过。来源片段不证明事实已核实或素材可转载。</p>
                <AppTextarea v-model:value="replicaMethodText" :maxlength="4000" :rows="4"
                  aria-label="自己的创作方法" placeholder="写下想借鉴的结构，以及你的原创主题和表达角度" />
                <div class="creative-row">
                  <AppButton :icon="Check" :disabled="controlsLocked || store.inputDirty || !replicaMethodText.trim()"
                    @click="runtime.adoptReplicaMethod('user', replicaMethodText)">确认我的方法</AppButton>
                  <AppButton :disabled="controlsLocked || store.inputDirty"
                    @click="runtime.adoptReplicaMethod('skip', '')">跳过方法分析</AppButton>
                </div>
                <p v-if="store.brief.preview.input.replicaMethod" role="status">
                  {{ store.brief.preview.input.replicaMethod.mode === "ai" ? "已采用审阅后的 AI 方法"
                    : store.brief.preview.input.replicaMethod.mode === "user"
                      ? "已确认用户自拟方法" : "已选择跳过方法分析" }}
                </p>
              </template>
            </section>

          </template>
        </CreativeInputPanel>
      </div>
      <div v-if="store.head" v-show="store.panel === 'document'" class="creative-workbench" :class="{ 'is-article': store.head.contentType === 'article' }">
        <section class="creative-main-column">
          <section v-if="store.conflict || documentSaveError" class="creative-input-section">
            <AppAlert type="warning" :message="documentSaveError || '服务器工作稿已变化，本地稿已保留。'" />
            <div class="creative-row">
              <AppButton :disabled="operationLocked || navigationBusy" @click="runtime.compareDocuments"
                >查看差异</AppButton
              >
              <AppButton
                :icon="Copy"
                :disabled="operationLocked || navigationBusy || documentInteracting"
                @click="runtime.copyLocalDocument"
                >另存本地稿</AppButton
              >
              <AppButton
                :icon="RefreshCw"
                :disabled="operationLocked || navigationBusy"
                @click="documentPersistence.inspect"
                >核对保存结果</AppButton
              >
              <AppButton
                v-if="documentSavePending && !store.conflict"
                :disabled="!canSaveDocument"
                @click="runtime.saveDocument"
                >重试原保存</AppButton
              >
            </div>
          </section>
          <CreativeDocumentWorkspace
            v-if="store.head.working"
            ref="documentWorkspace"
            :key="`${store.resetVersion}:${store.head.workspaceId}:${store.head.working.contentBodyId}`"
            :workspace-id="store.head.workspaceId"
            :account-name="accountName"
            :platform-key="platformKey"
            :document="store.document"
            :brief="store.brief?.preview"
            :item-id="store.head.contentItemId"
            :actions="writerActions"
            :active="Boolean(store.generation?.job && ['queued', 'running'].includes(store.generation.job.status))"
            :status="store.generation?.job?.status ?? 'draft'"
            :message="store.generation?.job?.message ?? ''"
            :quality="workbenchQuality"
            :quality-checking="workbenchReviewRunning && workbenchReview?.operation === 'quality'"
            :humanizing="workbenchReviewRunning && workbenchReview?.operation === 'humanize'"
            :read-only="documentReadOnly || applyingAssistant"
            :saving="Boolean(busy) || documentPersistence.saving.value"
            :save-disabled="!canSaveDocument"
            :can-convert="!store.documentDirty && !controlsLocked && !store.conflict"
            :can-edit-selection="editAvailable === true && !store.documentDirty && !store.conflict && !documentSavePending
              && !controlsLocked && !editUnresolved"
            :conversion-key="`${store.head.version}:${store.head.working.bodyVersion}:${store.head.working.bodyHash}`"
            @change="store.document = $event"
            @save="runtime.saveDocument"
            @convert="runtime.convertDocument"
            @edit-selection="requestEditSelection"
            @edit-image="requestImageEdit"
            @crop-image="requestCrop"
            @interaction-change="documentInteracting = $event"
          >
            <template #actions>
              <AppButton v-if="generationProgress && currentJob" type="text" class="text-studio-ai"
                @click="taskFeed.showPanel(currentJob.jobId)">{{ generationProgress }}</AppButton>
              <AppButton :icon="History" @click="openHistory">创作记录</AppButton>
              <AppButton v-if="sourceFailed && !pendingSourceCreation" :icon="RefreshCw"
                :disabled="controlsLocked" @click="enterEditor">重试创作</AppButton>
              <AppButton v-else-if="showRecreate" :icon="RefreshCw"
                :disabled="recreateDisabled" @click="recreateArticle">重新创作</AppButton>
              <AppButton v-if="!showRecreate || flow.mainAction !== 'prepareGeneration'"
                type="primary" data-testid="workspace-main-action"
                :icon="flow.mainAction === 'freezeWork' ? undefined : mainActionIcon"
                :disabled="mainActionDisabled" @click="handleMainAction">{{ mainActionLabel }}</AppButton>
            </template>
          </CreativeDocumentWorkspace>
          <AppAlert v-if="workbenchReview?.errorMessage" type="warning" :message="workbenchReview.errorMessage" />
          <div v-if="workbenchReview?.document" class="creative-row">
            <AppButton @click="reviewCandidateOpen = true">查看全文修改稿</AppButton>
            <span v-if="!workbenchReviewCurrent">原稿已变化，修改稿保留供查看。</span>
          </div>
          <AppAlert v-if="!store.workspaceSupported" type="warning"
            message="当前作品格式尚无可用工作区，可继续查看有权历史记录，不能编辑或生成。" />
          <AppAlert v-if="store.head?.contentType === 'article' && editAvailable === false"
            type="warning" message="选区修改暂不可用，仍可手动编辑和保存作品。" />
          <section v-if="!store.head.working && store.head.frozenBodyId" class="creative-input-section">
            <h2>已保存定稿</h2>
            <div class="creative-row">
              <AppButton
                v-if="store.head.frozenBodyId"
                :disabled="navigationBusy"
                @click="runtime.viewRevision(store.head.frozenBodyId)"
                >查看定稿</AppButton
              >
              <AppButton :disabled="controlsLocked" @click="runtime.reopenDocument">继续编辑</AppButton>
              <AppButton v-if="store.head.frozenBodyId" :disabled="controlsLocked"
                @click="runtime.enterDelivery">准备发布</AppButton>
            </div>
          </section>

        </section>
        <AppDrawer v-model:open="historyOpen" title="创作记录" width="min(460px, 100vw)">
          <div v-if="creationFailure" class="creative-row">
            <span>AI 创作失败 · {{ creationFailure.reason }}</span>
            <RouterLink v-if="creationFailure.settings" :to="creationFailure.settings">去模型设置</RouterLink>
          </div>
          <p v-if="!navigationBusy && !creationFailure && !store.revisions.records.length">暂无修改记录</p>
          <ul class="creative-choice-list"><li v-for="entry in store.revisions.records" :key="entry.contentBodyId">
            <button :disabled="navigationBusy" @click="async () => { await runtime.viewRevision(entry.contentBodyId); if (store.selectedRevision?.contentBodyId === entry.contentBodyId) historyOpen = false }">
              <strong>{{ entry.title || '未命名文章' }}</strong><span>{{ entry.updatedAt?.replace('T', ' ').slice(0, 19) }} · 版本 {{ entry.versionNo }}</span>
            </button></li></ul>
          <div v-if="store.revisions.totalCount > CREATIVE_PAGE_SIZE" class="creative-row"><AppButton :disabled="navigationBusy || store.page <= 1" @click="runtime.changePage(store.page - 1)">上一页</AppButton><AppButton :disabled="navigationBusy || store.page * CREATIVE_PAGE_SIZE >= store.revisions.totalCount" @click="runtime.changePage(store.page + 1)">下一页</AppButton></div>
        </AppDrawer>
        <AppButton v-if="!articleWorkbench" :icon="History" @click="toolsOpen = true">创作记录与检查</AppButton>
        <AppDrawer v-model:open="toolsOpen" title="创作记录与检查" class="sm:max-w-none" width="min(560px, 100vw)">
        <aside class="creative-record-drawer">
          <AppButton v-if="pollPaused" :disabled="navigationBusy" :icon="RefreshCw"
            @click="runtime.resumeProgress">重新查询进度</AppButton>
          <p v-if="creationFailure">{{ creationFailure.reason }}</p>
          <section v-if="store.head.contentType === 'article' && store.head.working" class="creative-input-section">
            <h2>文字体检</h2>
            <div class="creative-row">
              <AppButton :disabled="controlsLocked || store.documentDirty || store.conflict || documentSavePending"
                @click="runtime.checkSavedQuality">检查已保存稿</AppButton>
            </div>
            <template v-if="qualityCurrent && qualityReport">
              <p>本地规则提示，非事实审核或 AI 检测结论；不会修改作品。</p>
              <p v-if="qualityReport.truncated">仅分析前 {{ qualityReport.analyzedCharacters }} 字。</p>
              <p v-if="!qualityReport.findings.length">未命中已配置的文字案例，仍需自行核对内容。</p>
              <ul v-else class="creative-issues">
                <li v-for="(finding, index) in qualityReport.findings" :key="`${index}:${finding.issue}`">
                  <strong>{{ finding.issue }}</strong>：{{ finding.action }}
                </li>
              </ul>
            </template>
            <p v-else-if="qualityReport">工作稿已变化，请保存后重新检查。</p>
          </section>
          <section v-if="store.head.contentType === 'article' && store.edit" class="creative-input-section">
            <h2>选区修改</h2>
            <p v-if="store.edit.job" role="status">
              {{ CREATIVE_JOB_LABELS[store.edit.job.status] || store.edit.job.status }} · {{ store.edit.job.message }}
            </p>
            <p v-if="store.edit.errorMessage">{{ store.edit.errorMessage }}</p>
            <p v-if="store.edit.quota?.status === 'reconciliationRequired'">费用待核对，不会自动重新调用模型。</p>
            <p v-if="!editCurrent && !store.edit.candidate?.adoptedBodyId">
              原工作稿已变化；保留候选供查看，不会覆盖当前修改。
            </p>
            <div class="creative-row">
              <AppButton v-if="awaitingEdit" :disabled="controlsLocked" @click="editOpen = true">查看编辑费用</AppButton>
              <AppButton v-if="store.edit.job && ['queued', 'running'].includes(store.edit.job.status)"
                :disabled="controlsLocked" @click="runtime.cancelEdit">取消编辑</AppButton>
              <AppButton v-if="store.edit.candidate" :disabled="controlsLocked"
                @click="editCandidateOpen = true">审阅修改稿</AppButton>
            </div>
          </section>
          <section v-if="store.imageEdit" class="creative-input-section">
            <h2>图片修改</h2>
            <p v-if="store.imageEdit.job" role="status">
              {{ CREATIVE_JOB_LABELS[store.imageEdit.job.status as keyof typeof CREATIVE_JOB_LABELS] || store.imageEdit.job.status }}
              · {{ store.imageEdit.job.message }}
            </p>
            <p v-if="store.imageEdit.errorMessage">{{ store.imageEdit.errorMessage }}</p>
            <p v-if="store.imageEdit.quota?.status === 'reconciliationRequired'">费用待核对；不会自动重新调用模型。</p>
            <p v-if="store.imageEdit.generatedAssetId && !store.imageEdit.candidate">
              图片已归档，候选尚未就绪；目前只能下载，等待原任务核对，不会重新生成。
            </p>
            <p v-if="!imageEditCurrent && !store.imageEdit.candidate?.adoptedBodyId">原稿已变化，候选只能预览或下载。</p>
            <div class="creative-row">
              <AppButton v-if="imageQuoteAwaiting" :disabled="controlsLocked" @click="imageEditOpen = true">查看图片费用</AppButton>
              <AppButton v-if="store.imageEdit.job && ['queued', 'running'].includes(store.imageEdit.job.status)"
                :disabled="controlsLocked" @click="runtime.cancelImageEdit">取消图片任务</AppButton>
              <AppButton v-if="store.imageEdit.candidate" :disabled="controlsLocked"
                @click="imageCandidateOpen = true">审阅图片候选</AppButton>
              <AppButton v-if="store.imageEdit.generatedAssetId || store.imageEdit.candidate?.generatedAssetId"
                :icon="Download" :disabled="controlsLocked" @click="runtime.downloadImageEditAsset">下载生成图片</AppButton>
            </div>
          </section>
          <section v-if="(!articleWorkbench && !manualCreation) || store.generation" class="creative-input-section">
            <h2>{{ store.head.contentType === "image" ? "图片创作" : "AI 创作" }}</h2>
            <p v-if="sourceNeeded">创作资料尚未准备完成。</p>
            <div class="creative-actions">
              <AppButton
                v-if="!articleWorkbench && !store.inputVersion && store.generationIntent"
                :icon="Sparkles"
                :disabled="controlsLocked || store.inputDirty || sourceNeeded || unresolvedFactConflicts.length > 0 || generationUnresolved"
                @click="runtime.prepareGeneration"
                >开始创作</AppButton
              >
              <AppButton
                v-else-if="!articleWorkbench && store.generationIntent"
                :icon="Sparkles"
                :disabled="
                  controlsLocked || store.dirty || store.conflict || !store.head.working || generationUnresolved
                "
                @click="runtime.prepareGeneration"
                >查看生成费用</AppButton
              >
              <AppButton v-if="awaitingGeneration" :disabled="controlsLocked" @click="generationOpen = true"
                >查看待确认生成</AppButton
              >
            </div>
            <template v-if="store.generation">
              <p v-if="currentJob && currentJob.status !== 'failed'" role="status">
                {{ CREATIVE_JOB_LABELS[currentJob.status] }} · {{ currentJob.message }}
              </p>
              <p v-if="store.generation.errorMessage && currentJob?.status !== 'failed'">{{ store.generation.errorMessage }}</p>
              <dl v-if="store.generation.quota" class="creative-metrics">
                <dt>已消耗额度</dt>
                <dd>{{ store.generation.quota.consumedUnits }}</dd>
                <dt>剩余预占</dt>
                <dd>{{ store.generation.quota.remainingUnits }}</dd>
                <dt>核算状态</dt>
                <dd>{{ store.generation.quota.status }}</dd>
              </dl>
              <ol v-if="store.generation.imageSteps?.length" class="creative-issues">
                <li v-for="(step, index) in store.generation.imageSteps" :key="step.stepKey">
                  第 {{ store.generation.request.retryStepKey
                    ? store.generation.inputVersion.preparation.imageSteps.findIndex(
                      (item) => item.stepKey === store.generation?.request.retryStepKey
                    ) + 1 : index + 1 }} 张：{{ imageStepLabel(step.status) }}
                </li>
              </ol>
              <p v-if="store.generation.outcome && store.generation.imageSteps?.some((step) => step.status !== 'settled')">
                已保存可用图片候选，其余图片未完成；可查看候选并决定是否采用。
              </p>
              <p v-if="currentJob && ['failed', 'canceled'].includes(currentJob.status)">
                未产出候选稿不代表没有费用，额度以当前核算记录为准。
              </p>
            <AppButton
                v-if="runtime.retryableImageStep() && store.head.working"
                :icon="Sparkles"
                :disabled="controlsLocked || store.dirty || store.conflict || generationUnresolved"
                @click="runtime.prepareImageRetry"
                >重新生成未完成的单张图片</AppButton
              >
              <AppButton
                v-if="store.generation.request.retryOfCommandId && store.generation.commandStatus === 'canceled' &&
                  !store.generation.job"
                :icon="ChevronLeft"
                :disabled="controlsLocked"
                @click="runtime.returnToRetryParent"
                >返回上次图片任务</AppButton
              >
              <AppButton
                v-if="store.head?.contentType === 'image' && store.head.working && !store.generation.outcome &&
                  currentJob && ['failed', 'canceled'].includes(currentJob.status) &&
                  store.generation.imageSteps?.some((step) => step.status === 'settled' && step.assetId)"
                :icon="Images"
                :disabled="controlsLocked || store.documentDirty || store.conflict || documentSavePending"
                @click="runtime.recoverGeneratedImages"
                >恢复已生成图片</AppButton
              >
              <AppButton
                v-if="currentJob && ['queued', 'running'].includes(currentJob.status)"
                :disabled="controlsLocked || currentJob.cancelRequested"
                @click="runtime.cancelGeneration"
                >{{ currentJob.cancelRequested ? "已请求取消" : "取消生成" }}</AppButton
              >
              <AppButton
                v-if="candidateAvailable"
                :disabled="navigationBusy"
                @click="runtime.viewRevision(candidateAvailable)"
                >查看候选稿</AppButton
              >
              <details>
                <summary>本次生成的原条件</summary>
                <CreativeInputSummary :value="store.generation.inputVersion.preparation" />
              </details>
            </template>
          </section>
          <section class="creative-input-section">
            <h2>版本记录</h2>
            <ul class="creative-choice-list">
              <li v-for="revision in store.revisions.records" :key="revision.contentBodyId">
                <button type="button" :disabled="navigationBusy" @click="runtime.viewRevision(revision.contentBodyId)">
                  <strong>{{ revision.title || "未命名图文" }}</strong>
                  <span>{{ revisionLabels[revision.status] }} · {{ revision.versionNo }}</span>
                </button>
              </li>
            </ul>
            <div class="creative-row creative-pagination">
              <AppButton
                :icon="ChevronLeft"
                :disabled="navigationBusy || store.page <= 1"
                aria-label="上一页版本"
                @click="runtime.changePage(store.page - 1)"
              />
              <span>{{ store.page }} 页</span>
              <AppButton
                :icon="ChevronRight"
                :disabled="navigationBusy || store.page * CREATIVE_PAGE_SIZE >= store.revisions.totalCount"
                aria-label="下一页版本"
                @click="runtime.changePage(store.page + 1)"
              />
            </div>
          </section>
        </aside>
        </AppDrawer>
      </div>
      <section v-if="selected" ref="candidateSection" class="creative-revision-view">
        <div class="creative-row">
          <h2>{{ revisionLabels[selected.status] }} · {{ selected.versionNo }}</h2>
          <AppButton @click="store.selectedRevision = null">关闭</AppButton>
          <AppButton v-if="selected.status === 'superseded' && store.head?.working?.document.schemaVersion === selected.document.schemaVersion" :disabled="controlsLocked || documentReadOnly || store.documentDirty || store.conflict || documentSavePending" @click="restoreRevision">恢复此版本</AppButton>
        </div>
        <CreativeDocumentWorkspace
          :key="`${store.resetVersion}:${selected.workspaceId}:${selected.contentBodyId}`"
          :workspace-id="selected.workspaceId"
          :document="selected.document"
          read-only
          :saving="false"
        />
        <section v-if="selected.generation?.verificationNotes?.length" class="grid gap-2" aria-label="待核对事项">
          <h3 class="text-base font-semibold">待核对 · {{ selected.generation.verificationNotes.length }} 项</h3>
          <AppAlert v-for="(note, index) in selected.generation.verificationNotes" :key="index" type="warning" show-icon :message="note" />
        </section>
        <details v-if="selected.generation?.factReferences?.length">
          <summary>对照原文 · {{ selected.generation.factReferences.length }} 条引文</summary>
          <p>下方列出能定位到的原文。请确认时间、对象和适用范围与正文一致。</p>
          <small class="text-studio-secondary">来源快照 {{ selected.generation.factSourceSnapshotId }}</small>
          <div v-for="(reference, index) in selected.generation.factReferences" :key="index" class="creative-field">
            <p>正文：{{ reference.claim }}</p>
            <p>来源 {{ reference.sourceOrdinal + 1 }} · 文本位置 {{ reference.start }}–{{ reference.end }}</p>
            <blockquote>{{ reference.excerpt }}</blockquote>
          </div>
        </details>
        <details v-if="selected.generation?.sourceThinking.length">
          <summary>来源结构分析</summary>
          <p v-for="source in selected.generation.sourceThinking" :key="source.sourceOrdinal">{{ source.structure }}</p>
        </details>
        <p v-if="selected.status === 'candidate' && store.documentDirty">
          工作稿还有未保存的修改。请先保存或下载，再采用候选稿。
        </p>
        <div class="creative-row">
          <AppButton
            v-if="selected.status === 'candidate'"
            :icon="Check"
            :disabled="controlsLocked || store.documentDirty || store.conflict || !selectedCandidateCurrent"
            @click="runtime.adoptCandidate"
            >采用为工作稿</AppButton
          >
          <AppButton
            v-if="['candidate', 'frozen'].includes(selected.status)"
            :icon="Copy"
            :disabled="controlsLocked"
            @click="runtime.copyRevision"
            >复制为新作品</AppButton
          >
        </div>
      </section>
    </template>
    <CreativeDocumentComparison
      v-if="store.head && comparisonOpen"
      v-model:open="comparisonOpen"
      :workspace-id="workspaceId"
      :local-document="store.document"
      :remote-revision="comparison?.revision ?? null"
      :loaded="Boolean(comparison)"
      :busy="navigationBusy"
      :can-use-server="canUseServerDocument"
      :can-copy="!operationLocked && Boolean(store.head.working)"
      :unresolved-save="documentSavePending"
      @refresh="runtime.compareDocuments"
      @use-server="runtime.useServerDocument"
      @copy-local="runtime.copyLocalDocument"
    />

    <AppModal v-if="creationFailure" v-model:open="failureOpen" title="AI 创作失败" size="sm">
      <p>{{ creationFailure.reason }}</p>
      <template #footer>
        <RouterLink v-if="creationFailure.settings" :to="creationFailure.settings">去模型设置</RouterLink>
        <AppButton @click="failureOpen = false">关闭</AppButton>
        <AppButton v-if="sourceFailed || showRecreate" type="primary"
          :disabled="sourceFailed ? controlsLocked : recreateDisabled" @click="retryFailedCreation">
          {{ sourceFailed ? "重试创作" : "重新创作" }}
        </AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="generationOpen" title="开始创作" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.generation">
        <p v-if="store.generation.maximumQuotaUnits !== null" class="creative-amount">最高 {{ store.generation.maximumQuotaUnits }} 额度</p>
        <p v-if="store.generation.modelSource === 'workspace'">使用你在设置中配置的模型，费用由模型供应商收取。生成结果保留为新版本，可审阅后采用。</p>
        <p v-else>{{ store.generation.request.retryOfCommandId
          ? "本次只为一张未发送图片建立新预算。原图和原费用不变；接受后预占额度，不会发送到社交平台。"
          : "接受后预占额度并生成候选稿，不会发送到社交平台。已发出的模型调用即使取消或失败，也可能产生费用。" }}</p>
        <details><summary>查看本次创作条件</summary><CreativeInputSummary :value="store.generation.inputVersion.preparation"
          :account-name="accountName"
          :single-image-step-key="store.generation.request.retryStepKey" /></details>
      </template>
      <template #footer>
        <AppButton :disabled="controlsLocked" @click="runtime.rejectGeneration">放弃本次生成</AppButton>
        <AppButton
          :disabled="controlsLocked || store.dirty || store.conflict || !awaitingGeneration || !currentQuote"
          @click="runtime.startGeneration"
          >{{ store.generation?.modelSource === 'workspace' ? '开始生成' : '接受费用并生成' }}</AppButton
        >
      </template>
    </AppModal>
    <AppModal v-model:open="analysisOpen" title="确认原文分析费用" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.replicaAnalysis">
        <p class="creative-amount">最高 {{ store.replicaAnalysis.maximumQuotaUnits }} 额度</p>
        <p>仅分析已读取的链接正文片段，生成待审阅的方法候选；不生成作品，也不发送平台。已发出的模型调用可能产生费用。</p>
      </template>
      <template #footer>
        <AppButton :disabled="controlsLocked || !awaitingAnalysis" @click="runtime.rejectAnalysis">放弃本次分析</AppButton>
        <AppButton :disabled="controlsLocked || !analysisCurrent || !awaitingAnalysis"
          @click="runtime.startAnalysis">接受费用并分析</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="imagePromptOpen" title="创作这张图片" size="lg" :closable="!busy" :mask-closable="!busy">
      <p>只修改选定的图片位置，原工作稿不变；生成后仍需审阅采用。</p>
      <AppTextarea v-model:value="imagePrompt" :maxlength="200000" :rows="4"
        aria-label="图片创作要求" placeholder="描述希望得到的画面" />
      <div class="creative-row">
        <label>宽度 px
          <AppInputNumber :value="imageWidth" :min="1" :max="16000000" :precision="0"
            @update:value="imageWidth = Number($event)" />
        </label>
        <label>高度 px
          <AppInputNumber :value="imageHeight" :min="1" :max="16000000" :precision="0"
            @update:value="imageHeight = Number($event)" />
        </label>
      </div>
      <p>使用你在设置中配置的图片模型，由模型供应商计费。
        <RouterLink to="/settings?section=models&modelType=image">配置图片模型</RouterLink>
      </p>
      <p v-if="imageCanReference">当前图片模型接口支持文字生图；原图保留，生成后可比较并采用。</p>
      <template #footer>
        <AppButton @click="imagePromptOpen = false">返回作品</AppButton>
        <AppButton :disabled="controlsLocked || !imagePrompt.trim() || !Number.isInteger(imageWidth)
          || !Number.isInteger(imageHeight) || imageWidth <= 0 || imageHeight <= 0
          || imageWidth * imageHeight > 16000000 || imageDocumentKey !== creativeDocumentKey(store.document)"
          @click="quoteImageEdit">生成图片</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="cropOpen" title="裁切图片" size="lg">
      <template v-if="cropTarget">
        <p>裁切会生成新的不可变图片并保存当前工作稿，原图不会被覆盖。</p>
        <div class="creative-row">
          <label class="creative-field"><span>左边距</span><AppInputNumber :value="cropX" :min="0" :precision="0"
            @update:value="cropX = Number($event ?? 0)" /></label>
          <label class="creative-field"><span>上边距</span><AppInputNumber :value="cropY" :min="0" :precision="0"
            @update:value="cropY = Number($event ?? 0)" /></label>
        </div>
        <div class="creative-row">
          <label class="creative-field"><span>裁切宽度</span><AppInputNumber :value="cropWidth" :min="1" :precision="0"
            @update:value="cropWidth = Number($event ?? 0)" /></label>
          <label class="creative-field"><span>裁切高度</span><AppInputNumber :value="cropHeight" :min="1" :precision="0"
            @update:value="cropHeight = Number($event ?? 0)" /></label>
        </div>
      </template>
      <template #footer>
        <AppButton @click="cropOpen = false">取消</AppButton>
        <AppButton :disabled="controlsLocked || !cropTarget || cropDocumentKey !== creativeDocumentKey(store.document)
          || cropWidth <= 0 || cropHeight <= 0" @click="submitCrop">裁切并保存</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="imageEditOpen" :title="store.imageEdit?.modelSource === 'workspace' ? '图片创作' : '确认图片创作费用'" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.imageEdit">
        <p v-if="store.imageEdit.modelSource === 'workspace'">使用你配置的图片模型，由模型供应商计费。</p>
        <p v-else class="creative-amount">最高 {{ store.imageEdit.maximumQuotaUnits }} 额度</p>
        <p>只生成一张待审阅候选，不覆盖原图或发送平台。已发出的模型调用可能产生费用。</p>
        <p>目标：{{ store.imageEdit.target.operation }}；{{ 'sourceAssetId' in store.imageEdit.target
          && store.imageEdit.target.sourceAssetId ? '指定原图' : '新增图片' }}</p>
      </template>
      <template #footer>
        <AppButton :disabled="controlsLocked || !imageQuoteAwaiting" @click="runtime.rejectImageEdit">取消</AppButton>
        <AppButton :disabled="controlsLocked || !imageQuoteAwaiting || !imageEditCurrent || store.documentDirty || store.conflict"
          @click="runtime.startImageEdit">{{ store.imageEdit?.modelSource === 'workspace' ? '生成图片' : '接受费用并生成图片' }}</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="imageCandidateOpen" title="审阅图片候选" size="xl">
      <template v-if="store.imageEdit?.candidate">
        <p v-if="store.imageEdit.candidate.adoptedBodyId">候选已采用，当前作品仍以最新工作稿为准。</p>
        <p v-else-if="!imageEditCurrent">原稿已变化，不能覆盖人工修改；仍可下载图片。</p>
        <p>只处理 {{ store.imageEdit.target.operation }} 指定位置；请检查完整候选稿。</p>
        <CreativeDocumentWorkspace :document="store.imageEdit.candidate.document"
          :workspace-id="workspaceId" read-only :saving="false" />
      </template>
      <template #footer>
        <AppButton @click="imageCandidateOpen = false">保留原稿</AppButton>
        <AppButton v-if="store.imageEdit?.candidate" :icon="Download" :disabled="controlsLocked"
          @click="runtime.downloadImageEditAsset">下载图片</AppButton>
        <AppButton :disabled="controlsLocked || !imageEditCurrent || store.documentDirty || store.conflict
          || !store.imageEdit?.candidate || Boolean(store.imageEdit.candidate.adoptedBodyId)"
          @click="runtime.adoptImageEdit">采用候选</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="editPromptOpen" title="修改选中文字" size="lg" :closable="!busy" :mask-closable="!busy">
      <p v-if="editSelection">已选择 {{ editSelection.selectedText.length }} 个字符；只修改这处正文，原稿保留。</p>
      <AppTextarea v-model:value="editInstruction" :maxlength="1000" :rows="4"
        aria-label="本次修改要求" placeholder="写下希望怎样修改这段文字" />
      <template #footer>
        <AppButton :disabled="Boolean(busy)" @click="editPromptOpen = false">取消</AppButton>
        <AppButton :disabled="controlsLocked || !assistant.canWrite || editBase !== currentEditBase" @click="sendToAssistant">交给智能助手</AppButton>
        <AppButton :disabled="controlsLocked || !editInstruction.trim() || editBase !== currentEditBase"
          @click="submitEdit">查看费用</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="editOpen" title="确认选区编辑费用" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.edit">
        <p v-if="store.edit.modelSource === 'workspace'">使用你配置的文本模型，由模型供应商计费。</p>
        <p v-else class="creative-amount">最高 {{ store.edit.maximumQuotaUnits }} 额度</p>
        <p>生成后可审阅并采用修改稿，原文保留。已发出的模型调用可能产生费用。</p>
      </template>
      <template #footer>
        <AppButton :disabled="controlsLocked || !awaitingEdit" @click="runtime.rejectEdit">放弃本次编辑</AppButton>
        <AppButton :disabled="controlsLocked || !editCurrent || store.documentDirty || !awaitingEdit"
          @click="runtime.startEdit">接受费用并生成修改稿</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="editCandidateOpen" title="审阅选区修改稿" size="xl">
      <template v-if="store.edit?.candidate">
        <p v-if="store.edit.candidate.adoptedBodyId">这份修改已采用，当前作品仍以最新工作稿为准。</p>
        <p v-else-if="!editCurrent">原工作稿已经变化，不能覆盖人工编辑；可查看或下载这份候选。</p>
        <ArticleRevisionCheck v-else-if="store.head?.working && !store.documentDirty && !store.conflict"
          :original="store.head.working.document" :candidate="store.edit.candidate.document" />
        <CreativeDocumentWorkspace
          :document="store.edit.candidate.document" :workspace-id="workspaceId" read-only :saving="false" />
      </template>
      <template #footer>
        <AppButton @click="editCandidateOpen = false">保留原稿</AppButton>
        <AppButton :disabled="controlsLocked || store.documentDirty || store.conflict
          || !editCurrent || !store.edit?.candidate || Boolean(store.edit.candidate.adoptedBodyId)"
          @click="runtime.adoptEdit">采用修改稿</AppButton>
      </template>
    </AppModal>
    <AppConfirmModal
      :open="Boolean(confirmation)"
      :title="confirmation?.title"
      :description="confirmation?.description"
      :ok-text="confirmation?.okText"
      tone="info"
      :width="420"
      @confirm="runtime.answerConfirmation(true)"
      @cancel="runtime.answerConfirmation(false)"
    />
    <AppModal v-model:open="reviewCandidateOpen" title="检查全文修改稿" size="fullscreen" width="min(1520px, calc(100vw - 32px))">
      <ArticleRevisionCheck v-if="workbenchReviewCurrent && workbenchReview?.document && store.head?.working"
        :original="store.head.working.document" :candidate="workbenchReview.document" />
      <CreativeDocumentWorkspace v-if="workbenchReview?.document" :document="workbenchReview.document"
        :workspace-id="workspaceId" :quality="workbenchReview.quality" read-only :saving="false" />
      <template #footer>
        <AppButton @click="reviewCandidateOpen = false">保留原稿</AppButton>
        <AppButton :disabled="controlsLocked || !workbenchReviewCurrent || !workbenchReview?.candidateBodyId"
          @click="runtime.adoptWorkbenchReview">采用修改稿</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="recordsOpen" title="最近创作" size="lg">
      <div class="creative-record-tabs" role="tablist" aria-label="最近创作类型">
        <button
          type="button"
          role="tab"
          :aria-selected="recordsKind === 'work'"
          :class="{ active: recordsKind === 'work' }"
          @click="runtime.openRecords('work')"
        >
          作品
        </button>
        <button
          type="button"
          role="tab"
          :aria-selected="recordsKind === 'brief'"
          :class="{ active: recordsKind === 'brief' }"
          @click="runtime.openRecords('brief')"
        >
          创作条件
        </button>
      </div>
      <p v-if="recordsLoading" role="status">正在读取记录…</p>
      <AppAlert v-else-if="recordsError" type="warning" :message="recordsError" />
      <p v-else-if="!records.records.length">暂无已保存记录</p>
      <ul v-else class="creative-record-list">
        <li v-for="record in records.records" :key="`${records.kind}:${record.recordId}`">
          <TaskReferenceLink :item-id="record.contentItemId" :command-id="record.commandId" @open="recordsOpen = false" />
          <button type="button" :disabled="navigationBusy" @click="runtime.openRecord(record)">
            <strong>{{ record.label || (records.kind === "work" ? "未命名作品" : "未命名创作") }}</strong>
            <span>
              {{ record.contentType || "未选择形式" }} ·
              {{ record.updatedAt.replace("T", " ") }}
            </span>
            <span v-if="records.kind === 'work'">
              {{ record.hasFrozenBody ? "有定稿" : record.hasWorkingBody ? "编辑中" : "尚未建立正文" }}
            </span>
            <span v-else>
              {{ record.creationMethod || "尚未选择创作方式" }} · {{ record.briefStatus || "草稿" }}
            </span>
          </button>
        </li>
      </ul>
      <div v-if="records.hasMore" class="creative-row creative-record-more">
        <AppButton :disabled="recordsLoading" @click="runtime.readRecords(recordsKind, false)">加载更早记录</AppButton>
      </div>
    </AppModal>
  </main>
</template>

<style src="../styles/CreativeWorkspace.css"></style>
