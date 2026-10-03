<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { Search, Upload, Trash2, ChevronLeft, ChevronRight, RefreshCw, Sparkles, Save } from "lucide-vue-next";
import { SubscriptionExpansionPanel } from "@/features/inspiration";
import { AppAlert, AppButton, AppInput, AppModal, AppSelect, AppSwitch, AppTextarea, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { useCreativeInputRuntime } from "../model/useCreativeInputRuntime";
import { readCreationLaunchPreset } from "../model/creation-launch";
import { CREATIVE_SOURCE_ROLE_OPTIONS } from "../model/creative-source-roles";
import type { AccountPreferenceField } from "../model/account-preference-changes";
import { creativeInputStepIssue, type CreativeInputNavigationResult,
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
  platformPage,
  platformTotal,
  platformQuery,
  accounts,
  accountPage,
  accountTotal,
  accountQuery,
  selectedName,
  legacyDirectionSource,
  canRechooseLegacyDirection,
  capability,
  scenePage,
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
  accountSuggestions,
  accountSuggestionError,
  inspirationOpen,
  selectedHotspot,
  hasMediaSource,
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
  accountPreferencePreview,
  canSaveAccountPreferences,
} = runtime;
const preferenceFields = ref<AccountPreferenceField[]>([]);
watch(accountPreferencePreview, (preview) => {
  preferenceFields.value = preview?.changes.map((change) => change.field) ?? [];
});
function selectPreference(field: AccountPreferenceField, checked: boolean) {
  preferenceFields.value = checked ? [...new Set([...preferenceFields.value, field])]
    : preferenceFields.value.filter((value) => value !== field);
}
function preferenceText(value: string | string[]) {
  return (Array.isArray(value) ? value.join("；") : value) || "未设置";
}
const fileInput = ref<HTMLInputElement | null>(null);
const link = ref("");
const disabled = computed(() => props.locked || Boolean(inputBusy.value));
const guided = computed(() => !store.head);
const step = ref<CreativeInputStep>(0);
const furthestStep = ref<CreativeInputStep>(0);
const stepIssue = computed(() => creativeInputStepIssue(store.input, step.value));
const stepLabels = ["目标与形式", "来源与方向", "本次要求"] as const;
watch(step, (value) => emit("step-change", value), { immediate: true });
watch(() => store.resetVersion, () => { step.value = 0; furthestStep.value = 0; }, { flush: "sync" });
watch(() => store.brief?.briefId, (value) => {
  if (value && !store.head && !creativeInputStepIssue(store.input, 0)
      && !creativeInputStepIssue(store.input, 1)) {
    step.value = 2;
    furthestStep.value = 2;
  }
}, { immediate: true, flush: "sync" });
function canVisitStep(value: CreativeInputStep) {
  return value <= furthestStep.value
    && (value === 0 || !creativeInputStepIssue(store.input, 0))
    && (value < 2 || !creativeInputStepIssue(store.input, 1));
}
function goToStep(value: CreativeInputStep) {
  if (disabled.value || !canVisitStep(value)) return;
  step.value = value;
}
function nextStep() {
  return advanceGuidedInput();
}
function firstIssue(through: CreativeInputStep): CreativeInputNavigationResult | null {
  for (const value of [0, 1, 2] as const) {
    if (value > through) break;
    const reason = creativeInputStepIssue(store.input, value);
    if (reason) {
      step.value = value;
      return { kind: "invalid", step: value, reason };
    }
  }
  return null;
}
function advanceGuidedInput(): CreativeInputNavigationResult {
  if (disabled.value) return { kind: "blocked" };
  if (!guided.value) return { kind: "ready" };
  const invalid = firstIssue(step.value);
  if (invalid) return invalid;
  if (step.value === 2) return { kind: "ready" };
  const next = (step.value + 1) as 1 | 2;
  furthestStep.value = Math.max(furthestStep.value, next) as CreativeInputStep;
  goToStep(next);
  return { kind: "advanced", step: next };
}
function revealInputStep(value?: CreativeInputStep): CreativeInputNavigationResult {
  if (disabled.value) return { kind: "blocked" };
  if (!guided.value) return { kind: "ready" };
  const invalid = firstIssue(value ?? 2);
  if (invalid) return invalid;
  if (value === undefined) return { kind: "ready" };
  // 来源动作可以展示已满足前置条件的来源步，不能强制跳过本次要求。
  if (value === 1) furthestStep.value = Math.max(furthestStep.value, value) as CreativeInputStep;
  if (!canVisitStep(value)) return { kind: "blocked" };
  goToStep(value);
  return { kind: "advanced", step: value };
}
defineExpose<CreativeInputPanelNavigation>({ advanceGuidedInput, revealInputStep });
const launchHotspotAngle = computed(() => readCreationLaunchPreset(route.query)?.hotspotAngle ?? "");
const sceneOptions = computed(
  () =>
    capability.value?.records.map((scene) => ({
      value: scene.sceneKey,
      label: scene.name,
      disabled: !creativeSceneSelectable(scene, capability.value),
    })) ?? []
);
const selectedCapabilityScene = computed(() =>
  capability.value?.records.find((scene) => scene.sceneKey === store.input.sceneKey) ?? null);
function jsonValues(value: string | null | undefined): string[] {
  if (!value) return [];
  try {
    const parsed = JSON.parse(value);
    if (Array.isArray(parsed)) {
      return parsed.filter((item): item is string => typeof item === "string");
    }
    if (parsed && typeof parsed === "object") {
      const values = parsed.allowedOperations;
      return Array.isArray(values)
        ? values.filter((item): item is string => typeof item === "string")
        : [];
    }
    return [];
  } catch {
    return [];
  }
}
function formatBytes(value: number | null | undefined) {
  if (!value || value <= 0) return "";
  if (value >= 1024 * 1024) return `${Math.round(value / 1024 / 1024)} MB`;
  return `${Math.round(value / 1024)} KB`;
}
const selectedMediaPolicyText = computed(() => (selectedCapabilityScene.value?.mediaPolicies ?? []).map((policy) => {
  const mime = jsonValues(policy.mimeTypesJson).join("、");
  const count = policy.minCount === policy.maxCount
    ? `${policy.minCount ?? 0} 个`
    : `${policy.minCount ?? 0}-${policy.maxCount ?? "不限"} 个`;
  const size = policy.maxBytes ? `，单个不超过 ${formatBytes(policy.maxBytes)}` : "";
  const dimension = policy.minWidthPx || policy.maxWidthPx || policy.minHeightPx || policy.maxHeightPx
    ? `，尺寸 ${policy.minWidthPx ?? 0}-${policy.maxWidthPx ?? "不限"} × ${policy.minHeightPx ?? 0}-${policy.maxHeightPx ?? "不限"} px`
    : "";
  const operations = jsonValues(policy.processingPolicyJson).join("、");
  return `${policy.role}：${count}${mime ? `，格式 ${mime}` : ""}${size}${dimension}`
    + (operations ? `；允许处理：${operations}` : "；不提供自动变换");
}));
const contentOptions = computed(() => {
  if (store.input.creationMode !== "social") return CREATIVE_CONTENT_OPTIONS;
  const available = creativeContentTypes(capability.value);
  return CREATIVE_CONTENT_OPTIONS.map((option) => ({
    ...option,
    disabled: option.disabled || !available.includes(option.value as "article" | "image"),
  }));
});
const requirementsSummary = computed(() => {
  const source = store.input.creationMethod === "independent" ? "你的创作意图"
    : store.input.creationMethod === "inspiration" ? "已选灵感"
      : store.input.creationMethod === "replica" ? "原文链接" : "已上传资料";
  const profile = store.input.creationMode === "social"
    ? `${selectedName.value || "当前账号"}的长期画像`
    : "系统通用默认画像";
  const notes = store.input.requirements?.notes?.trim();
  return `${profile} + ${source} -> ${store.input.contentType === "image" ? "图片" : "图文"}${notes ? `；本次要求：${notes}` : ""}`;
});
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
const requirementListFields = new Set(["topics", "avoidTerms", "mustPreserve"]);
const savedProfile = computed(() => store.brief?.preview.requirements.effective);
function requirementValue(field: (typeof requirementFields)[number]["key"]) {
  const value = store.input.requirements?.[field];
  return Array.isArray(value) ? value.join("\n") : value ?? "";
}
const selectedImageSize = computed(() => {
  const { widthPx, heightPx } = store.input.requirements ?? {};
  return widthPx && heightPx ? `${widthPx}x${heightPx}` : "";
});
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
</script>

<template>
  <div class="creative-conditions">
    <nav v-if="guided" class="creative-input-steps" aria-label="创作条件步骤">
      <button v-for="(label, index) in stepLabels" :key="label" type="button"
        :disabled="disabled || !canVisitStep(index as CreativeInputStep)"
        :aria-current="step === index ? 'step' : undefined"
        @click="goToStep(index as CreativeInputStep)">{{ index + 1 }}. {{ label }}</button>
    </nav>
    <fieldset v-show="!guided || step === 0" :disabled="disabled">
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

    <section v-if="store.input.creationMode === 'social'" v-show="!guided || step === 0"
      class="creative-input-section" aria-label="目标账号">
      <div class="creative-row">
        <h2>目标账号</h2>
        <AppButton
          v-if="!store.head"
          :disabled="disabled || querying"
          :icon="RefreshCw"
          @click="runtime.loadPlatforms()"
          >读取平台</AppButton
        >
      </div>
      <p v-if="store.input.accountId" class="creative-break">
        {{ selectedName || `已选账号 ${store.input.accountId}` }}
        <span v-if="store.profile"> · 画像版本 {{ store.profile.profileVersion }}</span>
      </p>
      <template v-if="!store.head">
        <template v-if="accountSuggestions.length">
          <h3>适合当前灵感的账号</h3>
          <ul class="creative-choice-list">
            <li v-for="item in accountSuggestions" :key="`account:${item.accountId}`">
              <button type="button" :disabled="disabled || querying"
                @click="runtime.chooseRecommendedAccount(item)">
                <strong>{{ item.accountName || "未命名账号" }} · {{ item.platformName }}</strong>
                <span>{{ item.reasons.join("；") }} · {{ item.contentTypes.join("、") }}</span>
                <span v-if="item.attentionReasons.length">发送前需处理：{{ item.attentionReasons.join("；") }}</span>
              </button>
            </li>
          </ul>
        </template>
        <p v-if="accountSuggestionError" role="status">{{ accountSuggestionError }}</p>
        <div class="creative-row">
          <AppInput
            v-model:value="platformQuery"
            aria-label="搜索已记录账号的平台"
            placeholder="平台名称"
            @keydown.enter.prevent="runtime.loadPlatforms()"
          />
          <AppButton :disabled="disabled || querying" :icon="Search" @click="runtime.loadPlatforms()"
            >查找平台</AppButton
          >
        </div>
        <AppSelect
          :options="
            [
              { value: '', label: '全部平台' },
              ...platforms.map((item) => ({ value: item.platformKey, label: `${item.name} (${item.accountCount})` })),
            ]
          "
          :value="runtime.platformKey.value"
          :disabled="disabled || querying"
          placeholder="全部平台"
          aria-label="平台"
          @change="runtime.choosePlatform"
        />
        <div class="creative-row creative-pagination">
          <AppButton
            :icon="ChevronLeft"
            :disabled="platformPage <= 1 || querying"
            aria-label="上一页平台"
            @click="runtime.loadPlatforms(platformPage - 1)"
          />
          <span>平台 {{ platformPage }} 页 · {{ platformTotal }} 项</span>
          <AppButton
            :icon="ChevronRight"
            :disabled="platformPage * CREATIVE_PAGE_SIZE >= platformTotal || querying"
            aria-label="下一页平台"
            @click="runtime.loadPlatforms(platformPage + 1)"
          />
        </div>
        <div class="creative-row">
          <AppInput
            v-model:value="accountQuery"
            aria-label="搜索账号"
            placeholder="搜索当前平台账号"
            @keydown.enter.prevent="runtime.loadAccounts()"
          />
          <AppButton :icon="Search" :disabled="disabled || querying" @click="runtime.loadAccounts()"
            >查找账号</AppButton
          >
        </div>
        <ul class="creative-choice-list">
          <li v-for="account in accounts" :key="account.id">
            <button
              type="button"
              :disabled="disabled || querying"
              :aria-pressed="store.input.accountId === account.id"
              @click="runtime.chooseAccount(account)"
            >
              <strong>{{ account.name || "未命名账号" }} · {{ account.platformName }}</strong>
              <span>{{ account.externalIdentityHint }} · {{ account.authStatus }}</span>
              <span
                >{{ account.audienceSummary || "受众未填写" }} · {{ account.writingStyleSummary || "风格未填写" }}</span
              >
            </button>
          </li>
        </ul>
        <div class="creative-row creative-pagination">
          <AppButton
            :icon="ChevronLeft"
            :disabled="accountPage <= 1 || querying"
            aria-label="上一页账号"
            @click="runtime.loadAccounts(accountPage - 1)"
          />
          <span>账号 {{ accountPage }} 页 · {{ accountTotal }} 项</span>
          <AppButton
            :icon="ChevronRight"
            :disabled="accountPage * CREATIVE_PAGE_SIZE >= accountTotal || querying"
            aria-label="下一页账号"
            @click="runtime.loadAccounts(accountPage + 1)"
          />
        </div>
        <RouterLink to="/settings?tab=accounts">管理账号</RouterLink>
        <AppButton type="link" :disabled="disabled" @click="runtime.changeMode('general')">无账号，使用通用创作</AppButton>
      </template>
    </section>

    <label v-if="store.input.creationMode === 'general'" v-show="!guided || step === 0" class="creative-field">
      <span>内容形式</span>
        <AppSelect :options="CREATIVE_CONTENT_OPTIONS" :value="store.input.contentType"
        :disabled="disabled || Boolean(store.head)" aria-label="内容形式" @change="runtime.changeContentType" />
    </label>
    <label v-show="!guided || step === 1" class="creative-field">
      <span>创作方式</span>
      <AppSelect
        :options="CREATIVE_METHOD_OPTIONS"
        :value="store.input.creationMethod"
        :disabled="disabled || store.input.entry === 'inspiration'"
        aria-label="创作方式"
        @change="runtime.changeMethod"
      />
    </label>
    <section v-show="!guided || step === 1" class="creative-input-section" aria-label="创作来源">
      <AppAlert
        v-if="legacyDirectionSource && store.input.creationMethod === 'inspiration'"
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
      <div class="creative-row">
        <AppButton :icon="Upload" :disabled="disabled" @click="fileInput?.click()">
          {{ store.input.creationMethod === 'material' ? '上传资料' : '添加辅助资料' }}
        </AppButton>
        <span>支持文字、PDF、Office、音频、视频；图片仅支持 PNG/JPEG 参考图</span>
        <input
          ref="fileInput"
          class="sr-only"
          type="file"
          accept=".txt,.md,.markdown,.csv,.pdf,.docx,.docm,.xlsx,.xlsm,.pptx,.pptm,.png,.jpg,.jpeg,.mp3,.wav,.ogg,.oga,.aac,.m4a,.mp4,.mov,.webm,.avi,.mkv"
          aria-label="上传创作资料"
          @change="runtime.uploadFile"
        />
      </div>
      <ul v-if="store.input.sources?.length" class="creative-source-list">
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
      <label class="creative-field">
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
      v-show="!guided || step === 1"
      class="creative-input-section"
      aria-label="内容形式和平台场景"
    >
      <label class="creative-field">
        <span>内容形式</span>
        <AppSelect
          :options="contentOptions"
          :value="store.input.contentType"
          :disabled="disabled || Boolean(store.head)"
          aria-label="内容形式"
          @change="runtime.changeContentType"
        />
      </label>
      <div class="creative-row">
        <h2>平台场景</h2>
        <AppButton :disabled="disabled || !store.input.accountId || querying" @click="runtime.loadScenes()"
          >读取场景</AppButton
        >
      </div>
      <AppSelect
        :value="store.input.sceneKey"
        :options="sceneOptions"
        :disabled="disabled || Boolean(store.head)"
        aria-label="平台场景"
        :placeholder="store.input.sceneKey || '选择平台场景'"
        @change="runtime.chooseScene"
      />
      <div v-if="selectedMediaPolicyText.length" class="creative-capability-hint">
        <strong>生成前的平台限制</strong>
        <p>这些是当前场景的创作提示；最终发送仍会按冻结发布包再次校验。</p>
        <ul>
          <li v-for="item in selectedMediaPolicyText" :key="item">{{ item }}</li>
        </ul>
      </div>
      <div v-if="capability" class="creative-row creative-pagination">
        <AppButton
          :icon="ChevronLeft"
          :disabled="scenePage <= 1 || querying"
          aria-label="上一页场景"
          @click="runtime.loadScenes(scenePage - 1)"
        />
        <span>场景 {{ scenePage }} 页 · {{ capability.totalCount }} 项</span>
        <AppButton
          :icon="ChevronRight"
          :disabled="scenePage * CREATIVE_PAGE_SIZE >= capability.totalCount || querying"
          aria-label="下一页场景"
          @click="runtime.loadScenes(scenePage + 1)"
        />
      </div>
      <AppAlert
        v-for="reason in capability?.directoryBlockers ?? []"
        :key="reason.code"
        type="warning"
        :message="reason.message"
      />
      <details v-for="scene in capability?.records ?? []" :key="scene.sceneKey">
        <summary>{{ scene.name }} · {{ creativeSceneSelectable(scene, capability) ? "可选择" : "暂不可选" }}</summary>
        <p>
          平台准备：{{ scene.canPrepare ? "检查通过" : "条件待满足" }}；提交资格：{{
            scene.canSubmit ? "检查通过" : "未具备"
          }}
        </p>
        <p v-for="reason in [...scene.prepare.blockedReasons, ...scene.prepare.conditions]" :key="reason.code">
          {{ reason.message }}
        </p>
      </details>
    </section>
    <section v-show="!guided || step === 2" class="creative-input-section" aria-label="本次要求">
      <h2>本次要求</h2>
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
      <label v-if="hasMediaSource" class="creative-field creative-row">
        <AppSwitch
          :checked="store.input.requirements?.requestTranscript === true"
          :disabled="disabled"
          aria-label="请求音视频转写"
          @change="runtime.changeBooleanRequirement('requestTranscript', $event)"
        />
        <span>请求音视频转写</span>
        <small>开启后会尝试提取音视频中的文字，可能产生额外费用；关闭时只读取媒体元数据。</small>
      </label>
      <details class="creative-advanced-requirements">
        <summary>更多要求</summary>
        <label v-for="field in requirementFields" :key="field.key" class="creative-field">
        <span>{{ field.label }}</span>
        <AppTextarea
          v-if="['positioning', 'audience', 'writingStyle', 'visualStyle', 'notes',
            'topics', 'avoidTerms', 'mustPreserve'].includes(field.key)"
          :value="requirementValue(field.key)"
          :disabled="disabled"
          :rows="2"
          :maxlength="field.max"
          :aria-label="field.label"
          :placeholder="store.input.creationMode === 'social'
            ? (store.input.requirements?.[field.key] == null ? '未填写时继承当前账号长期画像' : '')
            : (store.input.requirements?.[field.key] == null ? '填写本次受众/风格；未填写时使用系统通用默认' : '')"
          @update:value="requirementListFields.has(field.key)
            ? runtime.changeRequirementList(field.key as 'topics' | 'avoidTerms' | 'mustPreserve', $event)
            : runtime.changeRequirement(field.key, $event)"
        />
        <AppInput
          v-else
          :value="requirementValue(field.key)"
          :disabled="disabled"
          :maxlength="field.max"
          :aria-label="field.label"
          :placeholder="store.input.creationMode === 'social'
            ? (store.input.requirements?.[field.key] == null ? '未填写时继承当前账号长期画像' : '')
            : (store.input.requirements?.[field.key] == null ? '填写本次受众/风格；未填写时使用系统通用默认' : '')"
          @update:value="runtime.changeRequirement(field.key, $event)"
        />
        <AppButton
          v-if="store.input.requirements?.[field.key] != null"
          type="link"
          :disabled="disabled"
          @click="runtime.changeRequirement(field.key, null)"
          >恢复默认</AppButton
        >
        </label>
      </details>
      <p class="creative-input-summary" role="status">生成摘要：{{ requirementsSummary }}</p>
      <details v-if="savedProfile">
        <summary>已保存的有效条件</summary>
        <p>受众：{{ savedProfile.audience || "未指定" }}</p>
        <p>风格：{{ savedProfile.writingStyle || "未指定" }}</p>
        <p v-if="savedProfile.mustPreserve?.length">必须保留：{{ savedProfile.mustPreserve.join("；") }}</p>
        <p v-if="savedProfile.avoidTerms?.length">避免表达：{{ savedProfile.avoidTerms.join("；") }}</p>
      </details>
      <AppButton
        v-if="canSaveAccountPreferences && store.input.creationMode === 'social' && store.input.accountId && store.profile"
        :icon="Save"
        :loading="inputBusy === '保存账号偏好'"
        :disabled="disabled || inputBusy === '保存账号偏好'"
        @click="runtime.prepareAccountPreferences"
      >保存为账号偏好</AppButton>
    </section>
    <AppModal :open="Boolean(accountPreferencePreview)" title="保存为账号偏好" size="lg"
      :closable="inputBusy !== '保存账号偏好'" :mask-closable="inputBusy !== '保存账号偏好'"
      @update:open="!$event && runtime.closeAccountPreferences()">
      <p>仅保存选中的长期偏好。本次备注、尺寸和张数不写入账号；已保存的创作条件和任务保持不变。</p>
      <dl v-if="accountPreferencePreview">
        <div v-for="change in accountPreferencePreview.changes" :key="change.field" class="creative-field">
          <dt class="creative-row">
            <AppSwitch :checked="preferenceFields.includes(change.field)" :disabled="inputBusy === '保存账号偏好'"
              :aria-label="`保存${change.label}`" @change="selectPreference(change.field, $event)" />
            {{ change.label }}
          </dt>
          <dd>原偏好：{{ preferenceText(change.before) }}</dd>
          <dd>保存后：{{ preferenceText(change.after) }}</dd>
        </div>
      </dl>
      <template #footer>
        <AppButton :disabled="inputBusy === '保存账号偏好'" @click="runtime.closeAccountPreferences">取消</AppButton>
        <AppButton :icon="Save" :loading="inputBusy === '保存账号偏好'"
          :disabled="!preferenceFields.length || inputBusy === '保存账号偏好'"
          @click="runtime.saveAccountPreferences(preferenceFields)">确认保存</AppButton>
      </template>
    </AppModal>
    <div v-if="guided" class="creative-input-step-actions">
      <AppButton v-if="step > 0" :icon="ChevronLeft" :disabled="disabled"
        @click="goToStep((step - 1) as CreativeInputStep)">上一步</AppButton>
      <p v-if="step < 2 && stepIssue" role="status">{{ stepIssue }}</p>
      <AppButton v-if="step < 2" :icon="ChevronRight" :disabled="disabled || Boolean(stepIssue)"
        @click="nextStep">下一步</AppButton>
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
