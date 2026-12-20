<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  Upload,
  Trash2,
  RefreshCw,
  RotateCcw,
  Sparkles,
  FileText,
  Image as ImageIcon,
  Video,
  Music2,
  ArrowLeft,
  Lightbulb,
  Copy,
  FolderOpen,
  Pencil,
} from "lucide-vue-next";
import {
  findPlatformEntry,
  PlatformLogo,
} from "@/entities/platform";
import {
  ACCOUNT_PROFILE_OPTIONS, ACCOUNT_MEDIA_PREFERENCE_MODULES,
  contentDefaultSource, effectiveContentDefaults, AccountFieldLabel,
  platformDirectoryEntry, ArticleWritingEditor, articleWritingValue, isLegacyLengthPreset,
} from "@/features/account";
import { InspirationPicker, InspirationSourceCard, SubscriptionExpansionPanel } from "@/features/inspiration";
import type { CreationHotspotItem } from "@/features/inspiration";
import { AppAlert, AppAutoComplete, AppButton, AppInput, AppInputNumber, AppModal, AppSegmented, AppSelect, AppSwitch, AppTextarea, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import type { CreativeGalleryPlan, CreativeRequirements } from "../api/creative-brief.api";
import GalleryPlanEditor from "./GalleryPlanEditor.vue";
import { TAIL_RISK_MODE_OPTIONS } from "../wechat-article/config";
import { normalizeTailRiskMode, parseTailConfigFromNotes, splitTailConfigNotes, writeTailConfigNotes, type TailConfig } from "../wechat-article/lib/tailConfig";
import CreationAccountPicker from "./CreationAccountPicker.vue";
import { useCreationLauncherRuntime } from "../model/useCreationLauncherRuntime";
import { useCreativeInputRuntime } from "../model/useCreativeInputRuntime";
import { creationLaunchPath, readCreationLaunchPreset } from "../model/creation-launch";
import { CREATIVE_ARTICLE_LENGTH_OPTIONS, creativeImageControlDefaults } from "../model/creative-control-defaults";
import { CREATIVE_SOURCE_ROLE_OPTIONS } from "../model/creative-source-roles";
import { creativeInputStepIssue, creativeSpecificationIssue, type CreativeInputNavigationResult,
  type CreativeInputPanelNavigation, type CreativeInputStep } from "../model/creative-input-steps";
import {
  CREATIVE_CONTENT_OPTIONS,
  CREATIVE_METHOD_OPTIONS,
  creativePreparationContentTypes,
  creativeSceneSelectable,
  useCreativeWorkspaceStore,
} from "../model/creative-workspace.store";

const props = defineProps<{
  workspaceId: string; identity: string; locked: boolean;
  beforePrepare?: () => Promise<boolean>;
  actionLocked?: boolean;
  saveState?: "idle" | "unsaved" | "saving" | "saved" | "error";
  saveError?: string;
}>();
const emit = defineEmits<{
  "busy-change": [value: boolean];
  "account-name-change": [value: string];
  "platform-key-change": [value: string];
  finish: [];
  save: [];
  "adopt-hotspot": [value: { hotspotItemId?: string; channelItemId?: string;
    sessionId?: string; sessionKind?: "hotspot" | "subscription"; candidateId?: string; userAngle?: string }];
}>();
const store = useCreativeWorkspaceStore();
const route = useRoute();
const router = useRouter();
const runtime = useCreativeInputRuntime({
  workspaceId: () => props.workspaceId,
  identity: () => props.identity,
  locked: () => props.locked,
  beforePrepare: () => props.beforePrepare?.() ?? Promise.resolve(true),
});
const {
  platforms,
  accounts,
  legacyDirectionSource,
  canRechooseLegacyDirection,
  capability,
  imageCanvases,
  imageCanvasLoading,
  imageCanvasError,
  inspirationQuery,
  inspirationNavigation,
  inspirationError,
  inspirationLoading,
  inspirationTab,
  inspiration,
  hotspots,
  hotspotFilters,
  hotspotFilterError,
  hotspotIndustry,
  hotspotChannel,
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
} = runtime;
const fileInput = ref<HTMLInputElement | null>(null);
const link = ref("");
const disabled = computed(() => props.locked || Boolean(inputBusy.value));
const actionDisabled = computed(() => disabled.value || props.actionLocked);
const contentDisabled = computed(() => disabled.value
  || (store.input.creationMode === "social" && !store.input.accountId));
const accountSelectingId = ref<string | null>(null);
const accountSelectError = ref("");
const accountPickerOpen = ref(false);
const accountDirectory = useCreationLauncherRuntime({
  open: accountPickerOpen,
  workspaceId: computed(() => props.workspaceId),
  userId: computed(() => props.identity),
  canWrite: computed(() => false),
  authenticated: computed(() => Boolean(props.identity)),
  includeRecent: false,
});
const generalContentTypeChosen = ref(Boolean(readCreationLaunchPreset(route.query)?.contentType));
const launchAccountId = computed(() => readCreationLaunchPreset(route.query)?.accountId ?? "");
const isSocial = computed(() => store.input.creationMode === "social");
const manualCreation = computed(() => store.input.creationMethod === "independent");
const professionalMode = ref(false);
const showAdvanced = computed(() => !isSocial.value || professionalMode.value);
const socialReady = computed(() => isSocial.value && Boolean(store.input.accountId));
const isWechat = computed(() => (store.profile?.platformKey || runtime.selectedAccount.value?.platformKey || runtime.platformKey.value) === "wechat_mp");
const wechatArticle = computed(() => socialReady.value && isWechat.value && store.input.contentType === "article");
const inputIssue = computed(() => {
  for (const value of [0, 1, 2, 3] as CreativeInputStep[]) {
    const issue = creativeInputStepIssue(store.input, value, imageControlDefaults.value.imageCount);
    if (issue) return issue;
  }
  return "";
});
const hasSelectedInspiration = computed(() => store.input.sources?.some((source) => source.kind === "inspiration"));
const currentMethodLabel = computed(() =>
  CREATIVE_METHOD_OPTIONS.find((option) => option.value === store.input.creationMethod)?.label || "未选择");
const methodInputTitle = computed(() => ({
  inspiration: "灵感来源",
  replica: "参考原文",
  material: "创作资料",
} as Record<string, string>)[store.input.creationMethod ?? ""] || "准备创作内容");
const methodIntentPlaceholder = computed(() => store.input.contentType === "image"
  ? "描述想画的内容，也可以补充需要保留或避开的元素"
  : ({
    inspiration: "你怎么看这条灵感？可以写一句判断和理由，留空则沿用所选方向",
    replica: "想借鉴哪种讲法？可以补充自己的判断或案例，原文经历不会当作你的经历",
    material: "资料里哪一点最值得读者留意？可以补充你的判断或希望读者做的决定",
  } as Record<string, string>)[store.input.creationMethod ?? ""] || "写下这次想表达的内容");
function methodDescription(value: string) {
  return ({
    inspiration: "从热点、订阅和灵感方向开始",
    replica: "提供原文链接，拆解结构后重写",
    material: "上传资料，让 AI 基于资料创作",
    independent: "进入空白编辑器，手动创作",
  } as Record<string, string>)[value] || "";
}
const methodIcons = { inspiration: Lightbulb, replica: Copy, material: FolderOpen, independent: Pencil };
function advanceGuidedInput(): CreativeInputNavigationResult {
  if (disabled.value) return { kind: "blocked" };
  for (const value of [0, 1, 2, 3] as CreativeInputStep[]) {
    const reason = creativeInputStepIssue(store.input, value, imageControlDefaults.value.imageCount);
    if (reason) return { kind: "invalid", step: value, reason };
  }
  return { kind: "ready" };
}
function revealInputStep(): CreativeInputNavigationResult {
  return advanceGuidedInput();
}
defineExpose<CreativeInputPanelNavigation>({ advanceGuidedInput, revealInputStep, openAccountPicker });
const launchHotspotAngle = computed(() => readCreationLaunchPreset(route.query)?.hotspotAngle ?? "");
const contentOptions = computed(() => {
  if (store.input.creationMode !== "social") return CREATIVE_CONTENT_OPTIONS;
  const available = creativePreparationContentTypes(capability.value);
  return CREATIVE_CONTENT_OPTIONS.map((option) => ({
    ...option,
    disabled: option.disabled || !available.includes(option.value as "article" | "image"),
  }));
});
const contentTypeCards = computed(() => [
  { value: "article" as const, label: "图文", icon: FileText },
  { value: "image" as const, label: "图片", icon: ImageIcon },
  { value: "video" as const, label: "视频", icon: Video },
  { value: "audio" as const, label: "音频", icon: Music2 },
].map((item) => ({
  ...item,
  disabled: item.value === "video" || item.value === "audio"
    || contentOptions.value.some((option) => option.value === item.value && option.disabled),
})));
const socialContentCards = computed(() => contentTypeCards.value
  .filter((item) => item.value === "article" || item.value === "image")
  .map((item) => ({ ...item,
    label: isWechat.value ? item.value === "article" ? "公众号" : "贴图号" : item.label,
    description: isWechat.value ? item.value === "article" ? "图文正文，适合文章和长内容" : "多图配文，适合系列贴图" : "",
    unavailableReason: capability.value?.creationForms.find((form) => form.contentType === item.value)
      ?.blockedReasons.map((reason) => reason.message).join("；") || "暂未开放",
  })));
const sceneOptions = computed(() => capability.value?.records
  .filter((scene) => scene.contentType === store.input.contentType && creativeSceneSelectable(scene, capability.value))
  .map((scene) => ({
    key: scene.sceneKey,
    label: scene.name || (scene.contentType === "article" ? "公众号图文" : "贴图号"),
  })) ?? []);
const toneOptions = ACCOUNT_PROFILE_OPTIONS.tone.map((value) => ({ label: value, value }));
const referenceOptions = (ACCOUNT_MEDIA_PREFERENCE_MODULES.find(module => module.key === 'text')?.fields.find(field => field.key === 'referenceStyle')?.options ?? [])
  .map(value => ({ label: value, value }));
const defaultFollowText = '欢迎关注，获取更多相关内容。';
const toneValue = computed(() => store.input.requirements?.tone ?? store.profile?.profile.constraints.tone ?? "");
const mediaFields = [
  { module: "image" as const, key: "style" as const, label: "画面风格", placeholder: "例如：纪实摄影、水彩插画" },
  { module: "image" as const, key: "composition" as const, label: "画面构图", placeholder: "例如：主体居中、留白用于配文" },
];
type MediaField = typeof mediaFields[number];
function mediaOptions(field: MediaField) {
  return (ACCOUNT_MEDIA_PREFERENCE_MODULES.find((module) => module.key === field.module)
    ?.fields.find((item) => item.key === field.key)?.options ?? []).map((value) => ({ label: value, value }));
}
function mediaOverride(field: MediaField) {
  return store.input.requirements?.mediaPreferences?.image?.[field.key]
    ?? (field.key === "style" ? store.input.requirements?.visualStyle : undefined);
}
function mediaValue(field: MediaField) {
  return mediaOverride(field) ?? store.profile?.profile.mediaPreferences?.image?.[field.key]
    ?? (field.key === "style" ? store.profile?.profile.visualStyle : "") ?? "";
}
function changeMedia(field: MediaField, value: string | null) {
  if (contentDisabled.value) return;
  const mediaPreferences = store.input.requirements?.mediaPreferences;
  store.changeInput({ requirements: { ...store.input.requirements,
    ...(field.key === "style" ? { visualStyle: null } : {}), mediaPreferences: {
      ...mediaPreferences, image: { ...mediaPreferences?.image, [field.key]: value },
    } } });
}
const switchDialog = ref(false);
const professionalDraft = ref<CreativeRequirements | null>(null);
const defaultsOverridden = computed(() => !!professionalDraft.value || Object.entries(store.input.requirements ?? {}).some(([key, value]) => key !== 'requestTranscript' && key !== 'galleryPlan' && key !== 'mustPreserve' && value != null));
function mergeFollowSettings(notes: string, { followEnabled, followText }: TailConfig) {
  const previous = parseTailConfigFromNotes(notes);
  return previous.followEnabled === followEnabled && previous.followText === followText ? notes
    : writeTailConfigNotes(notes, { ...previous, followEnabled, followText });
}
function setGalleryPlan(galleryPlan: CreativeGalleryPlan | null) {
  store.changeInput({ requirements: { ...store.input.requirements, galleryPlan } });
}
function changePreservedFacts(value: string) {
  if (contentDisabled.value) return;
  store.changeInput({ requirements: { ...store.input.requirements, mustPreserve: value ? value.split("\n") : null } });
}
function simpleFactors(current: CreativeRequirements): CreativeRequirements {
  const factors: CreativeRequirements = {};
  const keys = store.input.contentType === 'image' ? ['widthPx', 'heightPx', 'imageCount'] as const : ['targetWords', 'articleImageCount'] as const;
  for (const key of keys) if (current[key] != null) factors[key] = current[key];
  if (store.input.contentType === "image" && current.galleryPlan) factors.galleryPlan = current.galleryPlan;
  if (current.mustPreserve != null) factors.mustPreserve = current.mustPreserve;
  if (current.requestTranscript != null) factors.requestTranscript = current.requestTranscript;
  if (wechatArticle.value && current.notes != null) {
    const notes = mergeFollowSettings(inheritedNotes.value, parseTailConfigFromNotes(current.notes));
    if (notes !== inheritedNotes.value) factors.notes = notes;
  }
  return factors;
}
function switchMode(advanced: boolean) {
  if (advanced === professionalMode.value) return;
  const current = store.input.requirements ?? {};
  if (!advanced) {
    const simple = simpleFactors(current);
    if (Object.entries(current).some(([key, value]) => value != null && value !== simple[key as keyof CreativeRequirements])) { switchDialog.value = true; return; }
  } else if (professionalDraft.value) {
    const restored = { ...professionalDraft.value, mustPreserve: current.mustPreserve ?? null };
    for (const key of ['targetWords', 'articleImageCount', 'widthPx', 'heightPx', 'imageCount'] as const) restored[key] = current[key] ?? null;
    if (store.input.contentType === "image") restored.galleryPlan = current.galleryPlan ?? null;
    if (wechatArticle.value) {
      const notes = restored.notes ?? inheritedNotes.value;
      const merged = mergeFollowSettings(notes, tailConfig.value);
      if (merged !== notes) restored.notes = merged;
    }
    store.changeInput({ requirements: restored });
    professionalDraft.value = null;
  }
  professionalMode.value = advanced;
}
function pauseProfessional() {
  professionalDraft.value = { ...store.input.requirements };
  store.changeInput({ requirements: simpleFactors(professionalDraft.value) });
  professionalMode.value = false;
  switchDialog.value = false;
}
watch([() => props.workspaceId, () => props.identity, () => store.input.accountId, () => store.input.contentType, () => store.resetVersion], () => {
  professionalDraft.value = null;
  switchDialog.value = false;
});
function restoreDefaults() {
  if (contentDisabled.value) return;
  professionalDraft.value = null;
  const requirements: CreativeRequirements = {};
  if (store.input.requirements?.mustPreserve != null) requirements.mustPreserve = store.input.requirements.mustPreserve;
  if (store.input.contentType === "image" && store.input.requirements?.galleryPlan) {
    requirements.galleryPlan = store.input.requirements.galleryPlan;
  }
  if (store.input.requirements?.requestTranscript != null) requirements.requestTranscript = store.input.requirements.requestTranscript;
  customLength.value = false;
  store.changeInput({ requirements });
}
const creationDefaults = computed(() => effectiveContentDefaults(store.profile));
function defaultSource(module: "article" | "image", field: string) {
  const source = contentDefaultSource(store.profile, module, field);
  return source === "platform" ? "平台建议" : source === "account" ? "账号默认" : "系统默认";
}
const imageControlDefaults = computed(() =>
  creativeImageControlDefaults(store.profile, store.input.requirements, imageCanvases.value));
const effectiveNotes = computed(() => store.input.requirements?.notes ?? store.profile?.profile.constraints.notes ?? "");
const lengthPreset = computed(() => effectiveNotes.value.match(/^创作设置：[^\n]*?字数：([^；\n]+)/u)?.[1] ?? "");
const inheritedNotes = computed(() => store.profile?.profile.constraints.notes ?? "");
const tailConfig = computed(() => parseTailConfigFromNotes(effectiveNotes.value));
function saveNotes(notes: string | null) {
  if (contentDisabled.value) return;
  if (notes && notes.length > 8000) {
    appMessage.error("写作要求与补充提示合计不能超过 8000 字，请缩短文案后重试。");
    return;
  }
  runtime.changeRequirement("notes", notes);
}
function changeTailConfig(patch: Partial<TailConfig>) {
  const config = { ...tailConfig.value, ...patch };
  if (patch.followEnabled && !config.followText) config.followText = defaultFollowText;
  const notes = writeTailConfigNotes(effectiveNotes.value, config);
  const inherited = inheritedNotes.value;
  saveNotes(notes === writeTailConfigNotes(inherited, parseTailConfigFromNotes(inherited)) ? null : notes);
}
const targetWords = computed(() => store.input.requirements?.targetWords ?? creationDefaults.value.article?.targetWords
  ?? (Number(lengthPreset.value.match(/\d+/u)?.[0]) || null));
const articleLengthOptions = computed(() => {
  const inherited = creationDefaults.value.article?.targetWords;
  return [
    { label: inherited ? `沿用默认 · 约 ${inherited} 字` : "沿用默认 · 按内容决定", value: "default" as string | number },
    ...CREATIVE_ARTICLE_LENGTH_OPTIONS,
    { label: "自定义字数", value: "custom" as string | number },
  ];
});
function changeImageCount(value: unknown) {
  if (contentDisabled.value) return;
  if (value == null) { store.changeInput({ requirements: { ...store.input.requirements, imageCount: null } }); return; }
  const imageCount = Number(value);
  if (!Number.isFinite(imageCount)) return;
  store.changeInput({ requirements: { ...store.input.requirements, imageCount } });
}
const customLength = ref(false);
const selectedLength = computed(() => {
  const words = store.input.requirements?.targetWords;
  if (customLength.value || (words != null && !CREATIVE_ARTICLE_LENGTH_OPTIONS.some(option => option.value === words))) return 'custom';
  return words ?? 'default';
});
watch([() => store.brief?.briefId, () => store.input.accountId, () => store.resetVersion], () => {
  const current = store.input.requirements ?? {};
  const simple = simpleFactors(current);
  professionalMode.value = isSocial.value && Object.entries(current).some(([key, value]) => value != null && value !== simple[key as keyof CreativeRequirements]);
}, { immediate: true });
function chooseLength(value: unknown) {
  customLength.value = value === "custom";
  if (!customLength.value) changeArticleNumber("targetWords", value === "default" ? null : Number(value));
}
function withoutLegacyLength(notes: string) {
  return notes.replace(/^创作设置：([^\n]*)(?:\n|$)/u, (_, content: string) => {
    const rest = content.split("；").filter((item) => !item.startsWith("字数："));
    return rest.length ? "创作设置：" + rest.join("；") + "\n" : "";
  }).trim();
}
function changeArticleNumber(field: "targetWords", value: number | null) {
  if (contentDisabled.value) return;
  const notes = withoutLegacyLength(effectiveNotes.value);
  const requirements = { ...store.input.requirements, [field]: value };
  if (notes !== effectiveNotes.value.trim()) requirements.notes = notes;
  const length = requirements.mediaPreferences?.text?.lengthPreference ?? store.profile?.profile.mediaPreferences?.text?.lengthPreference;
  if (isLegacyLengthPreset(length)) {
    requirements.mediaPreferences = { ...requirements.mediaPreferences,
      text: { ...requirements.mediaPreferences?.text, lengthPreference: "" } };
  }
  store.changeInput({ requirements });
}
const inheritedWriting = computed(() => articleWritingValue(store.profile?.profile.writingStyle, store.profile?.profile.mediaPreferences?.text?.structure));
const effectiveWriting = computed(() => articleWritingValue(store.input.requirements?.writingStyle ?? store.profile?.profile.writingStyle,
  store.input.requirements?.mediaPreferences?.text?.structure ?? store.profile?.profile.mediaPreferences?.text?.structure));
const writingOverride = computed(() => store.input.requirements?.writingStyle != null
  || store.input.requirements?.mediaPreferences?.text?.structure != null ? effectiveWriting.value : null);
function changeWriting(value: string | null) {
  if (contentDisabled.value) return;
  const media = store.input.requirements?.mediaPreferences;
  const length = media?.text?.lengthPreference ?? store.profile?.profile.mediaPreferences?.text?.lengthPreference;
  store.changeInput({ requirements: { ...store.input.requirements, writingStyle: value,
    mediaPreferences: { ...media, text: { ...media?.text, structure: value == null ? null : "",
      ...(value == null
        ? media?.text?.lengthPreference === "" || isLegacyLengthPreset(media?.text?.lengthPreference) ? { lengthPreference: null } : {}
        : isLegacyLengthPreset(length) ? { lengthPreference: "" } : {}) } } } });
}
const selectedImageSize = computed(() => imageControlDefaults.value.selectedSize);
const imageCanvasNeedsSelection = computed(() => imageControlDefaults.value.hasCanvasDefault
  && !imageControlDefaults.value.explicitSize && !imageControlDefaults.value.inheritedCanvas);
const invalidLegacyParagraphs = computed(() => {
  const value = store.input.requirements?.paragraphCount;
  return store.input.contentType === "article" && value != null
    && (!Number.isInteger(value) || value < 0 || value > 500);
});
const specificationIssue = computed(() => creativeSpecificationIssue(store.input, imageControlDefaults.value.imageCount));
const platformLogoEntries = computed(() => platforms.value.map(platformDirectoryEntry));
const currentPlatformKey = computed(() => runtime.selectedAccount.value?.platformKey || runtime.platformKey.value);
const selectedPlatformEntry = computed(() => platformLogoEntries.value.find((entry) => entry.key === currentPlatformKey.value)
  ?? findPlatformEntry(currentPlatformKey.value));
const inspectingInspiration = computed(() => inspirationTab.value === "hotspot"
  ? Boolean(selectedHotspot.value) : Boolean(selectedSubscription.value));
function openAccountPicker() {
  accountSelectError.value = "";
  accountPickerOpen.value = true;
}
function returnToInspirationList() {
  if (inspirationTab.value === "hotspot") selectedHotspot.value = null;
  else selectedSubscription.value = null;
}
const accountReadLoading = computed(() => inputBusy.value === "读取账号");
const currentPlatformLabel = computed(() =>
  selectedPlatformEntry.value?.label || currentPlatformKey.value || "未选择");
const imageCanvasOptions = computed(() => {
  const current = selectedImageSize.value;
  const sourceLabel = defaultSource("image", "canvas");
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
  if (subscriptionExpansion.contextChanged?.value) return true;
  const snapshot = subscriptionExpansion.snapshot.value;
  return Boolean(snapshot && (snapshot.creationMode !== store.input.creationMode ||
    (snapshot.accountId || "") !== (store.input.creationMode === "social" ? store.input.accountId || "" : "") ||
    snapshot.contentType !== store.input.contentType));
});
// 上传与选择期间也锁住宿主写动作，避免资料晚到跨越一次条件保存。
watch(inputBusy, (value) => emit("busy-change", Boolean(value)), { immediate: true, flush: "sync" });
watch(runtime.selectedName, (value) => emit("account-name-change", value), { immediate: true });
watch(currentPlatformKey, (value) => emit("platform-key-change", value), { immediate: true });
watch(
  () => store.resetVersion,
  () => {
    link.value = "";
    generalContentTypeChosen.value = Boolean(readCreationLaunchPreset(route.query)?.contentType);
    customLength.value = false;
    accountPickerOpen.value = false;
  },
  { flush: "sync" }
);
watch(() => store.brief?.preview.input.sources.flatMap((source) => source.adoptionRequestId ? [source.adoptionRequestId] : []) ?? [],
  (adoptions, previous) => {
    if (adoptions.some((id) => !previous.includes(id))) inspirationOpen.value = false;
  });
watch(() => store.input.accountId, () => { customLength.value = false; });
watch(() => store.input.creationMode, () => {
  if (!store.head) {
    if (store.input.creationMode === "general" && !readCreationLaunchPreset(route.query)?.contentType)
      generalContentTypeChosen.value = false;
  }
}, { flush: "sync" });
watch(() => store.input.contentType, (contentType) => {
  if (!store.head && store.input.creationMode === "general" && contentType) {
    generalContentTypeChosen.value = true;
  }
}, { immediate: true, flush: "sync" });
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
  if (actionDisabled.value || (hasSelectedInspiration.value && !canRechooseLegacyDirection.value) || !selectedHotspot.value || (store.head && !canRechooseLegacyDirection.value)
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
  if (actionDisabled.value || (hasSelectedInspiration.value && !canRechooseLegacyDirection.value)
      || (store.head && !canRechooseLegacyDirection.value)
      || (legacyDirectionSource.value && channelItemId !== legacyDirectionSource.value.channelItemId)) return;
  emit("adopt-hotspot", { channelItemId });
}
function adoptSubscriptionDirection() {
  const candidate = subscriptionExpansion.candidate.value;
  const snapshot = subscriptionExpansion.snapshot.value;
  if (actionDisabled.value || (hasSelectedInspiration.value && !canRechooseLegacyDirection.value)
      || (store.head && !canRechooseLegacyDirection.value)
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
}
function selectInspirationHotspot(item: CreationHotspotItem) {
  if (actionDisabled.value || store.head || legacyDirectionSource.value || hasSelectedInspiration.value) return;
  emit("adopt-hotspot", { hotspotItemId: item.hotspotItemId });
}

function chooseContentType(value: string) {
  if (store.input.creationMode === "general") generalContentTypeChosen.value = true;
  runtime.changeContentType(value);
  if (isWechat.value && store.input.contentType === value) {
    const scene = capability.value?.records.find((item) => item.contentType === value
      && creativeSceneSelectable(item, capability.value));
    if (scene) runtime.chooseScene(scene.sceneKey);
  }
}
async function chooseAccountCard(account: typeof accounts.value[number]) {
  if (disabled.value || accountSelectingId.value) return;
  if (account.id === store.input.accountId) {
    accountPickerOpen.value = false;
    return;
  }
  if (store.head) {
    await router.push(creationLaunchPath(props.workspaceId, { mode: "social", accountId: account.id }));
    return;
  }
  accountSelectingId.value = account.id;
  accountSelectError.value = "";
  const selected = await runtime.chooseAccount(account);
  accountSelectingId.value = null;
  if (!selected) {
    accountSelectError.value = "账号读取失败，请重试";
    return;
  }
  accountPickerOpen.value = false;
}
function finishInput() {
  if (advanceGuidedInput().kind === "ready") emit("finish");
}
</script>

<template>
  <div class="creative-conditions" :class="{ 'creative-social-form': socialReady, 'creative-basic-form': socialReady && !showAdvanced }">
    <fieldset v-if="store.input.creationMode === 'general'" :disabled="disabled">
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

    <section v-if="isSocial && !store.input.accountId && !launchAccountId" class="creative-input-section">
      <h2>选择创作账号</h2>
      <AppButton :disabled="disabled" @click="openAccountPicker">选择平台与账号</AppButton>
    </section>
    <AppModal v-model:open="accountPickerOpen" title="切换账号" :width="1180" body-class="p-0" :footer="null">
      <CreationAccountPicker v-if="accountPickerOpen" class="creative-account-switcher"
        :runtime="accountDirectory" :context-key="`${workspaceId}:${identity}`"
        :disabled="disabled" :selected-account-id="store.input.accountId" :selection-error="accountSelectError"
        @select="chooseAccountCard" @manage="router.push('/settings?section=accounts')" />
    </AppModal>
    <section v-if="isSocial && launchAccountId && !store.input.accountId" class="creative-input-section" aria-label="读取所选账号">
      <p v-if="accountReadLoading" role="status">正在读取账号画像和默认值…</p>
      <p v-else-if="props.locked" role="status">正在恢复创作，请稍候…</p>
      <template v-else>
        <AppAlert v-if="runtime.accountSelectionError.value" type="error" :message="runtime.accountSelectionError.value" />
        <AppButton :disabled="disabled" @click="runtime.prefillLaunchAccount(launchAccountId)">重新读取账号</AppButton>
      </template>
    </section>
    <div v-if="socialReady" class="creative-preparation-toolbar">
    <section class="creative-social-account" aria-label="当前创作账号">
      <PlatformLogo v-if="selectedPlatformEntry" :entry="selectedPlatformEntry" />
      <div>
        <strong>{{ runtime.selectedName.value || '当前账号' }}</strong>
        <span>{{ currentPlatformLabel }}</span>
      </div>
    </section>
    <div v-if="!manualCreation" class="creative-mode-choice">
      <AppSegmented :value="professionalMode" :options="[{ label: '简易模式', value: false }, { label: '专业模式', value: true }]"
        role="group" aria-label="配置模式" @update:value="switchMode(Boolean($event))" />
      <AppModal v-model:open="switchDialog" title="切换到简易模式" description="本次专业设置将暂停使用，切回后可继续编辑。必须保留的事实和组图文案继续生效。" size="md">
        <template #footer><AppButton @click="switchDialog = false">保留专业模式</AppButton><AppButton type="primary" @click="pauseProfessional">切换到简易模式</AppButton></template>
      </AppModal>
    </div>
    </div>
    <div class="creative-preparation-layout" :class="{ 'is-social': socialReady }">

    <div class="creative-preparation-main">
    <section v-if="store.input.creationMode === 'general'"
      class="creative-input-section creative-content-type-section" aria-label="内容形式">
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2><AccountFieldLabel label="内容形式" required help="先确定最终要做的成品类型，后面的要求会按形式变化。" /></h2>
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
      v-if="socialReady"
      class="creative-input-section creative-content-type-section creative-social-content"
      aria-label="内容形式"
    >
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2><AccountFieldLabel label="内容形式" required
            :help="isWechat ? '公众号创作图文文章，贴图号创作图片和配文。' : '选择本次创作的内容形式，下面会显示对应的默认值。'" /></h2>
        </div>
      </div>
      <div class="creative-social-type-grid">
        <button v-for="option in socialContentCards" :key="option.value" type="button" class="studio-card-base studio-card-base--interactive"
          :class="{ 'studio-card-base--active': store.input.contentType === option.value,
            'studio-card-base--disabled': contentDisabled || Boolean(store.head) || option.disabled }"
          :disabled="contentDisabled || Boolean(store.head) || option.disabled"
          :aria-pressed="store.input.contentType === option.value"
          :title="option.description"
          @click="chooseContentType(option.value)">
          <component :is="option.icon" aria-hidden="true" />
          <strong>{{ option.label }}</strong>
          <span v-if="option.disabled">{{ option.unavailableReason }}</span>
        </button>
      </div>
      <label v-if="!isWechat && sceneOptions.length" class="creative-field creative-scene-field">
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
      v-if="socialReady
        || store.input.creationMode === 'general' && generalContentTypeChosen"
      class="creative-input-section creative-method-section"
      aria-label="创作方式">
      <div class="creative-section-heading">
        <div class="creative-title-with-help">
          <h2><AccountFieldLabel label="创作方式" required help="独立创作直接进入编辑器，其他方式按所选来源准备。" /></h2>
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
          class="studio-card-base studio-card-base--interactive"
          :class="{ 'studio-card-base--active': store.input.creationMethod === option.value,
            'studio-card-base--disabled': contentDisabled }"
          :disabled="contentDisabled"
          :aria-pressed="store.input.creationMethod === option.value"
          :title="methodDescription(option.value)"
          @click="selectMethod(option.value)"
        >
          <component :is="methodIcons[option.value]" aria-hidden="true" />
          <strong>{{ option.label }}</strong>
        </button>
      </div>
      <div v-if="store.input.creationMethod && !manualCreation" class="creative-method-input" :aria-label="methodInputTitle">
        <AccountFieldLabel :label="methodInputTitle" required
          :help="methodDescription(store.input.creationMethod)" />
        <AppAlert
          v-if="store.input.creationMethod && legacyDirectionSource && store.input.creationMethod === 'inspiration'"
          type="warning"
          :message="store.inputDirty
            ? '旧方向仅保留文字，未关联当时的候选。请先保存当前条件，再重新选择方向。'
            : '旧方向仍可继续使用。重新选择原灵感的方向会更新本次条件，不改变已生成内容；再次发散需确认额度。'"
        />
        <div v-if="store.input.creationMethod === 'inspiration' && (!hasSelectedInspiration || canRechooseLegacyDirection)" class="creative-row">
          <AppButton
            :disabled="contentDisabled || Boolean(legacyDirectionSource) && !canRechooseLegacyDirection
              || Boolean(store.head) && !canRechooseLegacyDirection"
            @click="runtime.openInspiration()"
          >{{ canRechooseLegacyDirection ? "重新选择方向" : "选择灵感" }}</AppButton
          >
        </div>
        <div v-if="store.input.creationMethod === 'inspiration'" class="grid gap-3" aria-label="已选灵感">
          <template v-for="(source, index) in store.input.sources" :key="`${source.kind}:${source.channelItemId || source.hotspotItemId || index}`">
            <InspirationSourceCard v-if="source.kind === 'inspiration'" :workspace-id="workspaceId" :source="source"
              :preview="source.hotspotItemId ? hotspots.items.find((item) => item.hotspotItemId === source.hotspotItemId)
                : inspiration.items.find((item) => item.itemId === source.channelItemId)">
              <template #actions>
                <AppTooltip title="移除来源引用">
                  <AppButton :icon="Trash2" size="icon" :disabled="contentDisabled" aria-label="移除来源引用"
                    @click="runtime.removeSource(index)" />
                </AppTooltip>
              </template>
            </InspirationSourceCard>
          </template>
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
        <ul v-if="store.input.creationMethod && store.input.sources?.some((source) => store.input.creationMethod !== 'inspiration' || source.kind !== 'inspiration')" class="creative-source-list">
          <template v-for="(source, index) in store.input.sources"
            :key="`${source.kind}:${source.url || source.channelItemId || source.hotspotItemId || source.materialAssetId || source.materialStorageKey || index}`">
          <li v-if="store.input.creationMethod !== 'inspiration' || source.kind !== 'inspiration'">
            <span v-if="source.kind === 'link' && source.label">
              {{ source.label }}（自填标签） · {{ source.url }}
            </span>
            <span v-else>{{ source.label || source.url || `灵感 ${source.channelItemId || source.hotspotItemId || ""}` }}</span>
            <label v-if="source.kind === 'material' || source.kind === 'text'" class="creative-field">
              <AccountFieldLabel label="资料用途" :required="store.input.creationMethod === 'material'" help="说明这份资料是事实依据、参考案例还是视觉参考。" />
              <AppSelect :options="CREATIVE_SOURCE_ROLE_OPTIONS" :value="source.role ?? ''" :disabled="contentDisabled"
                :aria-label="`资料 ${index + 1} 用途`" :aria-required="store.input.creationMethod === 'material'" @change="runtime.changeSourceRole(index, $event)" />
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
          </template>
        </ul>
        <label class="creative-field">
          <AccountFieldLabel label="创作想法" :help="store.input.contentType === 'image' ? '写下画面想法，标题和配文可在下方单独填写。' : '补充一个读者会问的问题，或你对这件事的判断。已有方向可以直接沿用。'" />
          <AppTextarea
            :value="store.input.intent"
            :disabled="contentDisabled"
            :maxlength="8000"
            :rows="4"
            aria-label="创作想法"
            :placeholder="methodIntentPlaceholder"
            @update:value="store.changeInput({ intent: $event })"
          />
        </label>
      </div>
      <div class="creative-method-review"><slot name="review" /></div>
    </section>
    </div>

    <div v-if="!manualCreation && (socialReady && store.input.contentType || store.input.creationMode === 'general' && generalContentTypeChosen)"
      class="creative-preparation-factors" aria-label="本次采用的创作条件">
      <section class="creative-factor-card" aria-label="本次创作规格">
        <div class="creative-section-heading">
          <h2>创作设置</h2>
          <AppButton type="text" size="icon" :icon="RotateCcw" aria-label="还原创作设置" title="还原设置，保留本次事实和组图文案"
            :disabled="contentDisabled || !defaultsOverridden" @click="restoreDefaults" />
        </div>
        <AppAlert v-if="specificationIssue" type="warning" :message="specificationIssue" />
        <AppButton v-if="invalidLegacyParagraphs" type="link" :disabled="contentDisabled"
          @click="store.changeInput({ requirements: { ...store.input.requirements, paragraphCount: 0 } })">取消无效段落限制</AppButton>
        <div v-if="showAdvanced || store.input.requirements?.mustPreserve?.length" class="space-y-3" role="group" aria-label="本次画像">
          <h3 v-if="showAdvanced" class="text-base font-semibold">本次画像</h3>
          <div class="grid items-start gap-4 md:grid-cols-2">
            <label v-if="showAdvanced" class="creative-field"><AccountFieldLabel label="目标读者" /><AppAutoComplete :value="store.input.requirements?.audience ?? store.profile?.profile.audience ?? ''" :options="ACCOUNT_PROFILE_OPTIONS.audience.map(value => ({label: value, value}))" :disabled="contentDisabled" :maxlength="4000" aria-label="本次目标受众" @update:value="runtime.changeRequirement('audience', $event)" /></label>
            <label v-if="showAdvanced" class="creative-field"><AccountFieldLabel label="表达语气" /><AppAutoComplete :value="toneValue" :options="toneOptions" :disabled="contentDisabled" :maxlength="1000" placeholder="沿用账号默认" aria-label="本次表达语气" @update:value="runtime.changeRequirement('tone', $event)" /></label>
            <label v-if="showAdvanced" class="creative-field md:col-span-2"><AccountFieldLabel label="固定称呼和用词" /><AppTextarea :value="splitTailConfigNotes(effectiveNotes).body" :disabled="contentDisabled" :rows="2" :maxlength="8000" aria-label="本次固定称呼和用词" @update:value="saveNotes([$event, splitTailConfigNotes(effectiveNotes).tail].filter(Boolean).join('\n'))" /></label>
            <label class="creative-field md:col-span-2">
              <AccountFieldLabel label="本次必须保留的事实" help="每行一条，最多 500 字。与账号要求一起保留，切换模式或还原设置也会沿用。" />
              <AppTextarea :value="store.input.requirements?.mustPreserve?.join('\n') ?? ''"
                :disabled="contentDisabled" :rows="2" :maxlength="8000" aria-label="本次必须保留的事实"
                placeholder="例如，20:30 停止入馆" @update:value="changePreservedFacts" />
              <span v-if="store.profile?.profile.constraints.mustPreserve.length" class="text-xs leading-5 text-studio-secondary">账号另有 {{ store.profile.profile.constraints.mustPreserve.length }} 条长期要求，生成前可在创作条件中核对。</span>
            </label>
          </div>
        </div>
        <h3 v-if="showAdvanced" class="mt-5 text-base font-semibold">{{ store.input.contentType === 'article' ? '文章设置' : '图片设置' }}</h3>
        <div class="creative-common-settings">
          <template v-if="store.input.contentType === 'article'">
            <div class="creative-field" :class="{ 'creative-field-wide': !showAdvanced }">
              <AccountFieldLabel label="文章篇幅" help="沿用账号默认，可调整本次目标篇幅。" />
              <div v-if="!showAdvanced" class="creative-length-options" role="group" aria-label="文章篇幅">
                <AppButton v-for="option in articleLengthOptions" :key="option.value"
                  :aria-pressed="selectedLength === option.value"
                  :disabled="contentDisabled" @click="chooseLength(option.value)">{{ option.label }}</AppButton>
              </div>
              <AppSelect v-else :value="selectedLength" :options="articleLengthOptions"
                :disabled="contentDisabled" aria-label="文章篇幅" @change="chooseLength" />
              <AppInputNumber v-if="selectedLength === 'custom'" :value="targetWords" :min="1" :max="100000" :precision="0"
                :disabled="contentDisabled" aria-label="自定义字数" @update:value="customLength = true; changeArticleNumber('targetWords', $event)" />
            </div>
            <div v-if="showAdvanced" class="creative-field creative-writing-field">
              <AccountFieldLabel label="文章写法" help="选择写法，或填写自己的提纲；自动安排会取消账号固定写法。" />
              <ArticleWritingEditor :value="writingOverride" :inherited="inheritedWriting" :disabled="contentDisabled" @update:value="changeWriting" />
            </div>
            <label class="creative-field"><AccountFieldLabel label="正文配图数量" help="规划正文插图位置，不含封面；0 表示不配图。" /><AppInputNumber :value="store.input.requirements?.articleImageCount ?? creationDefaults.article?.imageCount" :min="0" :max="20" :precision="0" placeholder="按内容安排" aria-label="正文配图数量" :disabled="contentDisabled" @update:value="store.changeInput({requirements: {...store.input.requirements, articleImageCount: $event}})" /></label>
            <div v-if="showAdvanced" class="creative-field"><AccountFieldLabel label="段落目标" /><div class="flex items-center gap-2">
              <AppSelect :value="store.input.requirements?.paragraphCount == null ? 'default' : store.input.requirements.paragraphCount === 0 ? 'auto' : 'fixed'" :disabled="contentDisabled" aria-label="段落安排"
                :options="[{value:'default',label:creationDefaults.article?.paragraphCount ? `沿用默认 · ${creationDefaults.article.paragraphCount} 段` : '沿用默认 · 自动分段'},{value:'auto',label:'自动分段'},{value:'fixed',label:'指定段数'}]" @update:value="store.changeInput({requirements:{...store.input.requirements,paragraphCount:$event === 'default' ? null : $event === 'auto' ? 0 : creationDefaults.article?.paragraphCount || 1}})" />
              <AppInputNumber v-if="store.input.requirements?.paragraphCount" :value="store.input.requirements.paragraphCount" :min="1" :max="500" :precision="0" aria-label="指定段数" :disabled="contentDisabled" @update:value="store.changeInput({requirements:{...store.input.requirements,paragraphCount:$event}})" />
            </div></div>
            <label v-if="showAdvanced" class="creative-field"><AccountFieldLabel label="来源呈现" /><AppAutoComplete :value="store.input.requirements?.mediaPreferences?.text?.referenceStyle ?? store.profile?.profile.mediaPreferences?.text?.referenceStyle ?? ''" :options="referenceOptions" :disabled="contentDisabled" :maxlength="1000" placeholder="按内容决定" aria-label="来源呈现" @update:value="store.changeInput({requirements:{...store.input.requirements,mediaPreferences:{...store.input.requirements?.mediaPreferences,text:{...store.input.requirements?.mediaPreferences?.text,referenceStyle:$event}}}})" /></label>
          </template>
          <template v-else-if="store.input.contentType === 'image'">
            <label class="creative-field">
              <AccountFieldLabel label="图片数量" />
              <AppInputNumber :value="imageControlDefaults.imageCount" :min="1" :max="20" :precision="0" :disabled="contentDisabled"
                aria-label="图片数量" @update:value="changeImageCount" />
            </label>
            <label class="creative-field">
              <AccountFieldLabel label="图片尺寸" help="沿用账号画幅，也可选择当前可用尺寸。" />
              <AppSelect :value="selectedImageSize" :options="imageCanvasOptions" :disabled="contentDisabled || imageCanvasLoading || !imageCanvases.length"
                aria-label="图片尺寸和比例" @change="runtime.chooseImageCanvas" />
            </label>
            <label v-if="showAdvanced" class="creative-field">
              <AccountFieldLabel label="画面风格" help="只影响本次画面表达。" />
              <AppAutoComplete :value="mediaValue(mediaFields[0]!)" :options="mediaOptions(mediaFields[0]!)" :disabled="contentDisabled"
                :maxlength="1000" placeholder="沿用账号默认" aria-label="本次画面风格" @update:value="changeMedia(mediaFields[0]!, $event)" />
            </label>
            <label v-if="showAdvanced" class="creative-field creative-field-wide">
              <AccountFieldLabel label="画面构图" />
              <AppAutoComplete :value="mediaValue(mediaFields[1]!)" :options="mediaOptions(mediaFields[1]!)" :disabled="contentDisabled"
                :maxlength="1000" :placeholder="mediaFields[1]!.placeholder" aria-label="本次画面构图" @update:value="changeMedia(mediaFields[1]!, $event)" />
            </label>
          </template>
        </div>
        <GalleryPlanEditor v-if="store.input.contentType === 'image'"
          :count="imageControlDefaults.imageCount" :value="store.input.requirements?.galleryPlan ?? null"
          :disabled="contentDisabled" @update:value="setGalleryPlan" />
        <div v-if="store.input.contentType === 'image' && (imageCanvasLoading || imageCanvasError)" class="creative-canvas-status" role="status">
          {{ imageCanvasLoading ? '正在读取可用尺寸…' : imageCanvasError }}
          <AppButton v-if="imageCanvasError" type="link" :disabled="contentDisabled" @click="runtime.refreshImageCanvases()">重新读取尺寸</AppButton>
        </div>
        <AppAlert v-if="store.input.contentType === 'image' && imageCanvasNeedsSelection && imageCanvases.length"
          type="warning" message="账号默认画幅暂不可用，请选择本次图片尺寸。" />
        <div v-if="store.input.contentType === 'article' && (wechatArticle || showAdvanced)" class="creative-tail-fields" role="group" aria-label="文末附加">
          <h3 v-if="showAdvanced" class="text-base font-semibold">文末设置</h3>
          <div class="creative-tail-options">
            <div v-if="wechatArticle" class="creative-tail-group">
              <div class="creative-tail-option">
              <span>关注提醒</span>
              <AppSwitch :checked="tailConfig.followEnabled" :disabled="contentDisabled" aria-label="关注提示" @update:checked="changeTailConfig({ followEnabled: $event })" />
              </div>
              <label v-if="tailConfig.followEnabled" class="creative-field">
                <AccountFieldLabel label="关注文案" />
                <AppInput :value="tailConfig.followText" :disabled="contentDisabled" :maxlength="1000"
                  aria-label="关注提示文案" :placeholder="defaultFollowText" @update:value="changeTailConfig({ followText: $event })" />
              </label>
            </div>
            <div v-if="showAdvanced" class="creative-tail-group">
              <div class="creative-tail-option">
              <span>风险提示</span>
              <AppSelect :value="tailConfig.riskMode" :options="TAIL_RISK_MODE_OPTIONS" :disabled="contentDisabled" aria-label="风险提示" @update:value="changeTailConfig({ riskMode: normalizeTailRiskMode($event) })" />
              </div>
              <label v-if="tailConfig.riskMode !== 'off'" class="creative-field">
                <AccountFieldLabel label="风险文案" />
                <AppInput :value="tailConfig.riskText" :disabled="contentDisabled" :maxlength="1000"
                  aria-label="风险提示文案" placeholder="留空自动拟写" @update:value="changeTailConfig({ riskText: $event })" />
              </label>
            </div>
          </div>
        </div>
      </section>
    </div>
    </div>
    <div class="creative-input-step-actions">
      <div v-if="saveState === 'error'" class="creative-save-feedback" role="alert">
        <p class="creative-step-error">{{ saveError || '保存失败，当前输入仍保留' }}</p>
        <AppButton type="link" size="small" :disabled="disabled" @click="emit('save')">重试保存</AppButton>
      </div>
      <p id="creative-input-issue" class="sr-only" aria-live="polite">{{ inputIssue }}</p>
      <AppTooltip :title="inputIssue" as-child>
        <span class="creative-primary-action-wrap" :tabindex="inputIssue ? 0 : undefined" aria-describedby="creative-input-issue">
          <AppButton class="creative-primary-action" type="primary" :icon="isSocial && !manualCreation ? Sparkles : undefined"
            :disabled="disabled || actionLocked || Boolean(inputIssue)" @click="finishInput">{{ isSocial && !manualCreation ? 'AI创作' : '进入编辑器' }}</AppButton>
        </span>
      </AppTooltip>
    </div>
    <AppModal v-model:open="inspirationOpen"
      title="选择灵感"
      :width="1100" body-class="creative-inspiration-modal-body" :footer="null">
      <InspirationPicker v-if="!legacyDirectionSource && !inspectingInspiration"
        :workspace-id="workspaceId" :navigation="inspirationNavigation" :subscriptions="inspiration.items"
        :hotspots="hotspots.items" :filters="hotspotFilters" :filter-error="hotspotFilterError"
        :industry="hotspotIndustry" :channel="hotspotChannel" :keyword="inspirationQuery"
        :loading="inspirationLoading" :error="inspirationError"
        :has-more="inspirationTab === 'subscription' ? inspiration.hasMore : hotspots.hasMore"
        :disabled="actionDisabled || Boolean(store.head)"
        @navigate="runtime.navigateInspiration" @filter="runtime.filterHotspots"
        @search="inspirationQuery = $event; runtime.searchInspiration()"
        @retry-filters="runtime.loadHotspotFilters()"
        @retry="inspirationTab === 'subscription' ? runtime.loadInspiration(Boolean(inspiration.items.length))
          : runtime.loadHotspots(Boolean(hotspots.items.length))"
        @load-more="inspirationTab === 'subscription' ? runtime.loadInspiration(true) : runtime.loadHotspots(true)"
        @select-subscription="adoptSubscription($event.itemId)" @select-hotspot="selectInspirationHotspot" />
      <div v-else class="creative-conditions creative-picker-scroll creative-inspiration-detail">
        <p v-if="launchHotspotLoading" role="status">正在核对原热点</p>
        <p v-else-if="launchHotspotError" role="status">{{ launchHotspotError }}</p>
        <div v-if="legacyDirectionSource && legacyDirectionSource.hotspotItemId && legacyDirectionSource.channelItemId"
          class="creative-row" role="group" aria-label="灵感来源">
          <AppButton
            :type="inspirationTab === 'subscription' ? 'primary' : 'default'"
            :disabled="inspirationLoading || Boolean(legacyDirectionSource && !legacyDirectionSource.channelItemId)"
            @click="runtime.chooseInspirationTab('subscription')"
          >我的订阅</AppButton>
          <AppButton
            :type="inspirationTab === 'hotspot' ? 'primary' : 'default'"
            :disabled="inspirationLoading || Boolean(legacyDirectionSource && !legacyDirectionSource.hotspotItemId)"
            @click="runtime.chooseInspirationTab('hotspot')"
          >全部热榜</AppButton>
        </div>
        <AppButton v-if="inspectingInspiration && !legacyDirectionSource" type="link" :icon="ArrowLeft"
          :disabled="disabled || expansionBusy" @click="returnToInspirationList">返回灵感列表</AppButton>
        <section v-if="inspirationTab === 'subscription'
          && selectedSubscription" class="creative-input-section">
          <h3>{{ selectedSubscription.title }}</h3>
          <p class="creative-factor-help">可以直接采用来源，再填写自己的切入点；需要更多思路时，再生成创作方向。</p>
          <AppButton v-if="!legacyDirectionSource" type="primary" :disabled="actionDisabled || Boolean(store.head)"
            @click="adoptSubscription(selectedSubscription.itemId)">使用这个来源</AppButton>
          <label class="grid gap-2">
            <span>方向要求（可选）</span>
            <AppTextarea v-model:value="subscriptionRequirements" :maxlength="2000" :rows="2"
              :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection" />
          </label>
          <p v-if="subscriptionContextChanged" role="status">
            本轮方向使用的创作条件已与当前不同。已有方向会保留，采用前请重新核对。
          </p>
          <p v-if="subscriptionExpansion.contextUnavailable.value" class="creative-factor-help">这轮历史方向未记录完整创作条件，请人工核对后采用。</p>
          <SubscriptionExpansionPanel :runtime="subscriptionExpansion"
            :locked="actionDisabled || Boolean(store.head) && !canRechooseLegacyDirection" />
          <template v-if="subscriptionExpansion.candidate.value">
            <AppTextarea v-model:value="subscriptionAngle" :maxlength="4000"
              :disabled="disabled || Boolean(store.head) && !canRechooseLegacyDirection" aria-label="调整订阅创作方向" />
            <AppButton :disabled="actionDisabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSubscriptionDirection">
              采用所选方向
            </AppButton>
          </template>
        </section>
        <section v-if="inspirationTab === 'hotspot' && selectedHotspot" class="creative-input-section">
          <h3>{{ selectedHotspot.title }}</h3>
          <p class="creative-factor-help">热点事实与创作方向分别保留。可直接采用热点，也可生成方向后选择采用。</p>
          <p v-if="expansionContextChanged" role="status">
            本轮方向使用的创作条件已与当前不同。已有方向会保留，采用前请重新核对。
          </p>
          <div v-if="!legacyDirectionSource && launchHotspotAngle && !hotspotManagedExpansion.requestId.value && !selectedCandidateId">
            <p>旧链接中的方向由用户核对后采用，不代表系统已采用过发散候选。</p>
            <AppTextarea v-model:value="userAngle" :maxlength="4000"
              aria-label="旧链接创作方向" placeholder="核对并调整这个方向" />
          </div>
          <div v-if="!legacyDirectionSource" class="creative-row">
            <AppButton type="primary" :disabled="actionDisabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSelectedHotspot(false)">使用这个热点</AppButton>
          </div>
          <p v-if="hotspotManagedExpansion.contextUnavailable.value" class="creative-factor-help">这轮历史方向未记录完整创作条件，请人工核对后采用。</p>
          <SubscriptionExpansionPanel :runtime="hotspotManagedExpansion"
            :locked="actionDisabled || Boolean(store.head) && !canRechooseLegacyDirection" />
          <template v-if="hotspotManagedExpansion.snapshot.value?.status === 'completed' && hotspotManagedExpansion.candidate.value">
            <AppTextarea v-model:value="userAngle" :maxlength="4000"
              aria-label="调整创作方向" placeholder="可选：用自己的话调整这个方向" />
            <AppButton :disabled="actionDisabled || Boolean(store.head) && !canRechooseLegacyDirection"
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
            <AppButton :disabled="actionDisabled || Boolean(store.head) && !canRechooseLegacyDirection"
              @click="adoptSelectedHotspot(true)">
              采用所选方向
            </AppButton>
          </template>
        </section>
      </div>
    </AppModal>
  </div>
</template>
