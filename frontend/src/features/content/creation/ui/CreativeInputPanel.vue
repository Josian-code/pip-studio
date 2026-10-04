<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import {
  Search,
  Upload,
  Trash2,
  RefreshCw,
  Sparkles,
  FileText,
  Image as ImageIcon,
  Video,
  Music2,
} from "lucide-vue-next";
import {
  findPlatformEntry,
  normalizePlatformKey,
  platformEntries,
  PlatformGrid,
  PlatformLogo,
} from "@/entities/platform";
import { AccountSummaryCard } from "@/features/account";
import { SubscriptionExpansionPanel } from "@/features/inspiration";
import { AppAlert, AppButton, AppInput, AppModal, AppSelect, AppTextarea, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { useCreativeInputRuntime } from "../model/useCreativeInputRuntime";
import { readCreationLaunchPreset } from "../model/creation-launch";
import { CREATIVE_SOURCE_ROLE_OPTIONS } from "../model/creative-source-roles";
import { creativeInputStepIssue, type CreativeInputNavigationResult,
  type CreativeInputPanelNavigation, type CreativeInputStep } from "../model/creative-input-steps";
import {
  CREATIVE_CONTENT_OPTIONS,
  CREATIVE_METHOD_OPTIONS,
  CREATIVE_PAGE_SIZE,
  creativeContentTypes,
  useCreativeWorkspaceStore,
} from "../model/creative-workspace.store";

const props = defineProps<{ workspaceId: string; identity: string; locked: boolean }>();
const emit = defineEmits<{
  "busy-change": [value: boolean];
  "step-change": [value: CreativeInputStep];
  finish: [];
  "adopt-hotspot": [value: { hotspotItemId?: string; channelItemId?: string;
    sessionId?: string; sessionKind?: "hotspot" | "subscription"; candidateId?: string; userAngle?: string }];
}>();
const store = useCreativeWorkspaceStore();
const route = useRoute();
const runtime = useCreativeInputRuntime({
  workspaceId: () => props.workspaceId,
  identity: () => props.identity,
  locked: () => props.locked,
});
const {
  platforms,
  accounts,
  accountPage,
  accountTotal,
  accountQuery,
  platformError,
  accountError,
  selectedName,
  legacyDirectionSource,
  canRechooseLegacyDirection,
  capability,
  imageCanvases,
  imageCanvasLoading,
  imageCanvasError,
  inspirationQuery,
  inspirationTab,
  inspiration,
  hotspots,
  suggestions,
  suggestionError,
  hotspotSuggestions,
  hotspotSuggestionError,
  inspirationOpen,
  selectedHotspot,
  launchHotspotLoading,
  launchHotspotError,
  selectedSubscription,
  subscriptionRequirements,
  subscriptionAngle,
  subscriptionExpansion,
  hotspotManagedExpansion,
  expansion,
  expansionContextChanged,
  expansionBusy,
  expansionError,
  selectedCandidateId,
  userAngle,
  inputBusy,
  querying,
} = runtime;
const fileInput = ref<HTMLInputElement | null>(null);
const link = ref("");
const disabled = computed(() => props.locked || Boolean(inputBusy.value));
const guided = computed(() => !store.head);
const step = ref<CreativeInputStep>(0);
const furthestStep = ref<CreativeInputStep>(0);
const accountPickerOpen = ref(false);
const stepIssue = computed(() => creativeInputStepIssue(store.input, step.value));
const socialIssue = computed(() => {
  if (store.input.creationMode !== "social") return "";
  for (const currentStep of [0, 1, 3] as CreativeInputStep[]) {
    const issue = creativeInputStepIssue(store.input, currentStep);
    if (issue) return issue;
  }
  return "";
});
const stepEntries = computed(() => {
  if (store.input.creationMode !== "social") {
    return [
      { step: 0 as CreativeInputStep, label: "目标与形式" },
      { step: 1 as CreativeInputStep, label: "创作方式" },
      { step: 2 as CreativeInputStep, label: "来源与方向" },
      { step: 3 as CreativeInputStep, label: "本次要求" },
    ];
  }
  return [
    { step: 0 as CreativeInputStep, label: "目标账号" },
    { step: 1 as CreativeInputStep, label: "创作方式" },
    { step: 3 as CreativeInputStep, label: "内容形式" },
    { step: 4 as CreativeInputStep, label: "本次要求" },
  ];
});
const finalStep = computed<CreativeInputStep>(() =>
  store.input.creationMode === "social" ? 4 : 3,
);
const requirementsStep = computed<CreativeInputStep>(() =>
  store.input.creationMode === "social" ? 4 : 3,
);
const currentMethodLabel = computed(() =>
  CREATIVE_METHOD_OPTIONS.find((option) => option.value === store.input.creationMethod)?.label || "未选择");
const methodInputTitle = computed(() => ({
  inspiration: "选择一条灵感",
  replica: "提供原文链接",
  material: "上传创作资料",
  independent: "描述你的想法",
} as Record<string, string>)[store.input.creationMethod ?? ""] || "准备创作内容");
function methodDescription(value: string) {
  return ({
    inspiration: "从热点、订阅和灵感方向开始",
    replica: "提供原文链接，拆解结构后重写",
    material: "上传资料，让 AI 基于资料创作",
    independent: "只描述想法，从零开始创作",
  } as Record<string, string>)[value] || "";
}
watch(step, (value) => emit("step-change", value), { immediate: true });
watch(() => store.resetVersion, () => { step.value = 0; furthestStep.value = 0; }, { flush: "sync" });
watch(() => store.brief?.briefId, (value) => {
  if (value && !store.head && stepEntries.value.every((entry) => !creativeInputStepIssue(store.input, entry.step))) {
    step.value = finalStep.value;
    furthestStep.value = finalStep.value;
  }
}, { immediate: true, flush: "sync" });
function canVisitStep(value: CreativeInputStep) {
  const index = stepEntries.value.findIndex((entry) => entry.step === value);
  if (index < 0 || value > furthestStep.value) return false;
  return stepEntries.value
    .slice(0, index)
    .every((entry) => !creativeInputStepIssue(store.input, entry.step));
}
function goToStep(value: CreativeInputStep) {
  if (disabled.value || !canVisitStep(value)) return;
  step.value = value;
}
function nextStep() {
  return advanceGuidedInput();
}
function firstIssue(through: CreativeInputStep): CreativeInputNavigationResult | null {
  for (const entry of stepEntries.value) {
    if (entry.step > through) break;
    const reason = creativeInputStepIssue(store.input, entry.step);
    if (reason) {
      step.value = entry.step;
      return { kind: "invalid", step: entry.step, reason };
    }
  }
  return null;
}
function advanceGuidedInput(): CreativeInputNavigationResult {
  if (disabled.value) return { kind: "blocked" };
  if (!guided.value) return { kind: "ready" };
  const invalid = firstIssue(step.value);
  if (invalid) return invalid;
  if (step.value === finalStep.value) return { kind: "ready" };
  const currentIndex = stepEntries.value.findIndex((entry) => entry.step === step.value);
  const next = stepEntries.value[currentIndex + 1]?.step;
  if (next === undefined) return { kind: "ready" };
  furthestStep.value = Math.max(furthestStep.value, next) as CreativeInputStep;
  goToStep(next);
  return { kind: "advanced", step: next };
}
function previousStep() {
  const index = stepEntries.value.findIndex((entry) => entry.step === step.value);
  if (index > 0) goToStep(stepEntries.value[index - 1]!.step);
}
function revealInputStep(value?: CreativeInputStep): CreativeInputNavigationResult {
  if (disabled.value) return { kind: "blocked" };
  if (!guided.value) return { kind: "ready" };
  const requested = value === 2 && store.input.creationMode === "social" ? 1 : value;
  const invalid = firstIssue(requested ?? finalStep.value);
  if (invalid) return invalid;
  if (value === undefined) return { kind: "ready" };
  // 来源动作在社交模式落到“创作方式”步骤，不能把内部来源字段暴露成额外页面。
  const target = requested as CreativeInputStep;
  if (target === 1 || target === 3) {
    furthestStep.value = Math.max(furthestStep.value, target) as CreativeInputStep;
  }
  if (!canVisitStep(target)) return { kind: "blocked" };
  goToStep(target);
  return { kind: "advanced", step: target };
}
defineExpose<CreativeInputPanelNavigation>({ advanceGuidedInput, revealInputStep });
const launchHotspotAngle = computed(() => readCreationLaunchPreset(route.query)?.hotspotAngle ?? "");
const contentOptions = computed(() => {
  if (store.input.creationMode !== "social") return CREATIVE_CONTENT_OPTIONS;
  const available = creativeContentTypes(capability.value);
  return CREATIVE_CONTENT_OPTIONS.map((option) => ({
    ...option,
    disabled: option.disabled || !available.includes(option.value as "article" | "image"),
  }));
});
const contentTypeCards = computed(() => [
  { value: "article" as const, label: "图文", icon: FileText },
  { value: "image" as const, label: "生图", icon: ImageIcon },
  { value: "video" as const, label: "视频", icon: Video },
  { value: "audio" as const, label: "音乐", icon: Music2 },
].map((item) => ({
  ...item,
  disabled: item.value === "video" || item.value === "audio"
    || contentOptions.value.some((option) => option.value === item.value && option.disabled),
})));
const requirementFields = [
  { key: "positioning", label: "表达定位", max: 4000 },
  { key: "audience", label: "给谁看", max: 4000 },
  { key: "domain", label: "内容领域", max: 128 },
  { key: "languageTag", label: "语言", max: 64 },
  { key: "writingPersona", label: "写作人格", max: 128 },
  { key: "writingStyle", label: "表达风格", max: 8000 },
  { key: "visualStyle", label: "视觉风格", max: 4000 },
  { key: "tone", label: "语气", max: 1000 },
  { key: "topics", label: "重点方向", max: 4000 },
  { key: "avoidTerms", label: "避免表达", max: 4000 },
  { key: "mustPreserve", label: "必须保留", max: 4000 },
  { key: "notes", label: "本次要求", max: 8000 },
] as const;
const primaryRequirementKeys = computed<ReadonlyArray<string>>(() => ["notes"]);
const primaryRequirementFields = computed(() =>
  requirementFields.filter((field) => primaryRequirementKeys.value.includes(field.key)));
const requirementListFields = new Set(["topics", "avoidTerms", "mustPreserve"]);
function requirementValue(field: (typeof requirementFields)[number]["key"]) {
  const value = store.input.requirements?.[field];
  return Array.isArray(value) ? value.join("\n") : value ?? "";
}
function requirementPlaceholder(field: (typeof requirementFields)[number]["key"]) {
  if (field === "notes") return "例如：控制在 800 字内，分 5 段，开头直接给结论";
  return "补充本次创作的限制或必须保留的内容";
}
const selectedImageSize = computed(() => {
  const { widthPx, heightPx } = store.input.requirements ?? {};
  return widthPx && heightPx ? `${widthPx}x${heightPx}` : "";
});
const platformLogoEntries = computed(() => {
  // 创作入口展示完整平台目录；账号数量只决定点击后的空状态，不把平台选择再切成分页。
  return platformEntries;
});
const selectedPlatformEntry = computed(() => findPlatformEntry(runtime.platformKey.value));
const hasAnyAccounts = computed(() => platforms.value.some((item) => item.accountCount > 0));
const platformSelectionLoading = computed(() => querying.value && !runtime.platformKey.value);
const accountSelectionLoading = computed(() => runtime.accountLoading.value
  || (querying.value && Boolean(runtime.platformKey.value)));
const accountReadLoading = computed(() => inputBusy.value === "读取账号");
const currentPlatformLabel = computed(() =>
  selectedPlatformEntry.value?.label || (runtime.platformKey.value ? runtime.platformKey.value : "未选择"));
const imageCanvasOptions = computed(() => {
  const current = selectedImageSize.value;
  const options = imageCanvases.value.map((canvas) => ({
    value: `${canvas.widthPx}x${canvas.heightPx}`,
    label: `${canvas.widthPx === canvas.heightPx ? "方形" :
      canvas.widthPx > canvas.heightPx ? "横版" : "竖版"} · ${canvas.widthPx} × ${canvas.heightPx}`,
  }));
  return current && !options.some((option) => option.value === current)
    ? [{ value: current, label: `原尺寸 ${current}（当前不可用）`, disabled: true }, ...options]
    : options;
});
const subscriptionContextChanged = computed(() => {
  const snapshot = subscriptionExpansion.snapshot.value;
  return Boolean(snapshot && (snapshot.creationMode !== store.input.creationMode ||
    (snapshot.accountId || "") !== (store.input.creationMode === "social" ? store.input.accountId || "" : "") ||
    snapshot.contentType !== store.input.contentType));
});
// 上传与选择期间也锁住宿主写动作，避免资料晚到跨越一次条件保存。
watch(inputBusy, (value) => emit("busy-change", Boolean(value)), { immediate: true, flush: "sync" });
watch(
  () => store.resetVersion,
  () => {
    link.value = "";
  },
  { flush: "sync" }
);
watch(() => store.brief?.version, (version, previous) => {
  if (version && version !== previous) inspirationOpen.value = false;
});
watch(() => store.input.creationMode, () => {
  if (!store.head) {
    step.value = 0;
    furthestStep.value = 0;
  }
}, { flush: "sync" });
watch(() => store.input.accountId, (accountId) => {
  if (!store.head && store.input.creationMode === "social" && accountId && step.value === 0) {
    const nextStep = 1;
    step.value = nextStep;
    furthestStep.value = Math.max(furthestStep.value, nextStep) as CreativeInputStep;
  }
}, { flush: "post" });
watch(() => store.input.creationMethod, (method, previous) => {
  if (!store.head && store.input.creationMode === "social" && method && method !== previous && step.value === 1)
    furthestStep.value = Math.max(furthestStep.value, 1) as CreativeInputStep;
}, { flush: "post" });
watch(
  () => [props.workspaceId, props.locked, store.resetVersion, store.input.creationMode,
    route.query["launchAccountId"]] as const,
  ([, locked, , mode, accountId]) => {
    if (!locked && mode === "social" && typeof accountId === "string" && /^[1-9]\d{0,18}$/.test(accountId))
      void runtime.prefillLaunchAccount(accountId);
  },
  { immediate: true, flush: "post" }
);
function adoptSelectedHotspot(withCandidate: boolean) {
  if (disabled.value || !selectedHotspot.value || (store.head && !canRechooseLegacyDirection.value)
      || (legacyDirectionSource.value && selectedHotspot.value.hotspotItemId !== legacyDirectionSource.value.hotspotItemId))
    return;
  const managed = hotspotManagedExpansion.snapshot.value;
  const candidate = hotspotManagedExpansion.candidate.value;
  if (withCandidate && managed && (managed.status !== "completed" || !candidate)) return;
  if (withCandidate && !managed && (!expansion.value?.sessionId || !selectedCandidateId.value)) return;
  emit("adopt-hotspot", {
    hotspotItemId: selectedHotspot.value.hotspotItemId,
    ...(withCandidate
      ? { sessionId: managed?.sessionId ?? expansion.value!.sessionId!,
          candidateId: managed ? String(candidate!.candidateId) : selectedCandidateId.value }
      : {}),
    ...(userAngle.value.trim() ? { userAngle: userAngle.value.trim() } : {}),
  });
}
function adoptSubscription(channelItemId: string) {
  if (disabled.value || (store.head && !canRechooseLegacyDirection.value)
      || (legacyDirectionSource.value && channelItemId !== legacyDirectionSource.value.channelItemId)) return;
  emit("adopt-hotspot", { channelItemId });
}
function chooseSubscription(itemId: string, title: string | null) {
  if (disabled.value || (store.head && !canRechooseLegacyDirection.value)
      || (legacyDirectionSource.value && itemId !== legacyDirectionSource.value.channelItemId)) return;
  selectedSubscription.value = { itemId, title: title || "未命名灵感" };
  subscriptionAngle.value = "";
  subscriptionRequirements.value = "";
}
function adoptSubscriptionDirection() {
  const candidate = subscriptionExpansion.candidate.value;
  const snapshot = subscriptionExpansion.snapshot.value;
  if (disabled.value || (store.head && !canRechooseLegacyDirection.value)
      || (legacyDirectionSource.value && selectedSubscription.value?.itemId !== legacyDirectionSource.value.channelItemId)
      || !candidate || snapshot?.status !== "completed") return;
  emit("adopt-hotspot", {
    sessionId: snapshot.sessionId, sessionKind: "subscription",
    candidateId: String(candidate.candidateId),
    userAngle: subscriptionAngle.value.trim(),
  });
}
function addLink() {
  if (disabled.value) return;
  try {
    const url = new URL(link.value);
    if (!["http:", "https:"].includes(url.protocol) || !url.hostname || url.username || url.password) {
      appMessage.warning("请输入不含账号密码的 HTTP 或 HTTPS 原文链接");
      return;
    }
    if (runtime.addSource({ kind: "link", url: url.href })) link.value = "";
  } catch {
    appMessage.warning("请输入完整的原文链接");
  }
}
function selectMethod(value: string) {
  runtime.changeMethod(value);
  if (value === "inspiration") runtime.openInspiration();
}
function choosePlatformLogo(entry: { key: string }) {
  const platform = platforms.value.find(
    (item) => normalizePlatformKey(item.platformKey) === normalizePlatformKey(entry.key),
  );
  void runtime.choosePlatform(platform?.platformKey ?? entry.key);
}
function openAccountPicker() {
  if (disabled.value || store.head) return;
  accountPickerOpen.value = true;
  if (!platforms.value.length && !querying.value) void runtime.loadPlatforms();
}
async function chooseAccountCard(account: typeof accounts.value[number]) {
  if (disabled.value || accountReadLoading.value || runtime.accountLoading.value) return;
  const selected = await runtime.chooseAccount(account);
  if (!selected) return;
  accountPickerOpen.value = false;
  step.value = 1;
  furthestStep.value = Math.max(furthestStep.value, 1) as CreativeInputStep;
}
function restartAccountSelection() {
  const currentPlatform = runtime.platformKey.value;
  if (currentPlatform) void runtime.choosePlatform(currentPlatform);
  step.value = 0;
  furthestStep.value = 0;
  accountPickerOpen.value = true;
}
</script>

<template>
  <div class="creative-conditions">
    <div class="sr-only" aria-label="创作条件步骤">
      <span aria-current="step">{{ stepEntries.find((entry) => entry.step === step)?.label }}</span>
    </div>
    <fieldset v-if="store.input.creationMode === 'general'" v-show="!guided || step === 0" :disabled="disabled">
      <legend>创作模式</legend>
      <AppSelect
        :value="store.input.creationMode"
        :disabled="disabled || Boolean(store.head)"
        :options="[
          { label: '通用创作', value: 'general' },
          { label: '社交媒体', value: 'social' },
        ]"
        aria-label="创作模式"
        @change="runtime.changeMode"
      />
    </fieldset>

    <section v-if="store.input.creationMode === 'social'" class="creative-input-section creative-target-section"
      aria-label="目标账号">
      <div class="creative-section-heading">
        <div>
          <span class="creative-section-kicker">目标账号</span>
          <h2>给谁创作</h2>
        </div>
        <AppButton :disabled="disabled || Boolean(store.head)" @click="openAccountPicker">
          {{ store.input.accountId ? "更换账号" : "选择账号" }}
        </AppButton>
      </div>
      <div v-if="store.input.accountId" class="creative-selected-account-summary" aria-label="已选目标账号">
        <PlatformLogo v-if="selectedPlatformEntry" :entry="selectedPlatformEntry" size="small" />
        <div>
          <span>{{ currentPlatformLabel }}</span>
          <strong>{{ selectedName || `已选账号 ${store.input.accountId}` }}</strong>
        </div>
      </div>
      <div v-else class="creative-target-empty">
        <p>先选择一个平台账号，后面会按账号能力自动准备创作形式。</p>
        <AppButton v-if="!hasAnyAccounts && !querying" type="link" :disabled="disabled"
          @click="openAccountPicker">还没有账号？去新增</AppButton>
      </div>
    </section>

    <AppModal v-model:open="accountPickerOpen" title="选择平台账号" size="xl" :footer="null">
      <div class="creative-account-picker">
        <section class="creative-account-picker-platforms" aria-label="选择平台">
          <div class="creative-section-heading">
            <div>
              <span class="creative-section-kicker">第一步</span>
              <h2>选择平台</h2>
            </div>
          </div>
          <p v-if="platformSelectionLoading" class="creative-selection-progress" role="status">正在读取平台…</p>
          <p v-if="platformError" role="status">{{ platformError }}</p>
          <PlatformGrid :entries="platformLogoEntries" :disabled="disabled || querying"
            @select="choosePlatformLogo" />
        </section>
        <section v-if="runtime.platformKey.value" class="creative-account-picker-accounts" aria-label="选择账号">
          <div class="creative-section-heading">
            <div>
              <span class="creative-section-kicker">第二步</span>
              <h2>{{ currentPlatformLabel }}账号</h2>
            </div>
          </div>
          <div v-if="accountTotal > 0 || accounts.length" class="creative-account-toolbar">
            <AppInput v-model:value="accountQuery" aria-label="搜索当前平台账号"
              placeholder="搜索当前平台账号" @keydown.enter.prevent="runtime.loadAccounts()" />
            <AppButton :disabled="disabled || querying" @click="runtime.loadAccounts()">搜索</AppButton>
          </div>
          <p v-if="accountReadLoading" class="creative-selection-progress" role="status">正在读取账号画像…</p>
          <p v-else-if="accountSelectionLoading" class="creative-selection-progress" role="status">正在读取账号…</p>
          <p v-if="accountError" role="status">{{ accountError }}</p>
          <div class="creative-account-list">
            <AccountSummaryCard
              v-for="account in accounts"
              :key="account.id"
              :account="account"
              :platform-entry="selectedPlatformEntry"
              :disabled="disabled || accountReadLoading || runtime.accountLoading.value"
              :selected="store.input.accountId === account.id"
              status-title="连接"
              :status-label="account.authStatus === 'authorized'
                ? '已授权'
                : account.catalogAvailable === false ? '平台待接入' : '发送前需核对连接'"
              @activate="chooseAccountCard(account)"
            />
          </div>
          <div v-if="!querying && !accountError && !accounts.length" class="creative-account-empty">
            <p>这个平台还没有账号。</p>
            <RouterLink to="/settings?section=accounts">去社交媒体新增账号</RouterLink>
          </div>
          <div v-if="accountTotal > CREATIVE_PAGE_SIZE" class="creative-row creative-pagination">
            <AppButton :disabled="accountPage <= 1 || querying" aria-label="上一页账号"
              @click="runtime.loadAccounts(accountPage - 1)">上一页</AppButton>
            <span>{{ accountPage }} / {{ Math.ceil(accountTotal / CREATIVE_PAGE_SIZE) }}</span>
            <AppButton :disabled="accountPage * CREATIVE_PAGE_SIZE >= accountTotal || querying"
              aria-label="下一页账号" @click="runtime.loadAccounts(accountPage + 1)">下一页</AppButton>
          </div>
        </section>
        <div v-else class="creative-account-picker-hint">选择平台后，这里会列出该平台的账号。</div>
      </div>
    </AppModal>

    <section v-if="store.input.creationMode === 'general'" v-show="!guided || step === 0"
      class="creative-input-section creative-content-type-section" aria-label="内容形式">
      <div class="creative-section-heading">
        <div>
          <span class="creative-section-kicker">内容形式</span>
          <h2>你想做什么</h2>
        </div>
      </div>
      <div class="creative-content-type-grid">
        <button v-for="option in contentTypeCards" :key="option.value" type="button"
          :disabled="disabled || Boolean(store.head) || option.disabled"
          :aria-pressed="store.input.contentType === option.value"
          @click="runtime.changeContentType(option.value)">
          <component :is="option.icon" aria-hidden="true" />
          <strong>{{ option.label }}</strong>
          <span v-if="option.disabled">暂未开放</span>
        </button>
      </div>
    </section>
    <section
      v-show="store.input.creationMode === 'social' || !guided || step === 1"
      class="creative-input-section creative-method-section"
      aria-label="创作方式">
      <div class="creative-section-heading">
        <div>
          <span class="creative-section-kicker">创作方式</span>
          <h2>从哪里开始</h2>
        </div>
      </div>
      <div v-if="store.input.entry === 'inspiration'" class="social-flow-locked-choice">
        <strong>{{ currentMethodLabel }}</strong>
      </div>
      <div v-else class="creative-method-grid">
        <button
          v-for="option in CREATIVE_METHOD_OPTIONS"
          :key="option.value"
          type="button"
          :disabled="disabled"
          :aria-pressed="store.input.creationMethod === option.value"
          @click="selectMethod(option.value)"
        >
          <strong>{{ option.label }}</strong>
          <span>{{ methodDescription(option.value) }}</span>
        </button>
      </div>
    </section>
    <section
      v-show="store.input.creationMode === 'social' || !guided
        || (store.input.creationMode === 'general' ? step === 2 : step === 1)"
      class="creative-input-section"
      aria-label="准备创作内容"
    >
      <div class="creative-section-heading">
        <div>
          <span class="creative-section-kicker">准备内容</span>
          <h2>{{ methodInputTitle }}</h2>
        </div>
      </div>
      <p v-if="!store.input.creationMethod" class="creative-selection-progress">
        先在上方选择一种创作方式，下面会显示对应的输入。
      </p>
      <AppAlert
        v-if="store.input.creationMethod && legacyDirectionSource && store.input.creationMethod === 'inspiration'"
        type="warning"
        :message="store.inputDirty
          ? '旧方向仅保留文字，未关联当时的候选。请先保存当前条件，再重新选择方向。'
          : '旧方向仍可继续使用。重新选择原灵感的方向会更新本次条件，不改变已生成内容；再次发散需确认额度。'"
      />
      <div v-if="store.input.creationMethod === 'inspiration'" class="creative-row">
        <AppButton
          :disabled="disabled || Boolean(legacyDirectionSource) && !canRechooseLegacyDirection
            || Boolean(store.head) && !canRechooseLegacyDirection"
          @click="runtime.openInspiration()"
          >{{ canRechooseLegacyDirection ? "重新选择方向" : "选择灵感" }}</AppButton
        >
      </div>
      <div v-if="store.input.creationMethod === 'replica'" class="creative-row">
        <AppInput
          v-model:value="link"
          :disabled="disabled"
          type="url"
          aria-label="原文链接"
          placeholder="原文链接"
          @keydown.enter.prevent="addLink"
        />
        <AppButton :disabled="disabled || !link.trim()" @click="addLink">添加链接</AppButton>
      </div>
      <div v-if="store.input.creationMethod" class="creative-row">
        <AppButton :icon="Upload" :disabled="disabled" @click="fileInput?.click()">
          {{ store.input.creationMethod === 'material' ? '上传资料' : '添加辅助资料' }}
        </AppButton>
        <input
          ref="fileInput"
          class="sr-only"
          type="file"
          accept=".txt,.md,.markdown,.csv,.pdf,.docx,.docm,.xlsx,.xlsm,.pptx,.pptm,.png,.jpg,.jpeg,.mp3,.wav,.ogg,.oga,.aac,.m4a,.mp4,.mov,.webm,.avi,.mkv"
          aria-label="上传创作资料"
          @change="runtime.uploadFile"
        />
      </div>
      <ul v-if="store.input.creationMethod && store.input.sources?.length" class="creative-source-list">
        <li
          v-for="(source, index) in store.input.sources"
          :key="`${source.kind}:${source.url || source.channelItemId || source.hotspotItemId || source.materialAssetId || source.materialStorageKey || index}`"
        >
          <span v-if="source.kind === 'link' && source.label">
            {{ source.label }}（自填标签） · {{ source.url }}
          </span>
          <span v-else>{{ source.label || source.url || `灵感 ${source.channelItemId || source.hotspotItemId || ""}` }}</span>
          <label v-if="source.kind === 'material' || source.kind === 'text'" class="creative-field">
            <span>资料用途</span>
            <AppSelect :options="CREATIVE_SOURCE_ROLE_OPTIONS" :value="source.role ?? ''" :disabled="disabled"
              :aria-label="`资料 ${index + 1} 用途`" @change="runtime.changeSourceRole(index, $event)" />
          </label>
          <AppTooltip title="移除来源引用">
            <AppButton
              :icon="Trash2"
              size="icon"
              :disabled="disabled"
              aria-label="移除来源引用"
              @click="runtime.removeSource(index)"
            />
          </AppTooltip>
        </li>
      </ul>
      <label v-if="store.input.creationMethod" class="creative-field">
        <span>{{ store.input.creationMethod === "independent" ? "想创作什么" : "创作方向" }}</span>
        <AppTextarea
          :value="store.input.intent"
          :disabled="disabled"
          :maxlength="8000"
          :rows="4"
          aria-label="创作意图与方向"
          @update:value="store.changeInput({ intent: $event })"
        />
      </label>
    </section>
    <section
      v-if="store.input.creationMode === 'social'"
      v-show="store.input.creationMode === 'social' || !guided || step === 3"
      class="creative-input-section"
      aria-label="内容形式"
    >
      <div class="creative-section-heading">
        <div>
          <span class="creative-section-kicker">内容形式</span>
          <h2>你想做什么</h2>
        </div>
      </div>
      <div class="creative-content-type-grid">
        <button v-for="option in contentTypeCards" :key="option.value" type="button"
          :disabled="disabled || Boolean(store.head) || option.disabled"
          :aria-pressed="store.input.contentType === option.value"
          @click="runtime.changeContentType(option.value)">
          <component :is="option.icon" aria-hidden="true" />
          <strong>{{ option.label }}</strong>
          <span v-if="option.disabled">暂未开放</span>
        </button>
      </div>
      <AppAlert
        v-for="reason in capability?.directoryBlockers ?? []"
        :key="reason.code"
        type="warning"
        :message="reason.message"
      />
    </section>
    <section
      v-show="store.input.creationMode === 'social' || !guided || step === requirementsStep"
      class="creative-input-section"
      aria-label="本次要求"
    >
      <div v-if="store.input.creationMode === 'social'" class="creative-section-heading">
        <div>
          <span class="creative-section-kicker">本次要求</span>
          <h2>补充这次创作</h2>
        </div>
      </div>
      <h2 v-else>本次要求</h2>
      <label v-if="store.input.contentType === 'image'" class="creative-field">
        <span>图片画幅</span>
        <AppSelect
          :value="selectedImageSize"
          :options="imageCanvasOptions"
          :disabled="disabled || imageCanvasLoading || !imageCanvases.length"
          :placeholder="store.input.creationMode === 'social' && !store.input.sceneKey
            ? '先选择平台场景' : '选择可用画幅'"
          aria-label="图片画幅"
          @change="runtime.chooseImageCanvas"
        />
      </label>
      <div v-if="store.input.contentType === 'image'" class="creative-row">
        <p v-if="imageCanvasLoading" role="status">正在读取可用画幅</p>
        <p v-else-if="imageCanvasError" role="status">{{ imageCanvasError }}</p>
        <p v-else-if="selectedImageSize && !imageCanvases.some(
          (canvas) => `${canvas.widthPx}x${canvas.heightPx}` === selectedImageSize
        )" role="status">原尺寸与当前模型或场景不匹配，请重新选择</p>
        <AppTooltip title="重新读取当前模型与场景支持的画幅">
          <AppButton :icon="RefreshCw" size="icon"
            :disabled="disabled || imageCanvasLoading || store.input.creationMode === 'social' && !store.input.sceneKey"
            aria-label="刷新图片画幅" @click="runtime.refreshImageCanvases()" />
        </AppTooltip>
      </div>
      <div class="creative-primary-requirements">
        <label v-for="field in primaryRequirementFields" :key="field.key" class="creative-field">
          <span>{{ field.label }}</span>
          <AppTextarea
            :value="requirementValue(field.key)"
            :disabled="disabled"
            :rows="field.key === 'notes' ? 4 : 2"
            :maxlength="field.max"
            :aria-label="field.label"
            :placeholder="store.input.requirements?.[field.key] == null ? requirementPlaceholder(field.key) : ''"
            @update:value="requirementListFields.has(field.key)
              ? runtime.changeRequirementList(field.key as 'topics' | 'avoidTerms' | 'mustPreserve', $event)
              : runtime.changeRequirement(field.key, $event)"
          />
          <AppButton
            v-if="store.input.requirements?.[field.key] != null"
            type="link"
            :disabled="disabled"
            @click="runtime.changeRequirement(field.key, null)"
            >恢复默认</AppButton
          >
        </label>
      </div>
    </section>
    <div v-if="guided && store.input.creationMode === 'social'" class="creative-input-step-actions">
      <span v-if="socialIssue" class="sr-only" role="status">{{ socialIssue }}</span>
      <AppButton
        class="creative-primary-action"
        type="primary"
        :disabled="disabled || Boolean(socialIssue)"
        @click="emit('finish')"
      >进入编辑器</AppButton>
    </div>
    <div v-else-if="guided" class="creative-input-step-actions">
      <AppButton v-if="step > 0" :disabled="disabled"
        @click="previousStep">上一步</AppButton>
      <span v-if="stepIssue" class="sr-only" role="status">{{ stepIssue }}</span>
      <AppButton v-if="step < finalStep" class="creative-primary-action" type="primary"
        :disabled="disabled || Boolean(stepIssue)"
        @click="nextStep">下一步</AppButton>
      <AppButton v-else class="creative-primary-action" type="primary"
        :disabled="disabled || Boolean(stepIssue)"
        @click="emit('finish')">进入编辑器</AppButton>
    </div>
    <AppModal v-model:open="inspirationOpen" title="选择灵感" size="lg" :footer="null">
      <div class="creative-conditions">
        <p v-if="launchHotspotLoading" role="status">正在核对原热点</p>
        <p v-else-if="launchHotspotError" role="status">{{ launchHotspotError }}</p>
        <div v-if="!legacyDirectionSource || legacyDirectionSource.hotspotItemId && legacyDirectionSource.channelItemId"
          class="creative-row" role="group" aria-label="灵感来源">
          <AppButton
            :type="inspirationTab === 'subscription' ? 'primary' : 'default'"
            :disabled="querying || Boolean(legacyDirectionSource && !legacyDirectionSource.channelItemId)"
            @click="runtime.chooseInspirationTab('subscription')"
          >订阅</AppButton>
          <AppButton
            :type="inspirationTab === 'hotspot' ? 'primary' : 'default'"
            :disabled="querying || Boolean(legacyDirectionSource && !legacyDirectionSource.hotspotItemId)"
            @click="runtime.chooseInspirationTab('hotspot')"
          >热点</AppButton>
        </div>
        <template v-if="!legacyDirectionSource && inspirationTab === 'subscription' && store.input.accountId && suggestions.length">
          <h3>与当前账号相关</h3>
          <ul class="creative-choice-list">
            <li v-for="item in suggestions" :key="`suggested:${item.itemId}`">
              <button type="button" :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
                @click="adoptSubscription(item.itemId)">
                <strong>{{ item.title }}</strong>
                <span>{{ item.channelName }} · {{ item.reason }}</span>
              </button>
              <AppButton :icon="Sparkles" :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
                @click="chooseSubscription(item.itemId, item.title)">看看创作方向</AppButton>
            </li>
          </ul>
        </template>
        <p v-if="!legacyDirectionSource && inspirationTab === 'subscription' && suggestionError"
          role="status">{{ suggestionError }}</p>
        <template v-if="!legacyDirectionSource && inspirationTab === 'hotspot' && store.input.accountId && hotspotSuggestions.length">
          <h3>与当前账号相关的热点</h3>
          <ul class="creative-choice-list">
            <li v-for="item in hotspotSuggestions" :key="`suggested-hotspot:${item.hotspotItemId}`">
              <button type="button" :disabled="disabled"
                :aria-pressed="selectedHotspot?.hotspotItemId === item.hotspotItemId"
                @click="runtime.chooseHotspot(item)">
                <strong>{{ item.title }}</strong>
                <span>{{ item.source }} · {{ item.reason }}</span>
              </button>
            </li>
          </ul>
        </template>
        <p v-if="!legacyDirectionSource && inspirationTab === 'hotspot' && hotspotSuggestionError"
          role="status">{{ hotspotSuggestionError }}</p>
        <div v-if="!legacyDirectionSource" class="creative-row">
          <AppInput
            v-model:value="inspirationQuery"
            aria-label="搜索灵感"
            placeholder="搜索灵感"
            @keydown.enter.prevent="runtime.searchInspiration()"
          />
          <AppButton :icon="Search" :disabled="querying" @click="runtime.searchInspiration()">查找</AppButton>
        </div>
        <ul v-if="!legacyDirectionSource && inspirationTab === 'subscription'" class="creative-choice-list">
          <li v-for="item in inspiration.items" :key="item.itemId">
            <button
              type="button"
              :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSubscription(item.itemId)"
            >
              <strong>{{ item.title }}</strong
              ><span>{{ item.channelName }} · {{ item.inspirationType }}</span>
            </button>
            <AppButton :icon="Sparkles" :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="chooseSubscription(item.itemId, item.title)">看看创作方向</AppButton>
          </li>
        </ul>
        <ul v-else-if="!legacyDirectionSource" class="creative-choice-list">
          <li v-for="item in hotspots.items" :key="item.hotspotItemId">
            <button
              type="button"
              :disabled="disabled"
              :aria-pressed="selectedHotspot?.hotspotItemId === item.hotspotItemId"
              @click="runtime.chooseHotspot(item)"
            >
              <strong>{{ item.title }}</strong><span>{{ item.source }}</span>
            </button>
          </li>
        </ul>
        <section v-if="inspirationTab === 'subscription' && selectedSubscription" class="creative-input-section">
          <h3>{{ selectedSubscription.title }}</h3>
          <label class="grid gap-2">
            <span>方向要求（可选）</span>
            <AppTextarea v-model:value="subscriptionRequirements" :maxlength="2000" :rows="2"
              :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection" />
          </label>
          <p v-if="subscriptionContextChanged" role="status">
            本轮方向来自切换前的账号或内容形式；可继续采用，创作条件会按当前选择重新核对。
          </p>
          <SubscriptionExpansionPanel :runtime="subscriptionExpansion"
            :locked="disabled || Boolean(store.head) && !canRechooseLegacyDirection" />
          <template v-if="subscriptionExpansion.candidate.value">
            <AppTextarea v-model:value="subscriptionAngle" :maxlength="4000"
              :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection" aria-label="调整订阅创作方向" />
            <AppButton :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSubscriptionDirection">
              采用所选方向
            </AppButton>
          </template>
        </section>
        <section v-if="inspirationTab === 'hotspot' && selectedHotspot" class="creative-input-section">
          <h3>{{ selectedHotspot.title }}</h3>
          <p v-if="expansionContextChanged" role="status">
            本轮方向来自切换前的账号或内容形式；可继续采用，创作条件会按当前选择重新核对。
          </p>
          <div v-if="!legacyDirectionSource && launchHotspotAngle && !hotspotManagedExpansion.requestId.value && !selectedCandidateId">
            <p>旧链接中的方向由用户核对后采用，不代表系统已采用过发散候选。</p>
            <AppTextarea v-model:value="userAngle" :maxlength="4000"
              aria-label="旧链接创作方向" placeholder="核对并调整这个方向" />
          </div>
          <div v-if="!legacyDirectionSource" class="creative-row">
            <AppButton :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSelectedHotspot(false)">{{ launchHotspotAngle && userAngle.trim() ? "采用这个方向" : "直接采用热点" }}</AppButton>
          </div>
          <SubscriptionExpansionPanel :runtime="hotspotManagedExpansion"
            :locked="disabled || Boolean(store.head) && !canRechooseLegacyDirection" />
          <template v-if="hotspotManagedExpansion.snapshot.value?.status === 'completed' && hotspotManagedExpansion.candidate.value">
            <AppTextarea v-model:value="userAngle" :maxlength="4000"
              aria-label="调整创作方向" placeholder="可选：用自己的话调整这个方向" />
            <AppButton :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSelectedHotspot(true)">
              采用所选方向
            </AppButton>
          </template>
          <p v-if="!hotspotManagedExpansion.requestId.value && expansion?.sessionId && !expansion.items.length && !expansionError" role="status">
            {{ expansion.generationStatus === 'completed' ? '本轮没有可用方向' : '方向生成中，请稍候' }}
          </p>
          <p v-if="!hotspotManagedExpansion.requestId.value && expansionError" role="status">{{ expansionError }}</p>
          <AppButton v-if="!hotspotManagedExpansion.requestId.value && expansion?.sessionId && expansionError" :icon="RefreshCw"
            :disabled="disabled || expansionBusy" @click="runtime.refreshExpansion()">刷新本轮方向</AppButton>
          <ul v-if="!hotspotManagedExpansion.requestId.value && expansion?.items.length" class="creative-choice-list">
            <li v-for="candidate in expansion.items" :key="String(candidate.sessionItemId)">
              <button type="button" :disabled="disabled"
                :aria-pressed="selectedCandidateId === String(candidate.sessionItemId)"
                @click="selectedCandidateId = String(candidate.sessionItemId); userAngle = ''">
                <strong>{{ candidate.topicTitle || '创作方向' }}</strong>
                <span>{{ candidate.coreViewpoint || candidate.targetAudience }}</span>
              </button>
            </li>
          </ul>
          <template v-if="!hotspotManagedExpansion.requestId.value && selectedCandidateId">
            <AppTextarea v-model:value="userAngle" :maxlength="4000"
              aria-label="调整创作方向" placeholder="可选：用自己的话调整这个方向" />
            <AppButton :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSelectedHotspot(true)">
              采用所选方向
            </AppButton>
          </template>
        </section>
        <p v-if="!legacyDirectionSource && !querying && inspirationTab === 'subscription' && !inspiration.items.length">
          暂无匹配的订阅灵感</p>
        <p v-if="!legacyDirectionSource && !querying && inspirationTab === 'hotspot' && !hotspots.items.length">
          暂无匹配的热点</p>
        <AppButton v-if="!legacyDirectionSource && inspirationTab === 'subscription'"
          :disabled="querying || !inspiration.hasMore"
          @click="runtime.loadInspiration(true)">下一页</AppButton>
        <AppButton v-else-if="!legacyDirectionSource" :disabled="querying || !hotspots.hasMore"
          @click="runtime.loadHotspots(true)">下一页</AppButton>
      </div>
    </AppModal>
  </div>
</template>
