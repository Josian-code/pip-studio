<script setup lang="ts">
import { creativeSourceRoleLabel } from "../model/creative-source-roles";
import { computed, ref, watch } from "vue";
import {
  FileText,
  Images,
  RefreshCw,
  Plus,
  Save,
  Sparkles,
  Copy,
  Check,
  ChevronLeft,
  ChevronRight,
  History,
  Download,
} from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppModal, AppTextarea, AppInputNumber, AppSelect } from "@/shared/ui";
import { contentDocumentHasBody } from "../model/content-workspace-registry";
import type { CreativeInputPanelNavigation } from "../model/creative-input-steps";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { creativeDocumentKey } from "../lib/creative-document";
import { useCreativeWorkspaceRuntime } from "../model/useCreativeWorkspaceRuntime";
import {
  CREATIVE_AWAITING_CONFIRMATION,
  CREATIVE_JOB_LABELS,
  CREATIVE_PAGE_SIZE,
  CREATIVE_SCOPE_LABELS,
} from "../model/creative-workspace.store";
import CreativeInputPanel from "./CreativeInputPanel.vue";
import CreativeDocumentWorkspace from "./CreativeDocumentWorkspace.vue";
import CreativeInputSummary from "./CreativeInputSummary.vue";
import CreativeDocumentComparison from "./CreativeDocumentComparison.vue";

const runtime = useCreativeWorkspaceRuntime();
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
  confirmation,
  copiedRoute,
  inspirationReturn,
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
const { status: documentSaveStatus, error: documentSaveError, pending: documentSavePending } = documentPersistence;
const controlsLocked = computed(() => locked.value || inputBusy.value);
const mainActionDisabled = computed(() => navigationBusy.value || inputBusy.value || documentInteracting.value
  || Boolean(flow.value.disabledReason && flow.value.mainAction !== "repair"));
const mainActionIcon = computed(() => guidedMainAction.value ? ChevronRight : ({
  repair: RefreshCw, recover: RefreshCw, observe: History, compare: Copy, reviewDelivery: Check,
  adoptCandidate: Check, nextInput: ChevronRight, readSources: FileText, adoptSources: Check,
  reviewMethod: Sparkles, prepareGeneration: Sparkles, startGeneration: Sparkles,
  freezeWork: Save, enterDelivery: Check,
})[flow.value.mainAction]);
const conditionStep = ref<0 | 1 | 2>(0);
const inputPanel = ref<CreativeInputPanelNavigation | null>(null);
const guidedMainAction = computed(() => !store.head && conditionStep.value < 2
  && (flow.value.mainAction === "nextInput" || flow.value.mainAction === "prepareGeneration"));
const mainActionLabel = computed(() => guidedMainAction.value ? "下一步" : flow.value.label);
async function handleMainAction() {
  if (mainActionDisabled.value) return;
  const action = flow.value.mainAction;
  if (!store.head && (action === "nextInput" || action === "prepareGeneration")) {
    store.panel = "conditions";
    if (inputPanel.value?.advanceGuidedInput().kind !== "ready") return;
  } else if (action === "repair" || action === "readSources" || action === "adoptSources"
      || action === "reviewMethod") {
    store.panel = "conditions";
    inputPanel.value?.revealInputStep(action === "repair" ? undefined : 1);
  }
  await runtime.executeMainAction();
}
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
const imageReference = ref(false);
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
  imageReference.value = false;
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
    imageCanReference.value && imageReference.value, key);
}
const currentEditBase = computed(() => store.head?.working
  ? `${store.head.version}:${store.head.working.bodyVersion}:${store.head.working.bodyHash}` : "");
watch(() => currentEditBase.value, () => {
  if (editPromptOpen.value && editBase.value !== currentEditBase.value) editPromptOpen.value = false;
});
function requestEditSelection(selection: NeutralTextSelection) {
  if (editAvailable.value !== true || !store.head?.working || controlsLocked.value || store.documentDirty || store.conflict
      || documentSavePending.value || editUnresolved.value) return;
  editSelection.value = selection;
  editBase.value = currentEditBase.value;
  editInstruction.value = "";
  editPromptOpen.value = true;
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
const bodyHasText = computed(() => contentDocumentHasBody(store.document));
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
      <h1><component :is="store.input.contentType === 'image' ? Images : FileText" class="size-5"
        aria-hidden="true" />{{ store.input.contentType === "image" ? "图片创作" : "图文创作" }}</h1>
      <div class="creative-row">
        <AppButton :icon="RefreshCw" :disabled="navigationBusy || !available" @click="runtime.refresh"
          >刷新状态</AppButton
        >
        <AppButton :icon="History" :disabled="navigationBusy || !available" @click="runtime.openRecords()"
          >最近创作</AppButton
        >
        <AppButton :icon="Plus" :disabled="navigationBusy" @click="runtime.openNew">新建创作</AppButton>
      </div>
    </header>
    <p v-if="loading" role="status">正在读取创作记录…</p>
    <section v-else-if="!available">
      <p>当前创作不可读取，请确认登录身份与工作空间。</p>
      <AppButton @click="runtime.restore">重新读取</AppButton>
    </section>
    <template v-else>
      <p v-if="inspirationReturn"><RouterLink :to="inspirationReturn">返回所选热点</RouterLink></p>
      <div class="studio-workspace-tabbar">
        <div class="studio-workspace-tabs" role="group" aria-label="创作工作区">
          <button
            type="button"
            :class="{ active: flow.stage === 'input' && store.panel === 'conditions' }"
            :aria-pressed="flow.stage === 'input' && store.panel === 'conditions'"
            @click="store.panel = 'conditions'"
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
        <span role="status" aria-live="polite">{{
          busy ||
          (store.panel === "document"
            ? documentSaveStatus
            : store.inputDirty
              ? "有未保存条件"
              : store.brief
                ? "条件已保存"
                : "条件尚未保存")
        }}</span>
      </div>
      <div class="creative-row creative-header">
        <div class="creative-row">
          <AppButton type="primary" :icon="mainActionIcon" :disabled="mainActionDisabled"
            @click="handleMainAction">{{ mainActionLabel }}</AppButton>
          <AppButton v-if="store.head && !store.generationIntent" :icon="Sparkles"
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
          :locked="locked"
          @busy-change="inputBusy = $event"
          @step-change="conditionStep = $event"
          @adopt-hotspot="runtime.adoptHotspot"
        />
        <section class="creative-input-section">
          <div class="creative-row">
            <AppButton :icon="Save" :disabled="controlsLocked || !store.head && conditionStep !== 2"
              @click="runtime.saveConditions">保存条件</AppButton>
            <AppButton
              v-if="!store.head"
              :icon="FileText"
              :disabled="
                controlsLocked ||
                conditionStep !== 2 ||
                !store.brief ||
                store.inputDirty ||
                (store.input.creationMode === 'social' && !store.input.sceneKey)
              "
              @click="runtime.createWork"
              >进入工作区</AppButton
            >
          </div>
          <ul v-if="store.brief && !store.inputDirty" class="creative-issues">
            <li
              v-for="issue in store.brief.preview.issues.filter(
                (item) =>
                  ![
                    'inputFreezePending',
                    'generationPolicyPending',
                    'platformConstraintsPending',
                    'sourceRevalidationPending',
                  ].includes(item.code)
              )"
              :key="issue.code"
            >
              {{ issue.message }}
            </li>
          </ul>
        </section>
        <section v-if="store.input.sources?.length" class="creative-input-section">
          <div class="creative-row">
            <h2>来源证据</h2>
            <AppButton
              :disabled="
                controlsLocked ||
                !store.brief ||
                store.inputDirty ||
                store.sourceJob?.status === 'queued' ||
                store.sourceJob?.status === 'running'
              "
              @click="runtime.readSourceInput"
              >{{ store.sourceJob && !['queued', 'running'].includes(store.sourceJob.status) ? "重新读取资料" : "读取资料" }}</AppButton
            >
          </div>
          <p v-if="store.sourceJob" role="status">
            {{ CREATIVE_JOB_LABELS[store.sourceJob.status] }} · {{ store.sourceJob.message }}
          </p>
          <details
            v-for="source in store.sourceSnapshot?.sources ?? []"
            :key="source.ordinal"
            class="creative-evidence"
          >
            <summary>
              {{ source.title || source.input.label || `来源 ${source.ordinal + 1}` }} ·
              {{ CREATIVE_SCOPE_LABELS[source.readableScope] }}
            </summary>
            <p v-for="warning in source.warnings" :key="warning.code">{{ warning.message }}</p>
            <p v-if="source.input.role">资料用途：{{ creativeSourceRoleLabel(source.input.role) }}</p>
            <div v-if="source.adoptedDirection">
              <p>采用方向：{{ source.adoptedDirection.angleTitle || source.adoptedDirection.adoptedAngle }}</p>
              <p v-if="source.adoptedDirection.audienceHint">建议受众：{{ source.adoptedDirection.audienceHint }}</p>
              <p v-if="source.adoptedDirection.approach">讲述方法：{{ source.adoptedDirection.approach }}</p>
              <p v-for="point in source.adoptedDirection.outline" :key="point">建议要点：{{ point }}</p>
              <p v-for="risk in source.adoptedDirection.riskNotes" :key="risk">待核实：{{ risk }}</p>
              <p v-for="reference in source.adoptedDirection.referenceLinks" :key="reference">
                建议参考（未核实）：{{ reference }}
              </p>
            </div>
            <div v-for="(fragment, index) in source.fragments" :key="fragment.start">
              <p>已读片段 {{ index + 1 }} · 文本位置 {{ fragment.start }}–{{ fragment.end }}</p>
              <pre>{{ fragment.text }}</pre>
            </div>
          </details>
          <AppButton
            v-if="store.sourceSnapshot"
            :icon="Check"
            :disabled="
              controlsLocked || store.brief?.sourceSnapshotId === store.sourceSnapshot.snapshotId
            "
            @click="runtime.adoptSources"
          >
            {{
              store.brief?.sourceSnapshotId === store.sourceSnapshot.snapshotId ? "已采用这份资料" : "采用已查看资料"
            }}
          </AppButton>
          <section v-if="factConflicts.length" class="creative-fact-conflicts">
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
              还有 {{ unresolvedFactConflicts.length }} 项事实冲突未处理。处理完成后点击“采用已查看资料”。
            </p>
          </section>
        </section>
        <section v-if="store.input.creationMethod === 'replica' && store.brief?.sourceSnapshotId
            && store.sourceSnapshot?.snapshotId === store.brief.sourceSnapshotId"
          class="creative-input-section">
          <h2>复刻方法确认</h2>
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
      </div>
      <div v-if="store.head" v-show="store.panel === 'document'" class="creative-workbench">
        <section class="creative-main-column">
          <div v-if="store.head.frozenBodyId" class="creative-row">
            <AppButton :icon="Download" :disabled="navigationBusy" @click="runtime.downloadFrozenWork"
              >导出已保存定稿</AppButton>
          </div>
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
            :key="`${store.resetVersion}:${store.head.workspaceId}:${store.head.working.contentBodyId}`"
            :workspace-id="store.head.workspaceId"
            :document="store.document"
            :read-only="documentReadOnly"
            :saving="Boolean(busy)"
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
          />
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
          <div v-if="store.head.working" class="creative-row">
            <AppButton :icon="Save" :disabled="!canSaveDocument" @click="runtime.saveDocument">保存作品</AppButton>
            <AppButton
              :disabled="
                controlsLocked || store.conflict || !store.document.title.trim() || !bodyHasText
              "
              @click="runtime.freezeDocument"
              >保存定稿</AppButton
            >
          </div>
        </section>
        <aside class="creative-side-column">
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
          <section class="creative-input-section">
            <h2>{{ store.head.contentType === "image" ? "图片创作" : "AI 创作" }}</h2>
            <p v-if="sourceNeeded">尚未采用来源证据。</p>
            <p v-if="store.inputDirty">创作条件尚未保存。</p>
            <div class="creative-actions">
              <AppButton
                v-if="!store.inputVersion && store.generationIntent"
                :icon="Sparkles"
                :disabled="controlsLocked || store.inputDirty || sourceNeeded || unresolvedFactConflicts.length > 0 || generationUnresolved"
                @click="runtime.prepareGeneration"
                >开始创作</AppButton
              >
              <AppButton
                v-else-if="store.generationIntent"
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
              <p v-if="currentJob" role="status">
                {{ CREATIVE_JOB_LABELS[currentJob.status] }} · {{ currentJob.message }}
              </p>
              <p v-if="store.generation.errorMessage">{{ store.generation.errorMessage }}</p>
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
      </div>
      <section v-if="selected" class="creative-revision-view">
        <div class="creative-row">
          <h2>{{ revisionLabels[selected.status] }} · {{ selected.versionNo }}</h2>
          <AppButton @click="store.selectedRevision = null">关闭</AppButton>
        </div>
        <CreativeDocumentWorkspace
          :key="`${store.resetVersion}:${selected.workspaceId}:${selected.contentBodyId}`"
          :workspace-id="selected.workspaceId"
          :document="selected.document"
          read-only
          :saving="false"
        />
        <p v-for="(note, index) in selected.generation?.verificationNotes ?? []" :key="index">{{ note }}</p>
        <details v-if="selected.generation?.factReferences?.length">
          <summary>正文事实引用</summary>
          <p>原来源快照：{{ selected.generation.factSourceSnapshotId }}；引文定位不代表事实已核验。</p>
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
          当前有未保存正文，请先保存或下载保留，再处理候选稿。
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
    <AppModal v-model:open="preparationOpen" title="确认创作条件" size="lg" :closable="!busy" :mask-closable="!busy">
      <CreativeInputSummary v-if="store.preparation" :value="store.preparation" />
      <template #footer>
        <AppButton :disabled="Boolean(busy)" @click="preparationOpen = false">返回修改</AppButton>
        <AppButton :disabled="controlsLocked" @click="runtime.freezeInput">保存本次条件</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="generationOpen" title="确认生成费用" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.generation">
        <p class="creative-amount">最高 {{ store.generation.maximumQuotaUnits }} 额度</p>
        <p>{{ store.generation.request.retryOfCommandId
          ? "本次只为一张未发送图片建立新预算。原图和原费用不变；接受后预占额度，不会发送到社交平台。"
          : "接受后预占额度并生成候选稿，不会发送到社交平台。已发出的模型调用即使取消或失败，也可能产生费用。" }}</p>
        <CreativeInputSummary :value="store.generation.inputVersion.preparation"
          :single-image-step-key="store.generation.request.retryStepKey" />
      </template>
      <template #footer>
        <AppButton :disabled="controlsLocked" @click="runtime.rejectGeneration">放弃本次生成</AppButton>
        <AppButton
          :disabled="controlsLocked || store.dirty || store.conflict || !awaitingGeneration || !currentQuote"
          @click="runtime.startGeneration"
          >接受费用并生成</AppButton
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
      <label v-if="imageCanReference" class="creative-row">
        <input v-model="imageReference" type="checkbox" />使用原图作为参考（需模型支持，费用可能不同）
      </label>
      <template #footer>
        <AppButton @click="imagePromptOpen = false">返回作品</AppButton>
        <AppButton :disabled="controlsLocked || !imagePrompt.trim() || !Number.isInteger(imageWidth)
          || !Number.isInteger(imageHeight) || imageWidth <= 0 || imageHeight <= 0
          || imageWidth * imageHeight > 16000000 || imageDocumentKey !== creativeDocumentKey(store.document)"
          @click="quoteImageEdit">查看费用</AppButton>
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
    <AppModal v-model:open="imageEditOpen" title="确认图片创作费用" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.imageEdit">
        <p class="creative-amount">最高 {{ store.imageEdit.maximumQuotaUnits }} 额度</p>
        <p>只生成一张待审阅候选，不覆盖原图或发送平台。已发出的模型调用可能产生费用。</p>
        <p>目标：{{ store.imageEdit.target.operation }}；{{ 'sourceAssetId' in store.imageEdit.target
          && store.imageEdit.target.sourceAssetId ? '指定原图' : '新增图片' }}</p>
      </template>
      <template #footer>
        <AppButton :disabled="controlsLocked || !imageQuoteAwaiting" @click="runtime.rejectImageEdit">放弃本次报价</AppButton>
        <AppButton :disabled="controlsLocked || !imageQuoteAwaiting || !imageEditCurrent || store.documentDirty || store.conflict"
          @click="runtime.startImageEdit">接受费用并生成图片</AppButton>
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
        <AppButton :disabled="controlsLocked || !editInstruction.trim() || editBase !== currentEditBase"
          @click="submitEdit">查看费用</AppButton>
      </template>
    </AppModal>
    <AppModal v-model:open="editOpen" title="确认选区编辑费用" size="lg" :closable="!busy" :mask-closable="!busy">
      <template v-if="store.edit">
        <p class="creative-amount">最高 {{ store.edit.maximumQuotaUnits }} 额度</p>
        <p>接受后预占额度并生成待审阅的修改稿，不直接改动原文，也不会发送平台。已发出的模型调用可能产生费用。</p>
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
