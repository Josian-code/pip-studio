<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import {
  Search,
  Upload,
  Trash2,
  RefreshCw,
  Sparkles,
  HelpCircle,
  FileText,
  Image as ImageIcon,
  Video,
  Music2,
} from "lucide-vue-next";
import {
  findPlatformEntry,
  platformPickerEntries,
  PlatformGrid,
} from "@/entities/platform";
import { contentDefaultSource, effectiveContentDefaults, AccountSummaryCard } from "@/features/account";
import { SubscriptionExpansionPanel } from "@/features/inspiration";
import type { CreationHotspotItem } from "@/features/inspiration";
import { AppAlert, AppButton, AppInput, AppInputNumber, AppModal, AppSelect, AppTextarea, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { useCreativeInputRuntime } from "../model/useCreativeInputRuntime";
import { readCreationLaunchPreset } from "../model/creation-launch";
import { creativeImageControlDefaults } from "../model/creative-control-defaults";
import { CREATIVE_SOURCE_ROLE_OPTIONS } from "../model/creative-source-roles";
import { creativeInputStepIssue, creativeSpecificationIssue, type CreativeInputNavigationResult,
  type CreativeInputPanelNavigation, type CreativeInputStep } from "../model/creative-input-steps";
import {
  CREATIVE_CONTENT_OPTIONS,
  CREATIVE_METHOD_OPTIONS,
  CREATIVE_PAGE_SIZE,
  creativeContentTypes,
  creativeSceneSelectable,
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
  accountError,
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
const contentDisabled = computed(() => disabled.value
  || (store.input.creationMode === "social" && !store.input.accountId));
const guided = computed(() => !store.head);
const step = ref<CreativeInputStep>(0);
const furthestStep = ref<CreativeInputStep>(0);
const accountSelectingId = ref<string | null>(null);
const accountSelectError = ref("");
const generalContentTypeChosen = ref(Boolean(readCreationLaunchPreset(route.query)?.contentType));
function socialStepIssue(value: CreativeInputStep): string {
  if (store.input.creationMode !== "social") return "";
  if (value === 0) return store.input.accountId ? "" : "请选择一个账号";
  if (value === 1) {
    if (store.input.contentType !== "article" && store.input.contentType !== "image") return "请选择内容形式";
    return store.input.creationMethod ? "" : "请选择创作方式";
  }
  if (value === 2) {
    if (store.input.contentType !== "article" && store.input.contentType !== "image") return "请选择内容形式";
    if (!store.input.creationMethod) return "请选择创作方式";
    return creativeInputStepIssue(store.input, 2) || creativeSpecificationIssue(store.input);
  }
  return "";
}
function stepIssueFor(value: CreativeInputStep): string {
  return store.input.creationMode === "social" ? socialStepIssue(value) : creativeInputStepIssue(store.input, value);
}
const socialIssue = computed(() => {
  if (store.input.creationMode !== "social") return "";
  for (const currentStep of [0, 1, 2] as CreativeInputStep[]) {
    const issue = socialStepIssue(currentStep);
    if (issue) return issue;
  }
  return "";
});
const inputIssue = computed(() => {
  if (store.input.creationMode === "social") return socialIssue.value;
  for (const currentStep of [0, 1, 2, 3] as CreativeInputStep[]) {
    const issue = creativeInputStepIssue(store.input, currentStep);
    if (issue) return issue;
  }
  return "";
});
const currentStepIssue = computed(() => store.input.creationMode === "social"
  ? socialStepIssue(step.value)
  : inputIssue.value);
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
    { step: 1 as CreativeInputStep, label: "形式与方式" },
    { step: 2 as CreativeInputStep, label: "来源与要求" },
  ];
});
const finalStep = computed<CreativeInputStep>(() =>
  store.input.creationMode === "social" ? 2 : 3,
);
const currentMethodLabel = computed(() =>
  CREATIVE_METHOD_OPTIONS.find((option) => option.value === store.input.creationMethod)?.label || "未选择");
const methodInputTitle = computed(() => ({
  inspiration: "选择一条灵感",
  replica: "提供原文链接",
  material: "上传创作资料",
  independent: "描述你的想法",
} as Record<string, string>)[store.input.creationMethod ?? ""] || "准备创作内容");
const methodIntentLabel = computed(() => ({
  replica: "我的主题和切入点",
  material: "希望生成什么",
  independent: "想创作什么",
} as Record<string, string>)[store.input.creationMethod ?? ""] || "本次创作说明");
const methodIntentPlaceholder = computed(() => ({
  replica: "例如：借鉴原文的结构，但改写成面向新手的实用版本",
  material: "例如：提炼资料中的 3 个关键观点，写成一篇易读的文章",
  independent: "例如：我想讲讲退休后学画画的经历，做给同龄人看",
} as Record<string, string>)[store.input.creationMethod ?? ""] || "补充本次创作的方向");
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
  if (value && !store.head && stepEntries.value.every((entry) => !stepIssueFor(entry.step))) {
    step.value = finalStep.value;
    furthestStep.value = finalStep.value;
  }
}, { immediate: true, flush: "sync" });
function canVisitStep(value: CreativeInputStep) {
  const index = stepEntries.value.findIndex((entry) => entry.step === value);
  if (index < 0 || value > furthestStep.value) return false;
  return stepEntries.value
    .slice(0, index)
    .every((entry) => !stepIssueFor(entry.step));
}
function goToStep(value: CreativeInputStep) {
  if (disabled.value || !canVisitStep(value)) return;
  step.value = value;
}
function firstIssue(through: CreativeInputStep): CreativeInputNavigationResult | null {
  for (const entry of stepEntries.value) {
    if (entry.step > through) break;
    const reason = stepIssueFor(entry.step);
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
  if (store.input.creationMode === "social") {
    const currentIssue = socialStepIssue(step.value);
    if (currentIssue) return { kind: "invalid", step: step.value, reason: currentIssue };
    const index = stepEntries.value.findIndex((entry) => entry.step === step.value);
    const next = stepEntries.value[index + 1]?.step;
    if (next !== undefined) {
      furthestStep.value = Math.max(furthestStep.value, next) as CreativeInputStep;
      step.value = next;
      return { kind: "advanced", step: next };
    }
    return { kind: "ready" };
  }
  const invalid = firstIssue(finalStep.value);
  if (invalid) return invalid;
  return { kind: "ready" };
}
function previousStep() {
  const index = stepEntries.value.findIndex((entry) => entry.step === step.value);
  if (index > 0) goToStep(stepEntries.value[index - 1]!.step);
}
function revealInputStep(value?: CreativeInputStep): CreativeInputNavigationResult {
  if (disabled.value) return { kind: "blocked" };
  if (!guided.value) return { kind: "ready" };
  const requested = store.input.creationMode === "social" && value !== undefined && value >= 3 ? 2 : value;
  const invalid = firstIssue(requested ?? finalStep.value);
  if (invalid) return invalid;
  if (value === undefined) return { kind: "ready" };
  const target = requested as CreativeInputStep;
  if (target === 1 || target === 2) {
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
  { value: "audio" as const, label: "音频", icon: Music2 },
].map((item) => ({
  ...item,
  disabled: item.value === "video" || item.value === "audio"
    || contentOptions.value.some((option) => option.value === item.value && option.disabled),
})));
const sceneOptions = computed(() => capability.value?.records
  .filter((scene) => scene.contentType === store.input.contentType && creativeSceneSelectable(scene, capability.value))
  .map((scene) => ({
    key: scene.sceneKey,
    label: scene.name || (scene.contentType === "article" ? "公众号图文" : "贴图号"),
  })) ?? []);
const requirementFields = [
  { key: "positioning", label: "表达定位", max: 4000 },
  { key: "audience", label: "给谁看", max: 4000 },
  { key: "domain", label: "内容领域", max: 128 },
  { key: "languageTag", label: "语言", max: 64 },
  { key: "writingPersona", label: "表达角色", max: 128 },
  { key: "writingStyle", label: "表达手法", max: 8000 },
  { key: "visualStyle", label: "视觉风格", max: 4000 },
  { key: "tone", label: "语气", max: 1000 },
  { key: "topics", label: "主题关键词", max: 4000 },
  { key: "avoidTerms", label: "禁用词与表达", max: 4000 },
  { key: "mustPreserve", label: "必须保留的信息", max: 4000 },
  { key: "notes", label: "本次要求", max: 8000 },
] as const;
function requirementValue(field: (typeof requirementFields)[number]["key"]) {
  const value = store.input.requirements?.[field];
  return Array.isArray(value) ? value.join("\n") : value ?? "";
}
const creationDefaults = computed(() => effectiveContentDefaults(store.profile));
function defaultSource(module: "article" | "image", field: string) {
  return contentDefaultSource(store.profile, module, field) === "platform" ? "平台建议" : "账号默认";
}
const imageControlDefaults = computed(() =>
  creativeImageControlDefaults(store.profile, store.input.requirements, imageCanvases.value));
const lengthPreset = ref("");
const paragraphPreset = ref("");
const customRequirement = ref("");
const targetWords = computed(() => store.input.requirements?.targetWords ?? creationDefaults.value.article?.targetWords
  ?? (Number(lengthPreset.value.match(/\d+/u)?.[0]) || null));
const paragraphCount = computed(() => store.input.requirements?.paragraphCount ?? creationDefaults.value.article?.paragraphCount
  ?? (Number(paragraphPreset.value.match(/\d+/u)?.[0]) || null));
function syncStructuredRequirements() {
  const directives = [lengthPreset.value && `字数：${lengthPreset.value}`, paragraphPreset.value && `段落：${paragraphPreset.value}`];
  const directiveText = directives
    .filter(Boolean)
    .join("；");
  runtime.changeRequirement("notes", [directiveText && `创作设置：${directiveText}`, customRequirement.value.trim()]
    .filter(Boolean).join("\n") || null);
}
function changeImageCount(value: unknown) {
  if (contentDisabled.value) return;
  if (value == null) { store.changeInput({ requirements: { ...store.input.requirements, imageCount: null } }); return; }
  const imageCount = Number(value);
  if (!Number.isFinite(imageCount)) return;
  store.changeInput({ requirements: { ...store.input.requirements, imageCount } });
}
function changeArticleNumber(field: "targetWords" | "paragraphCount", value: number | null) {
  if (contentDisabled.value) return;
  if (field === "targetWords") lengthPreset.value = "";
  else paragraphPreset.value = "";
  store.changeInput({ requirements: { ...store.input.requirements, [field]: value } });
  syncStructuredRequirements();
}
function restoreStructuredRequirements() {
  const notes = String(store.input.requirements?.notes ?? "");
  const settings = notes.match(/^创作设置：([^\n]*)/u)?.[1] ?? "";
  lengthPreset.value = settings.match(/字数：([^；]+)/u)?.[1] ?? "";
  paragraphPreset.value = settings.match(/段落：([^；]+)/u)?.[1] ?? "";
  customRequirement.value = notes.replace(/^创作设置：[^\n]*\n?/u, "").trim();
}
const selectedImageSize = computed(() => imageControlDefaults.value.selectedSize);
const specificationIssue = computed(() => creativeSpecificationIssue(store.input));
const platformLogoEntries = computed(() => {
  // 创作入口展示完整平台目录；账号数量只决定点击后的空状态，不把平台选择再切成分页。
  return platformPickerEntries;
});
const selectedPlatformEntry = computed(() => findPlatformEntry(runtime.platformKey.value));
const accountSelectionLoading = computed(() => runtime.accountLoading.value
  || (querying.value && Boolean(runtime.platformKey.value)));
const accountReadLoading = computed(() => inputBusy.value === "读取账号");
const accountProfile = computed(() => store.profile?.profile ?? null);
const accountProfileTopics = computed(() => accountProfile.value?.topics ?? []);
const hasAccountProfile = computed(() => Boolean(accountProfile.value && [
  accountProfile.value.positioning,
  accountProfile.value.domain,
  accountProfile.value.audience,
  accountProfile.value.writingPersona,
  accountProfile.value.writingStyle,
  accountProfile.value.constraints.tone,
  ...accountProfileTopics.value,
].some((value) => String(value || "").trim())));
const currentPlatformLabel = computed(() =>
  selectedPlatformEntry.value?.label || (runtime.platformKey.value ? runtime.platformKey.value : "未选择"));
const imageCanvasOptions = computed(() => {
  const current = selectedImageSize.value;
  const sourceLabel = imageControlDefaults.value.canvasSource === "platform" ? "平台建议" : "账号默认";
  const options = imageCanvases.value.map((canvas) => ({
    value: `${canvas.widthPx}x${canvas.heightPx}`,
    label: `${!imageControlDefaults.value.explicitSize && current === `${canvas.widthPx}x${canvas.heightPx}` ? `${sourceLabel} · ` : ""}${canvas.widthPx === canvas.heightPx ? "方形" :
      canvas.widthPx > canvas.heightPx ? "横版" : "竖版"} · ${canvas.widthPx} × ${canvas.heightPx}`,
  }));
  if (imageControlDefaults.value.hasCanvasDefault) options.unshift({
    value: "", label: `使用${sourceLabel} · ${imageControlDefaults.value.inheritedLabel}`,
  });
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
    generalContentTypeChosen.value = Boolean(readCreationLaunchPreset(route.query)?.contentType);
    lengthPreset.value = "";
    paragraphPreset.value = "";
    customRequirement.value = "";
  },
  { flush: "sync" }
);
watch(() => store.input.requirements?.notes, restoreStructuredRequirements, { immediate: true });
watch(() => store.brief?.version, (version, previous) => {
  if (version && version !== previous) inspirationOpen.value = false;
});
watch(() => store.input.creationMode, () => {
  if (!store.head) {
    step.value = 0;
    furthestStep.value = 0;
    if (store.input.creationMode === "general" && !readCreationLaunchPreset(route.query)?.contentType)
      generalContentTypeChosen.value = false;
  }
}, { flush: "sync" });
watch(() => store.input.contentType, (contentType) => {
  if (!store.head && store.input.creationMode === "general" && contentType) {
    generalContentTypeChosen.value = true;
  }
}, { immediate: true, flush: "sync" });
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
function chooseSocialHotspot(item: CreationHotspotItem) {
  if (disabled.value || store.input.creationMode !== "social") return;
  runtime.chooseHotspot(item);
  // 社交创作中热点本身就是来源，选中后直接回到条件页。
  emit("adopt-hotspot", { hotspotItemId: item.hotspotItemId });
  inspirationOpen.value = false;
}
function chooseSocialSubscription(item: { itemId: string }) {
  if (disabled.value || store.input.creationMode !== "social") return;
  emit("adopt-hotspot", { channelItemId: item.itemId });
  inspirationOpen.value = false;
}
function chooseContentType(value: string) {
  if (store.input.creationMode === "general") generalContentTypeChosen.value = true;
  runtime.changeContentType(value);
}
function chooseTargetPlatform(entry: { key: string }) {
  accountSelectError.value = "";
  void runtime.choosePlatform(entry.key);
}
async function chooseAccountCard(account: typeof accounts.value[number]) {
  if (disabled.value || accountSelectingId.value) return;
  accountSelectingId.value = account.id;
  accountSelectError.value = "";
  const selected = await runtime.chooseAccount(account);
  accountSelectingId.value = null;
  if (!selected) {
    accountSelectError.value = "账号读取失败，请重试";
    return;
  }
  step.value = 0;
  furthestStep.value = Math.max(furthestStep.value, 1) as CreativeInputStep;
}
function finishInput() {
  if (advanceGuidedInput().kind === "ready") emit("finish");
}
</script>

<template>
  <div class="creative-conditions">
    <div v-if="store.input.creationMode === 'social'" class="creative-step-heading" aria-live="polite">
      <span>第 {{ step + 1 }} 步 / 3</span>
      <strong>{{ stepEntries.find((entry) => entry.step === step)?.label }}</strong>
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

    <section v-if="store.input.creationMode === 'social' && step === 0"
      class="creative-input-section creative-target-section"
      aria-label="目标账号">
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2>给谁创作</h2>
          <AppTooltip title="先选平台，再选该平台账号。账号画像会自动带入后面的创作匹配。">
            <HelpCircle aria-hidden="true" />
          </AppTooltip>
        </div>
      </div>
      <PlatformGrid
        :entries="platformLogoEntries"
        :disabled="disabled || Boolean(store.head)"
        @select="chooseTargetPlatform"
      />
      <section v-if="runtime.platformKey.value" class="creative-inline-account-selection" aria-label="选择账号">
        <div class="creative-section-heading">
          <div class="creative-title-with-help">
            <h3>{{ currentPlatformLabel }}账号</h3>
            <AppTooltip title="点击账号卡片完成选择；下一步会进入内容形式和创作方式。">
              <HelpCircle aria-hidden="true" />
            </AppTooltip>
          </div>
          <AppButton type="link" :disabled="disabled || querying" @click="runtime.choosePlatform('')">更换平台</AppButton>
        </div>
        <div v-if="accountTotal > 0 || querying || accountQuery" class="creative-account-toolbar">
          <AppInput v-model:value="accountQuery" aria-label="搜索当前平台账号"
            placeholder="搜索当前平台账号" @keydown.enter.prevent="runtime.loadAccounts()" />
          <AppButton :disabled="disabled || querying" @click="runtime.loadAccounts()">搜索</AppButton>
        </div>
        <p v-if="accountReadLoading" class="creative-selection-progress" role="status">正在读取账号画像…</p>
        <p v-else-if="accountSelectionLoading" class="creative-selection-progress" role="status">正在读取账号…</p>
        <p v-if="accountError" role="status">{{ accountError }}</p>
        <p v-if="accountSelectError" class="creative-account-select-error" role="alert">{{ accountSelectError }}</p>
        <div class="creative-account-list">
          <AccountSummaryCard
            v-for="account in accounts"
            :key="account.id"
            :account="account"
            :platform-entry="selectedPlatformEntry"
            :disabled="disabled || accountSelectingId === account.id"
            :selected="store.input.accountId === account.id || accountSelectingId === account.id"
            status-title="连接"
            :status-label="accountSelectingId === account.id ? '正在读取画像…' : account.authStatus === 'authorized'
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
      <section v-if="store.input.accountId" class="creative-account-profile" aria-label="账号画像">
        <div class="creative-account-profile-heading">
          <div class="creative-title-with-help">
            <h3>账号画像</h3>
            <AppTooltip title="用于匹配创作方式、热点和默认表达风格。">
              <HelpCircle aria-hidden="true" />
            </AppTooltip>
          </div>
          <RouterLink :to="`/settings?section=accounts&accountId=${store.input.accountId}`">编辑画像</RouterLink>
        </div>
        <div v-if="hasAccountProfile" class="creative-account-profile-grid">
          <div v-if="accountProfile?.positioning"><span>定位</span><strong>{{ accountProfile.positioning }}</strong></div>
          <div v-if="accountProfile?.domain"><span>领域</span><strong>{{ accountProfile.domain }}</strong></div>
          <div v-if="accountProfile?.audience"><span>受众</span><strong>{{ accountProfile.audience }}</strong></div>
          <div v-if="accountProfile?.writingPersona"><span>表达角色</span><strong>{{ accountProfile.writingPersona }}</strong></div>
          <div v-if="accountProfile?.writingStyle"><span>表达手法</span><strong>{{ accountProfile.writingStyle }}</strong></div>
          <div v-if="accountProfile?.constraints.tone"><span>语气</span><strong>{{ accountProfile.constraints.tone }}</strong></div>
          <div v-if="accountProfileTopics.length" class="is-wide"><span>主题关键词</span><strong>{{ accountProfileTopics.join("、") }}</strong></div>
          <div v-if="accountProfile?.constraints.avoidTerms.length" class="is-wide"><span>禁用词与表达</span><strong>{{ accountProfile.constraints.avoidTerms.join("、") }}</strong></div>
        </div>
        <p v-else class="creative-account-profile-empty">还没有完整画像，建议先补充定位、受众和表达风格。</p>
      </section>
    </section>

    <section v-if="store.input.creationMode === 'general'"
      class="creative-input-section creative-content-type-section" aria-label="内容形式">
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2>内容形式</h2>
          <AppTooltip title="先确定最终要做的成品类型，后面的要求会按形式变化。">
            <HelpCircle aria-hidden="true" />
          </AppTooltip>
        </div>
      </div>
      <div v-if="!generalContentTypeChosen" class="creative-content-type-grid">
        <button v-for="option in contentTypeCards" :key="option.value" type="button"
          :disabled="disabled || Boolean(store.head) || option.disabled"
          :aria-pressed="store.input.contentType === option.value"
          @click="chooseContentType(option.value)">
          <component :is="option.icon" aria-hidden="true" />
          <strong>{{ option.label }}</strong>
          <span v-if="option.disabled">暂未开放</span>
        </button>
      </div>
      <div v-else class="creative-form-selection-summary">
        <component :is="contentTypeCards.find((item) => item.value === store.input.contentType)?.icon || FileText"
          aria-hidden="true" />
        <strong>{{ contentTypeCards.find((item) => item.value === store.input.contentType)?.label || "图文" }}</strong>
        <AppButton type="link" :disabled="disabled || Boolean(store.head)" @click="generalContentTypeChosen = false">
          更换形式
        </AppButton>
      </div>
    </section>
    <section
      v-if="store.input.creationMode === 'social' && step === 1"
      class="creative-input-section creative-content-type-section"
      aria-label="内容形式"
    >
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2>内容形式</h2>
          <AppTooltip title="先确定要生成图文还是图片，再选择创作方式。">
            <HelpCircle aria-hidden="true" />
          </AppTooltip>
        </div>
      </div>
      <div class="creative-content-type-grid">
        <button v-for="option in contentTypeCards" :key="option.value" type="button"
          :disabled="contentDisabled || Boolean(store.head) || option.disabled"
          :aria-pressed="store.input.contentType === option.value"
          @click="chooseContentType(option.value)">
          <component :is="option.icon" aria-hidden="true" />
          <strong>{{ option.label }}</strong>
          <span v-if="option.disabled">暂未开放</span>
        </button>
      </div>
      <label v-if="sceneOptions.length" class="creative-field creative-scene-field">
        <span>发布规格参考（可选）</span>
        <AppSelect
          :value="store.input.sceneKey ?? ''"
          :options="[{ value: '', label: '按账号画像创作' }, ...sceneOptions.map((item) => ({ value: item.key, label: item.label }))]"
          :disabled="contentDisabled || Boolean(store.head)"
          aria-label="发布规格参考"
          @change="runtime.chooseScene"
        />
      </label>
      <AppAlert
        v-for="reason in capability?.directoryBlockers ?? []"
        :key="reason.code"
        type="warning"
        :message="reason.message"
      />
    </section>
    <section
      v-if="(store.input.creationMode === 'social' && step === 1)
        || store.input.creationMode === 'general' && generalContentTypeChosen"
      class="creative-input-section creative-method-section"
      aria-label="创作方式">
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2>创作方式</h2>
          <AppTooltip title="四种方式只决定你从哪里开始，下面的要求会随方式变化。">
            <HelpCircle aria-hidden="true" />
          </AppTooltip>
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
          :disabled="contentDisabled"
          :aria-pressed="store.input.creationMethod === option.value"
          @click="selectMethod(option.value)"
        >
          <strong>{{ option.label }}</strong>
          <span>{{ methodDescription(option.value) }}</span>
        </button>
      </div>
    </section>
    <section
      v-if="(store.input.creationMode === 'social' && step === 2)
        || store.input.creationMode === 'general' && generalContentTypeChosen"
      class="creative-input-section"
      aria-label="准备创作内容"
    >
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2>{{ store.input.creationMethod === 'inspiration' ? '选择灵感' : methodInputTitle }}</h2>
          <AppTooltip title="这里填写本次创作的来源或方向，不会改变账号长期画像。">
            <HelpCircle aria-hidden="true" />
          </AppTooltip>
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
          :disabled="contentDisabled || Boolean(legacyDirectionSource) && !canRechooseLegacyDirection
            || Boolean(store.head) && !canRechooseLegacyDirection"
          @click="runtime.openInspiration()"
        >{{ canRechooseLegacyDirection ? "重新选择方向" : "选择灵感" }}</AppButton
        >
      </div>
      <div v-if="store.input.creationMethod === 'inspiration' && selectedHotspot" class="creative-selected-inspiration">
        <div>
          <span>已选热点</span>
          <strong>{{ selectedHotspot.title }}</strong>
          <small>{{ selectedHotspot.source || '与当前账号匹配' }}</small>
        </div>
        <AppButton type="text" :disabled="disabled" @click="runtime.openInspiration()">更换</AppButton>
      </div>
      <div v-if="store.input.creationMethod === 'replica'" class="creative-row">
        <AppInput
          v-model:value="link"
          :disabled="contentDisabled"
          type="url"
          aria-label="原文链接"
          placeholder="原文链接"
          @keydown.enter.prevent="addLink"
        />
        <AppButton :disabled="disabled || !link.trim()" @click="addLink">添加链接</AppButton>
      </div>
      <div v-if="store.input.creationMethod === 'material'" class="creative-row">
        <AppButton :icon="Upload" :disabled="contentDisabled" @click="fileInput?.click()">
          上传资料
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
            <AppSelect :options="CREATIVE_SOURCE_ROLE_OPTIONS" :value="source.role ?? ''" :disabled="contentDisabled"
              :aria-label="`资料 ${index + 1} 用途`" @change="runtime.changeSourceRole(index, $event)" />
          </label>
          <AppTooltip title="移除来源引用">
            <AppButton
              :icon="Trash2"
              size="icon"
              :disabled="contentDisabled"
              aria-label="移除来源引用"
              @click="runtime.removeSource(index)"
            />
          </AppTooltip>
        </li>
      </ul>
      <label v-if="store.input.creationMethod && store.input.creationMethod !== 'inspiration'" class="creative-field">
        <span>{{ methodIntentLabel }}</span>
        <AppTextarea
          :value="store.input.intent"
          :disabled="contentDisabled"
          :maxlength="8000"
          :rows="4"
          aria-label="创作意图与方向"
          :placeholder="methodIntentPlaceholder"
          @update:value="store.changeInput({ intent: $event })"
        />
      </label>
    </section>
    <section
      v-if="(store.input.creationMode === 'social' && step === 2)
        || store.input.creationMode === 'general' && generalContentTypeChosen"
      class="creative-input-section"
      aria-label="本次要求"
    >
      <div v-if="store.input.creationMode === 'social'" class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2>补充这次创作</h2>
          <AppTooltip title="这些要求只影响本次内容，不会改动账号长期画像。">
            <HelpCircle aria-hidden="true" />
          </AppTooltip>
        </div>
      </div>
      <div v-else class="creative-title-with-help">
        <h2>本次要求</h2>
        <AppTooltip title="填写本次内容的受众、方向和规格；未填写时使用系统通用默认。">
          <HelpCircle aria-hidden="true" />
        </AppTooltip>
      </div>
      <p v-if="!store.input.contentType" class="creative-selection-progress creative-section-placeholder">
        选择内容形式后，这里会显示对应的尺寸、数量和表达要求。
      </p>
      <AppAlert v-if="specificationIssue" type="warning" show-icon :message="specificationIssue" />
      <label v-if="store.input.contentType === 'image'" class="creative-field">
        <span>尺寸 / 分辨率</span>
        <AppSelect
          :value="selectedImageSize"
          :options="imageCanvasOptions"
          :disabled="contentDisabled || imageCanvasLoading || !imageCanvases.length"
          placeholder="选择尺寸和比例"
          aria-label="图片尺寸和比例"
          @change="runtime.chooseImageCanvas"
        />
      </label>
      <div v-if="store.input.contentType === 'image'" class="creative-row">
        <p v-if="imageCanvasLoading" role="status">正在读取可用画幅</p>
        <p v-else-if="imageCanvasError" role="status">{{ imageCanvasError }}</p>
        <p v-else-if="imageControlDefaults.hasCanvasDefault && !imageControlDefaults.explicitSize && !imageControlDefaults.inheritedCanvas"
          role="status">{{ defaultSource('image', 'canvas') }} {{ imageControlDefaults.inheritedLabel }} 与当前可用画幅不匹配，请选择本次尺寸。</p>
        <p v-else-if="selectedImageSize && !imageCanvases.some(
          (canvas) => `${canvas.widthPx}x${canvas.heightPx}` === selectedImageSize
        )" role="status">原尺寸与当前模型或场景不匹配，请重新选择</p>
        <AppTooltip title="重新读取当前模型与场景支持的画幅">
          <AppButton :icon="RefreshCw" size="icon"
            :disabled="contentDisabled || imageCanvasLoading"
            aria-label="刷新图片画幅" @click="runtime.refreshImageCanvases()" />
        </AppTooltip>
      </div>
      <div v-if="store.input.contentType === 'image'" class="creative-structured-requirements">
        <div class="creative-structured-grid">
          <label class="creative-field">
            <span>图片数量</span>
            <AppInputNumber :value="imageControlDefaults.imageCount" :min="1" :max="20" :precision="0"
              :disabled="contentDisabled" aria-label="图片数量" @update:value="changeImageCount" />
            <span v-if="store.input.requirements?.imageCount == null && creationDefaults.image?.imageCount"
              class="text-[12px] leading-5 text-studio-secondary">继承{{ defaultSource('image', 'imageCount') }} {{ creationDefaults.image.imageCount }} 张</span>
          </label>
          <label class="creative-field">
            <span>视觉风格</span>
            <AppInput :value="requirementValue('visualStyle')" :disabled="contentDisabled" placeholder="例如：明亮、极简、生活化"
              aria-label="视觉风格" @update:value="runtime.changeRequirement('visualStyle', $event)" />
          </label>
          <label class="creative-field">
            <span>画面文字</span>
            <AppInput :value="requirementValue('mustPreserve')" :disabled="contentDisabled" placeholder="例如：画面必须出现的文字"
              aria-label="画面文字" @update:value="runtime.changeRequirementList('mustPreserve', $event)" />
          </label>
        </div>
        <label class="creative-field">
          <span>避免元素</span>
          <AppTextarea :value="requirementValue('avoidTerms')" :disabled="contentDisabled" :rows="2"
            placeholder="例如：水印、复杂背景、过小文字" aria-label="避免元素"
            @update:value="runtime.changeRequirementList('avoidTerms', $event)" />
        </label>
        <label class="creative-field">
          <span>其他要求</span>
          <AppTextarea v-model:value="customRequirement" :disabled="contentDisabled" :rows="3"
            placeholder="补充这次生图的特殊要求" aria-label="其他图片要求" @update:value="syncStructuredRequirements" />
        </label>
      </div>
      <div v-else-if="store.input.contentType === 'article'" class="creative-structured-requirements">
        <div class="creative-structured-grid">
          <label class="creative-field">
            <span>字数</span>
            <AppInputNumber :value="targetWords" :min="1" :max="100000" :precision="0" :disabled="contentDisabled"
              placeholder="本次决定" aria-label="字数要求" @update:value="changeArticleNumber('targetWords', $event)" />
            <span v-if="store.input.requirements?.targetWords == null && creationDefaults.article?.targetWords"
              class="text-[12px] leading-5 text-studio-secondary">继承{{ defaultSource('article', 'targetWords') }} {{ creationDefaults.article.targetWords }} 字</span>
          </label>
          <label class="creative-field">
            <span>段落</span>
            <AppInputNumber :value="paragraphCount" :min="1" :max="500" :precision="0" :disabled="contentDisabled"
              placeholder="本次决定" aria-label="段落要求" @update:value="changeArticleNumber('paragraphCount', $event)" />
            <span v-if="store.input.requirements?.paragraphCount == null && creationDefaults.article?.paragraphCount"
              class="text-[12px] leading-5 text-studio-secondary">继承{{ defaultSource('article', 'paragraphCount') }} {{ creationDefaults.article.paragraphCount }} 段</span>
          </label>
          <label class="creative-field">
            <span>语气</span>
            <AppInput :value="requirementValue('tone')" :disabled="contentDisabled" placeholder="例如：专业、轻松、有观点"
              aria-label="本次语气" @update:value="runtime.changeRequirement('tone', $event)" />
          </label>
          <label class="creative-field">
            <span>内容方向</span>
            <AppInput :value="requirementValue('topics')" :disabled="contentDisabled" placeholder="多个方向用逗号分隔"
              aria-label="本次内容方向" @update:value="runtime.changeRequirementList('topics', $event)" />
          </label>
        </div>
        <label class="creative-field">
          <span>必须包含</span>
          <AppTextarea :value="requirementValue('mustPreserve')" :disabled="contentDisabled" :rows="2"
            placeholder="例如：产品名称、关键数据、行动入口" aria-label="必须包含"
            @update:value="runtime.changeRequirementList('mustPreserve', $event)" />
        </label>
        <label class="creative-field">
          <span>禁用词与表达</span>
          <AppTextarea :value="requirementValue('avoidTerms')" :disabled="contentDisabled" :rows="2"
            placeholder="例如：夸张承诺、行业黑话、重复开场" aria-label="避免表达"
            @update:value="runtime.changeRequirementList('avoidTerms', $event)" />
        </label>
        <label class="creative-field">
          <span>其他要求</span>
          <AppTextarea v-model:value="customRequirement" :disabled="contentDisabled" :rows="3"
            placeholder="补充这一次的特殊要求" aria-label="其他要求" @update:value="syncStructuredRequirements" />
        </label>
      </div>
    </section>
    <div v-if="guided" class="creative-input-step-actions">
      <AppButton v-if="store.input.creationMode === 'social' && step > 0"
        type="default" :disabled="disabled" @click="previousStep">上一步</AppButton>
      <p v-if="currentStepIssue" class="creative-step-error" role="alert">{{ currentStepIssue }}</p>
      <AppButton
        class="creative-primary-action"
        type="primary"
        :disabled="disabled || Boolean(currentStepIssue)"
        @click="finishInput"
      >{{ store.input.creationMode === 'social' && step < finalStep ? '下一步' : '进入编辑器' }}</AppButton>
    </div>
    <AppModal v-model:open="inspirationOpen"
      title="选择灵感"
      size="lg" body-class="creative-inspiration-modal-body" :footer="null">
      <div class="creative-conditions">
        <p v-if="launchHotspotLoading" role="status">正在核对原热点</p>
        <p v-else-if="launchHotspotError" role="status">{{ launchHotspotError }}</p>
        <div v-if="legacyDirectionSource && legacyDirectionSource.hotspotItemId && legacyDirectionSource.channelItemId
          || !legacyDirectionSource"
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
          >全部热榜</AppButton>
        </div>
        <template v-if="!legacyDirectionSource
          && inspirationTab === 'subscription' && store.input.accountId && suggestions.length">
          <h3>与当前账号相关</h3>
          <ul class="creative-choice-list">
            <li v-for="item in suggestions" :key="`suggested:${item.itemId}`">
              <button type="button" :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
                @click="store.input.creationMode === 'social' ? chooseSocialSubscription(item) : adoptSubscription(item.itemId)">
                <strong>{{ item.title }}</strong>
                <span>{{ item.channelName }} · {{ item.reason }}</span>
              </button>
              <AppButton :icon="Sparkles" :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
                @click="chooseSubscription(item.itemId, item.title)">看看创作方向</AppButton>
            </li>
          </ul>
        </template>
        <p v-if="!legacyDirectionSource
          && inspirationTab === 'subscription' && suggestionError"
          role="status">{{ suggestionError }}</p>
        <template v-if="!legacyDirectionSource && inspirationTab === 'hotspot' && store.input.accountId && hotspotSuggestions.length">
          <h3>匹配当前账号的热点</h3>
          <ul class="creative-choice-list">
            <li v-for="item in hotspotSuggestions" :key="`suggested-hotspot:${item.hotspotItemId}`">
              <button type="button" :disabled="disabled"
                :aria-pressed="selectedHotspot?.hotspotItemId === item.hotspotItemId"
                @click="chooseSocialHotspot(item)">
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
        <ul v-if="!legacyDirectionSource
          && inspirationTab === 'subscription'" class="creative-choice-list">
          <li v-for="item in inspiration.items" :key="item.itemId">
            <button
              type="button"
              :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="store.input.creationMode === 'social' ? chooseSocialSubscription(item) : adoptSubscription(item.itemId)"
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
              @click="store.input.creationMode === 'social' ? chooseSocialHotspot(item) : runtime.chooseHotspot(item)"
            >
              <strong>{{ item.title }}</strong><span>{{ item.source }}</span>
            </button>
          </li>
        </ul>
        <section v-if="store.input.creationMode !== 'social' && inspirationTab === 'subscription'
          && selectedSubscription" class="creative-input-section">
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
            <AppButton type="primary" :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSelectedHotspot(false)">使用这个热点</AppButton>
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
        <p v-if="!legacyDirectionSource
          && !querying && inspirationTab === 'subscription' && !inspiration.items.length">
          暂无匹配的订阅灵感</p>
        <p v-if="!legacyDirectionSource && !querying && inspirationTab === 'hotspot' && !hotspots.items.length">
          暂无匹配的热点</p>
        <AppButton v-if="!legacyDirectionSource
          && inspirationTab === 'subscription'"
          :disabled="querying || !inspiration.hasMore"
          @click="runtime.loadInspiration(true)">下一页</AppButton>
        <AppButton v-else-if="!legacyDirectionSource" :disabled="querying || !hotspots.hasMore"
          @click="runtime.loadHotspots(true)">下一页</AppButton>
      </div>
    </AppModal>
  </div>
</template>
