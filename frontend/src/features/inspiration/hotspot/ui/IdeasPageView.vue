<script setup lang="ts">
import { computed, ref, watch, type ComponentPublicInstance } from "vue";
import {
  ArrowUpRight,
  Check,
  ChevronDown,
  ChevronUp,
  ExternalLink,
  Flame,
  Heart,
  HelpCircle,
  Newspaper,
  RefreshCw,
  Search,
  Sparkles,
  Users,
} from "lucide-vue-next";

import {
  AppAlert,
  AppButton,
  AppDateTimePicker,
  AppInput,
  AppInputNumber,
  AppModal,
  AppSkeleton,
  AppTextarea,
  AppTooltip,
} from "@/shared/ui";
import type { InspirationIdea } from "@/entities/inspiration";
import type { CreationContentType } from "@/entities/content";
import type { CreationMode, CreativeRequirements } from "@/features/content/creation";
import { PlatformAvatar } from "@/entities/platform";
import { appMessage } from "@/shared/lib/notification";
import type { CreationAccountSuggestion } from "../../api/creation-subscription.api";
import { useSubscriptionExpansionRuntime } from "../../model/runtime/useSubscriptionExpansionRuntime";
import SubscriptionExpansionPanel from "../../ui/SubscriptionExpansionPanel.vue";
import type {
  HotspotDetailChannelOccurrence,
  HotspotExpansionItem,
} from "../api";
import InspirationContentRenderer from "../../ui/content/InspirationContentRenderer.vue";
import SubscriptionContentStatus from "../../ui/content/SubscriptionContentStatus.vue";
import { hotspotSortFilterKey } from "../model/runtime/useIdeasPageRuntime";
import type {
  HotspotExpansionSelectAction,
  HotspotArticleReferenceAction,
  IdeasChannelOption,
  IdeasFilterOption,
} from "../model/runtime/useIdeasPageRuntime";
import type { IdeasState } from "../model/types";
import { HOTSPOT_FILTER_GROUPS, type HotspotFilterGroup } from "../model/hotspotViewConfig";
import {
  createHotspotDisplayItem,
  formatDetailRank,
  formatDetailTime,
  formatFullDateTime,
  formatRawMetricValue,
  HOTSPOT_DETAIL_SUMMARY_EXPAND_THRESHOLD,
  localizeRawMetricText,
  rawMetricUsesSectionLabel,
  trendStatusLabel,
  type HotspotDisplayItem,
} from "../model/hotspot-display";
import {
  buildTrendChart,
  formatTrendMetric,
  TREND_CHART_HEIGHT,
  TREND_CHART_PADDING,
  TREND_CHART_WIDTH,
} from "../model/hotspot-trend-chart";
import HotspotCover from "./HotspotCover.vue";
import BoundedVirtualFeed from "../../ui/feed/BoundedVirtualFeed.vue";

type ChannelOption = IdeasChannelOption;

export interface HotspotAdoptionAction {
  hotspotItemId: string;
  sessionId?: string;
  candidateId?: string;
  accountId?: string;
  creationMode: CreationMode;
  contentType: CreationContentType;
  userAngle: string;
  requirements?: CreativeRequirements;
}

/** 本版有可用工作区的输出形式；来源类型和推荐形式均不限制这两个选项。 */
const CREATION_FORMS: { key: CreationContentType; label: string }[] = [
  { key: "article", label: "图文" },
  { key: "image", label: "图片" },
];
/** 两个入口共享同一个 Brief，社交账号在创作工作区从真实账号目录选择。 */
const CREATION_MODES: { key: CreationMode; label: string }[] = [
  { key: "general", label: "通用创作" },
  { key: "social", label: "社交媒体创作" },
];

interface IdeaColumnItem {
  item: InspirationIdea;
  index: number;
}


const props = defineProps<{
  activeChannel: string;
  activeIndustry: string;
  activePlatform: string;
  activeSort: string;
  channelOptions: ChannelOption[];
  hasItems: boolean;
  heatLabel: (item: InspirationIdea) => string;
  heatSourceLabel: (item: InspirationIdea) => string;
  ideaColumns: IdeaColumnItem[][];
  ideaImage: (item: InspirationIdea) => string;
  ideaTags: (item: InspirationIdea) => string[];
  ideaTime: (item: InspirationIdea) => string;
  ideaTitle: (item: InspirationIdea) => string;
  ideaUrl: (item: InspirationIdea) => string;
  industryOptions: IdeasFilterOption[];
  platformFollowAvailable?: boolean;
  platformFollowed?: boolean;
  platformFollowLabel?: string;
  platformFollowLoading?: boolean;
  publishedEnd: string;
  publishedStart: string;
  searchKeyword: string;
  sourceLabel: (item: InspirationIdea) => string;
  state: IdeasState;
  platformOptions: ChannelOption[];
  adoptionBusy?: boolean;
  accountRecommendations?: CreationAccountSuggestion[];
  accountRecommendationBusy?: boolean;
  accountRecommendationError?: string;
  workspaceId: string;
  identity: string;
  authenticated: boolean;
  writable: boolean;
}>();

const emit = defineEmits<{
  (event: "close-hotspot-detail"): void;
  (event: "open-idea", item: InspirationIdea): void;
  (event: "open-hotspot-expansion", item: InspirationIdea): void;
  (event: "open-hotspot-detail", item: InspirationIdea, rankScope: "global" | "channel"): void;
  (event: "select-hotspot-source", channelItemId: string | number): void;
  (event: "fetch-hotspot-source-content", channelItemId: string | number): void;
  (event: "preview-hotspot-article", payload?: HotspotArticleReferenceAction): void;
  (event: "refresh-hotspots"): void;
  (event: "select-hotspot-expansion-item", payload: HotspotExpansionSelectAction): void;
  (event: "adopt-hotspot", payload: HotspotAdoptionAction): void;
  (event: "window-change", keys: Array<string | number>): void;
  (event: "set-loader-element", element: HTMLElement | null): void;
  (event: "switch-channel", key: string): void;
  (event: "switch-industry", key: string): void;
  (event: "switch-platform", key: string): void;
  (event: "switch-sort", key: string): void;
  (event: "toggle-platform-follow"): void;
  (event: "submit-search", payload: { end: string; keyword: string; start: string }): void;
}>();

const selectedFilters = ref<Record<string, string>>({});
const draftPublishedEnd = ref(props.publishedEnd);
const draftPublishedStart = ref(props.publishedStart);
const draftSearchKeyword = ref(props.searchKeyword);
const topicModalOpen = ref(false);
const selectedItem = ref<HotspotDisplayItem | null>(null);
const selectedExpansionItemId = ref("");
const selectedCreationType = ref<CreationContentType>("article");
const selectedMode = ref<CreationMode>("general");
const selectedAccountId = ref("");
const creationBrief = ref("");
const audience = ref("");
const writingStyle = ref("");
const notes = ref("");
const widthPx = ref<number | null>(null);
const heightPx = ref<number | null>(null);
const restoredRequirements = ref("");
const expansionRequirements = computed(() => {
  if (!audience.value && !writingStyle.value && !creationBrief.value &&
      notes.value && notes.value === restoredRequirements.value) return notes.value;
  return [
    audience.value.trim() && `目标受众：${audience.value.trim()}`,
    writingStyle.value.trim() && `表达风格：${writingStyle.value.trim()}`,
    notes.value.trim() && `本次要求：${notes.value.trim()}`,
    creationBrief.value.trim() && `我的角度：${creationBrief.value.trim()}`,
  ].filter(Boolean).join("\n");
});
const managedExpansion = useSubscriptionExpansionRuntime({
  sourceKind: "hotspot",
  workspaceId: computed(() => props.workspaceId),
  identity: computed(() => props.identity),
  authenticated: computed(() => props.authenticated),
  writable: computed(() => props.writable),
  sourceId: computed(() => String(selectedItem.value?.original.id ?? "")),
  creationMode: selectedMode,
  accountId: selectedAccountId,
  contentType: selectedCreationType,
  userRequirements: expansionRequirements,
  onRestoreSource: (itemId, title) => {
    const existing = props.ideaColumns.flat().find(({ item }) => String(item.id) === itemId)?.item;
    const original = existing ?? { id: itemId, title: title || "恢复原热点" };
    selectedItem.value = createHotspotDisplayItem(original, 0, props);
    topicModalOpen.value = true;
    emit("open-hotspot-expansion", original);
  },
});
const managedContextChanged = computed(() => {
  const snapshot = managedExpansion.snapshot.value;
  return Boolean(snapshot && (snapshot.creationMode !== selectedMode.value ||
    (snapshot.accountId || "") !== (selectedMode.value === "social" ? selectedAccountId.value : "") ||
    snapshot.contentType !== selectedCreationType.value ||
    snapshot.userRequirements !== expansionRequirements.value));
});
const dimensionsInvalid = computed(() =>
  selectedCreationType.value === "image" &&
  ((widthPx.value == null) !== (heightPx.value == null) ||
    [widthPx.value, heightPx.value].some((size) =>
      size != null && (!Number.isInteger(size) || size < 1 || size > 16384)))
);
const hotspotTrendHoverIndex = ref<number | null>(null);
const hotspotDetailSummaryExpanded = ref(false);
const activeFilterGroups = computed<HotspotFilterGroup[]>(() =>
  HOTSPOT_FILTER_GROUPS.map((group) => {
    if (!["platform", "channel", "industry"].includes(group.key)) return group;
    const sourceOptions =
      group.key === "platform"
        ? props.platformOptions
        : group.key === "channel"
          ? props.channelOptions
          : props.industryOptions;
    const dynamicOptions = sourceOptions
      .map((item) => ({
        key: item.key,
        label: item.label,
        platformLogoUrl: group.key === "platform" ? item.platformLogoUrl : "",
      }))
      .filter((item) => item.key && item.label);
    return {
      ...group,
      options: dynamicOptions.length ? dynamicOptions : [{ key: "all", label: "全部" }],
    };
  })
);

const currentExpansion = computed(
  () =>
    props.state.hotspotExpansions.find((item) => item.items.length > 0) ||
    props.state.hotspotExpansions[0] ||
    null
);
const currentExpansionItems = computed<HotspotExpansionItem[]>(() => currentExpansion.value?.items || []);
const selectedExpansionItem = computed(
  () =>
    currentExpansionItems.value.find((item) => expansionItemKey(item) === selectedExpansionItemId.value) ||
    currentExpansionItems.value[0] ||
    null
);
const hotspotDetail = computed(() => props.state.hotspotDetail);
const hotspotDetailItem = computed(() => hotspotDetail.value?.item);
const hotspotDetailTitle = computed(() =>
  String(
    selectedHotspotSource.value?.title
      || hotspotDetailItem.value?.displayTitle
      || hotspotDetailItem.value?.title
      || "热点详情"
  ).trim()
);
const hotspotDetailSummary = computed(() => {
  const title = hotspotDetailTitle.value;
  const summary = String(
    selectedHotspotSource.value?.title
      ? selectedHotspotSource.value.summary || ""
      : hotspotDetailItem.value?.summary || ""
  ).trim();
  if (!summary || summary === title) return "";
  return summary;
});
const hotspotDetailSummaryCanExpand = computed(
  () => hotspotDetailSummary.value.length > HOTSPOT_DETAIL_SUMMARY_EXPAND_THRESHOLD
);
const hotspotDetailSource = computed(() =>
  String(hotspotDetailItem.value?.channelName || hotspotDetailItem.value?.platformName || hotspotDetailItem.value?.source || "热点来源")
);
const hotspotDetailDisplayItem = computed<HotspotDisplayItem | null>(() => {
  const item = hotspotDetailItem.value;
  if (!item) return null;
  const matched = newsItems.value.find((candidate) => candidate.id === String(item.id || ""));
  return toHotspotDisplayItem({
    ...(matched?.original || {}),
    ...item,
    heatRankNo: matched?.original?.heatRankNo ?? item.heatRankNo,
    rankNo: matched?.original?.rankNo ?? item.rankNo,
  } as InspirationIdea, 0);
});
const hotspotDetailContextItem = computed(() => hotspotDetailDisplayItem.value || selectedItem.value);
const hotspotDetailIndustryLabels = computed(() => {
  const labels = (hotspotDetail.value?.industries || [])
    .map((industry) => String(industry.label || industry.key || "").trim())
    .filter(Boolean);
  return labels.length ? labels : hotspotDetailDisplayItem.value?.industryLabels || [];
});
const hotspotDetailPublishedLabel = computed(() => {
  const item = hotspotDetail.value?.item;
  if (!item) return "";
  const label =
    hotspotDetailDisplayItem.value?.publishedLabel ||
    formatFullDateTime(item.publishedAt || item.firstSeenAt);
  return label === "未记录" ? "" : label;
});
const hotspotSources = computed(() => hotspotDetail.value?.channelOccurrences || []);
const selectedHotspotSource = computed(() => {
  const selectedId = String(props.state.hotspotSourceItemId || "");
  return hotspotSources.value.find((source) => String(source.id || "") === selectedId)
    || hotspotSources.value[0]
    || null;
});
const hotspotDetailActivePlatformLabel = computed(() =>
  String(
    selectedHotspotSource.value?.platformName
      || selectedHotspotSource.value?.platformKey
      || hotspotDetailContextItem.value?.platformLabel
      || hotspotDetailSource.value
  )
);
const hotspotDetailActivePlatformLogoUrl = computed(() =>
  selectedHotspotSource.value
    ? selectedHotspotSource.value.platformLogoUrl || ""
    : hotspotDetailContextItem.value?.platformLogoUrl || ""
);
const hotspotDetailActiveChannelLabel = computed(() =>
  String(
    selectedHotspotSource.value?.channelName
      || hotspotDetailContextItem.value?.channelLabel
      || hotspotDetailItem.value?.channelName
      || "热榜"
  )
);
// 封面属于热点的代表来源；切到其他平台来源时改用该平台 logo，避免图文错位。
const hotspotDetailActiveCoverUrl = computed(() => {
  const source = selectedHotspotSource.value;
  const coverUrl = hotspotDetailDisplayItem.value?.coverUrl || "";
  if (!source) return coverUrl;
  const sourcePlatform = String(source.platformName || "").trim();
  return sourcePlatform && sourcePlatform === hotspotDetailDisplayItem.value?.platformLabel ? coverUrl : "";
});
const hotspotSourceCountText = computed(() => {
  const sourceCount = hotspotSources.value.length;
  if (!sourceCount) return "暂无来源";
  const platformCount = new Set(
    hotspotSources.value.map((source) => String(source.platformKey || source.platformName || source.id || ""))
  ).size;
  return platformCount > 1
    ? `${sourceCount} 个来源 · ${platformCount} 个平台共振`
    : `${sourceCount} 个来源`;
});
const selectedHotspotSourceRawHeat = computed(() =>
  selectedHotspotSource.value ? hotspotSourceRawHeatText(selectedHotspotSource.value) : "未记录"
);
const hotspotSourceAuthor = computed(() => {
  const author = String(props.state.hotspotSourceDetail?.author || "").trim();
  return ["", "unknown", "未知"].includes(author.toLowerCase()) ? "" : author;
});
const hotspotSourcePublishedAt = computed(() => formatFullDateTime(
  props.state.hotspotSourceDetail?.publishedTime
    || selectedHotspotSource.value?.firstSeenAt
));
const hotspotTrend = computed(() => props.state.hotspotTrend);
const hotspotTrendRankLabel = computed(() =>
  hotspotTrend.value?.rankScope === "channel" ? "平台排名" : "全网排名"
);
const hotspotTrendPoints = computed(() => {
  const points = hotspotTrend.value?.points || [];
  return points.length ? points : [];
});
const hotspotTrendChart = computed(() => buildTrendChart(hotspotTrendPoints.value));
const hotspotTrendHoverPoint = computed(() => {
  const index = hotspotTrendHoverIndex.value;
  return index === null ? null : hotspotTrendChart.value.points[index] || null;
});
const hotspotTrendHoverStyle = computed(() => {
  const point = hotspotTrendHoverPoint.value;
  if (!point) return {};
  const left = Math.min(Math.max((point.x / TREND_CHART_WIDTH) * 100, 14), 86);
  const top = Math.min(Math.max((point.y / TREND_CHART_HEIGHT) * 100, 8), 92);
  return {
    left: `${left}%`,
    top: `${top}%`,
  };
});
const hotspotTrendHoverPlacement = computed(() => {
  const point = hotspotTrendHoverPoint.value;
  return point && point.y < TREND_CHART_HEIGHT * 0.38 ? "is-below" : "is-above";
});
const hotspotTrendPeak = computed(() => {
  const values = hotspotTrendChart.value.points.map((point) => point.value);
  return values.length ? Math.max(...values) : 0;
});
const hotspotTrendMeta = computed(() => {
  if (props.state.hotspotTrendLoading) return "正在读取热度趋势";
  if (props.state.hotspotTrendError) return "热度趋势暂不可用";
  if (hotspotTrend.value?.empty) return "暂无趋势记录";
  return hotspotTrend.value?.timeRange ? `${hotspotTrend.value.timeRange} 热度变化` : "热度随时间变化";
});
const hotspotArticlePreview = computed(() => props.state.hotspotArticlePreview);
const hotspotArticlePreviewSummary = computed(() => String(hotspotArticlePreview.value?.summary || "暂无原文摘要"));
const hotspotArticlePreviewExcerpts = computed(() => (hotspotArticlePreview.value?.excerpts || []).slice(0, 3));
const hotspotArticlePreviewRisks = computed(() => (hotspotArticlePreview.value?.riskTips || []).slice(0, 3));
const hotspotArticlePreviewMeta = computed(() => {
  if (props.state.hotspotArticlePreviewLoading) return "正在读取来源内容";
  if (props.state.hotspotArticlePreviewError) return "来源内容暂不可用";
  return "来源内容摘要与可引用片段";
});

function toHotspotDisplayItem(item: InspirationIdea, index: number): HotspotDisplayItem {
  return createHotspotDisplayItem(item, index, {
    activeChannel: props.activeChannel,
    activePlatform: props.activePlatform,
    ideaImage: props.ideaImage,
    ideaTags: props.ideaTags,
    ideaTime: props.ideaTime,
    ideaTitle: props.ideaTitle,
    ideaUrl: props.ideaUrl,
    sourceLabel: props.sourceLabel,
  });
}

const newsItems = computed<HotspotDisplayItem[]>(() =>
  (props.ideaColumns[0] || []).map(({ item, index }) => toHotspotDisplayItem(item, index))
);

const currentItems = computed<HotspotDisplayItem[]>(() => newsItems.value);

const hasCurrentItems = computed(() => currentItems.value.length > 0);
const snapshotStatusMessage = computed(() => {
  const health = props.state.hotspotChannelHealthSummary;
  const activeCount = Number(health?.["activeChannelCount"] || 0);
  const freshCount = Number(health?.["freshChannelCount"] || 0);
  if (props.state.hotspotCacheStatus === "stale") {
    return props.state.hotspotFetchedAt
      ? `当前展示最近一次可用权威快照，快照时间 ${formatDetailTime(props.state.hotspotFetchedAt)}。`
      : "当前展示最近一次可用权威快照，部分来源暂时未更新。";
  }
  if (props.state.hotspotPartial && activeCount > 0) {
    return `当前平台共 ${activeCount} 个榜单，${freshCount} 个榜单已有有效快照，其余榜单暂时沿用旧快照。`;
  }
  return "";
});

watch(topicModalOpen, (open) => {
  if (!open) return;
  selectedExpansionItemId.value = expansionItemKey(currentExpansionItems.value[0]);
  if (managedExpansion.snapshot.value?.hotspotItemId === String(selectedItem.value?.original.id ?? "")) return;
  selectedCreationType.value = "article";
  selectedMode.value = "general";
  selectedAccountId.value = "";
});
watch(managedExpansion.snapshot, (snapshot) => {
  if (!snapshot || snapshot.hotspotItemId !== String(selectedItem.value?.original.id ?? "")) return;
  selectedMode.value = snapshot.creationMode === "social" ? "social" : "general";
  selectedCreationType.value = snapshot.contentType === "image" ? "image" : "article";
  selectedAccountId.value = snapshot.accountId || "";
  if (snapshot.userRequirements && !expansionRequirements.value) {
    restoredRequirements.value = snapshot.userRequirements;
    notes.value = snapshot.userRequirements;
  }
});

watch(hotspotTrendPoints, () => {
  hotspotTrendHoverIndex.value = null;
});

watch(
  () => [props.state.hotspotDetailOpen, hotspotDetailItem.value?.id],
  () => {
    hotspotDetailSummaryExpanded.value = false;
  }
);

watch(currentExpansionItems, (items) => {
  if (!topicModalOpen.value) return;
  if (items.some((item) => expansionItemKey(item) === selectedExpansionItemId.value)) return;
  selectedExpansionItemId.value = expansionItemKey(items[0]);
});

watch(
  () => [props.publishedEnd, props.publishedStart, props.searchKeyword],
  ([end, start, keyword]) => {
    draftPublishedEnd.value = end || "";
    draftPublishedStart.value = start || "";
    draftSearchKeyword.value = keyword || "";
  }
);

function setLoaderElement(element: Element | ComponentPublicInstance | null) {
  emit("set-loader-element", element instanceof HTMLElement ? element : null);
}

function toggleHotspotDetailSummary() {
  if (!hotspotDetailSummaryCanExpand.value) return;
  hotspotDetailSummaryExpanded.value = !hotspotDetailSummaryExpanded.value;
}

function activeFilterValue(group: HotspotFilterGroup) {
  if (group.key === "platform") return props.activePlatform;
  if (group.key === "channel") return props.activeChannel;
  if (group.key === "industry") return props.activeIndustry;
  if (group.key === "sort") {
    if (selectedFilters.value[group.key]) return selectedFilters.value[group.key];
    return hotspotSortFilterKey(props.activeSort);
  }
  return selectedFilters.value[group.key] || group.options[0]?.key || "all";
}

function selectFilter(group: HotspotFilterGroup, key: string) {
  selectedFilters.value = {
    ...selectedFilters.value,
    [group.key]: key,
  };
  if (group.key === "platform") emit("switch-platform", key);
  if (group.key === "channel") emit("switch-channel", key);
  if (group.key === "industry") emit("switch-industry", key);
  if (group.key === "sort") emit("switch-sort", key);
}

function updatePublishedStart(value: string) {
  draftPublishedStart.value = value;
}

function updatePublishedEnd(value: string) {
  draftPublishedEnd.value = value;
}

function clearPublishedRange() {
  draftPublishedStart.value = "";
  draftPublishedEnd.value = "";
}

function submitSearch() {
  emit("submit-search", {
    end: draftPublishedEnd.value,
    keyword: draftSearchKeyword.value,
    start: draftPublishedStart.value,
  });
}

function openTopicModal(item: HotspotDisplayItem) {
  if (managedExpansion.requestId.value && !managedExpansion.canPrepare.value &&
      managedExpansion.snapshot.value?.hotspotItemId !== String(item.original.id ?? "")) {
    appMessage.warning("原方向任务尚未结束，请先恢复或完成原任务");
    return;
  }
  const sameRequest = Boolean(managedExpansion.requestId.value &&
    String(selectedItem.value?.original.id ?? "") === String(item.original.id ?? ""));
  selectedItem.value = item;
  if (!sameRequest) {
    creationBrief.value = "";
    audience.value = "";
    writingStyle.value = "";
    notes.value = "";
    restoredRequirements.value = "";
    widthPx.value = null;
    heightPx.value = null;
  }
  if (props.state.hotspotDetailOpen) emit("close-hotspot-detail");
  topicModalOpen.value = true;
  emit("open-hotspot-expansion", item.original);
}

function openOriginal(item: HotspotDisplayItem) {
  emit("open-idea", item.original);
}

function openHotspotDetail(item: HotspotDisplayItem) {
  selectedItem.value = item;
  const rankScope = props.activePlatform === "all" && props.activeChannel === "all"
    ? "global"
    : "channel";
  emit("open-hotspot-detail", item.original, rankScope);
}

function selectHotspotSource(source: HotspotDetailChannelOccurrence) {
  if (source.id === undefined) return;
  emit("select-hotspot-source", source.id);
}

function isSelectedHotspotSource(source: HotspotDetailChannelOccurrence) {
  return String(source.id || "") === String(selectedHotspotSource.value?.id || "");
}

function hasHotspotSourceDetail(source: HotspotDetailChannelOccurrence) {
  return isSelectedHotspotSource(source)
    && String(props.state.hotspotSourceDetail?.itemId || "") === String(source.id || "");
}

function hotspotSourceStatus(source: HotspotDetailChannelOccurrence) {
  if (isSelectedHotspotSource(source)) {
    if (props.state.hotspotSourceLoading) return "fetching";
    const detailStatus = hasHotspotSourceDetail(source)
      ? String(props.state.hotspotSourceDetail?.contentStatus || "").trim()
      : "";
    if (detailStatus) return detailStatus;
  }
  return source.contentStatus || (source.contentAvailable ? "ready" : "unavailable");
}

function hotspotSourceStatusText(source: HotspotDetailChannelOccurrence) {
  const labels: Record<string, string> = {
    unavailable: "无法获取",
    fetching: "正在获取",
    ready: "可阅读",
  };
  return labels[hotspotSourceStatus(source)] || "无法获取";
}

function hotspotSourceRawHeatText(source: HotspotDetailChannelOccurrence) {
  if (hasHotspotSourceDetail(source)) {
    const detailText = displayableRawHeatText(props.state.hotspotSourceDetail?.rawHeatText);
    if (detailText) return detailText;
  }
  const sourceText = displayableRawHeatText(source.latestRawHotText);
  if (sourceText) return sourceText;
  const value = Number(source.latestRawHotValue || 0);
  return value > 0 ? formatRawMetricValue(value) : "未记录";
}

function displayableRawHeatText(value: unknown) {
  const text = localizeRawMetricText(value);
  return text && !["unavailable", "unknown", "未记录"].includes(text.toLowerCase()) ? text : "";
}

function hotspotSourceAuthorText(source: HotspotDetailChannelOccurrence) {
  return hasHotspotSourceDetail(source) ? hotspotSourceAuthor.value : "";
}

function hotspotSourceSubtitle(source: HotspotDetailChannelOccurrence) {
  const channel = source.channelName || source.channelKey || "热榜";
  const author = hotspotSourceAuthorText(source);
  return author ? `${channel} · ${author}` : channel;
}

function hotspotSourcePublishedText(source: HotspotDetailChannelOccurrence) {
  return hasHotspotSourceDetail(source)
    ? hotspotSourcePublishedAt.value
    : formatFullDateTime(source.firstSeenAt);
}

function hotspotSourceOriginalUrl(source: HotspotDetailChannelOccurrence) {
  if (hasHotspotSourceDetail(source)) {
    return String(
      props.state.hotspotSourceDetail?.canonicalUrl
        || props.state.hotspotSourceDetail?.sourceUrl
        || source.channelUrl
        || ""
    ).trim();
  }
  return String(source.channelUrl || "").trim();
}

function retryHotspotSourceContent() {
  if (selectedHotspotSource.value?.id !== undefined) {
    emit("fetch-hotspot-source-content", selectedHotspotSource.value.id);
  }
}

function openHotspotSourceOriginal(source: HotspotDetailChannelOccurrence) {
  const url = hotspotSourceOriginalUrl(source);
  if (!url) return;
  window.open(url, "_blank", "noopener,noreferrer");
}

function handleHotspotDetailOpenChange(open: boolean) {
  if (!open) {
    emit("close-hotspot-detail");
  }
}

function requestTopicArticlePreview() {
  emit("preview-hotspot-article", selectedItem.value ? { item: selectedItem.value.original } : undefined);
}

function expansionItemKey(item?: HotspotExpansionItem | null) {
  return String(item?.sessionItemId || item?.id || item?.topicTitle || "");
}

function expansionItemMeta(item: HotspotExpansionItem) {
  return [item.angleType, item.contentForm, item.recommendedPlatformKey].filter(Boolean).join(" / ") || "可创作选题";
}

function expansionItemOutline(item: HotspotExpansionItem) {
  return (item.outline || []).slice(0, 2).join(" / ");
}

function adoptHotspot(useCandidate: boolean) {
  const item = selectedItem.value;
  const hotspotItemId = String(item?.original.id ?? "");
  if (!/^[1-9]\d*$/.test(hotspotItemId)) return;
  if (dimensionsInvalid.value) return;
  const requirements: CreativeRequirements = {
    ...(audience.value.trim() ? { audience: audience.value.trim() } : {}),
    ...(writingStyle.value.trim() ? { writingStyle: writingStyle.value.trim() } : {}),
    ...(notes.value.trim() ? { notes: notes.value.trim() } : {}),
    ...(selectedCreationType.value === "image" && widthPx.value != null && heightPx.value != null
      ? { widthPx: widthPx.value, heightPx: heightPx.value }
      : {}),
  };
  const payload: HotspotAdoptionAction = {
    hotspotItemId,
    creationMode: selectedMode.value,
    contentType: selectedCreationType.value,
    userAngle: creationBrief.value.trim(),
    ...(Object.keys(requirements).length ? { requirements } : {}),
    ...(selectedMode.value === "social" && selectedAccountId.value ? { accountId: selectedAccountId.value } : {}),
  };
  if (useCandidate) {
    const managed = managedExpansion.snapshot.value;
    if (managedExpansion.requestId.value && (managed?.status !== "completed" || !managedExpansion.candidate.value)) return;
    const sessionId = managedExpansion.requestId.value
      ? managed?.sessionId : currentExpansion.value?.sessionId;
    const candidateId = managedExpansion.requestId.value
      ? String(managedExpansion.candidate.value?.candidateId ?? "")
      : String(selectedExpansionItem.value?.sessionItemId ?? "");
    if (!sessionId || !candidateId) return;
    payload.sessionId = sessionId;
    payload.candidateId = candidateId;
  }
  emit("adopt-hotspot", payload);
}

</script>

<template>
  <div class="ideas-page-vue">
    <section class="ideas-page-head" aria-label="全部热榜">
      <div class="ideas-title-block">
        <h1>全部热榜</h1>
        <p>聚合系统预置平台的实时榜单，可继续选择平台下的具体热榜。</p>
      </div>
      <div class="ideas-title-actions">
        <AppButton
          v-if="platformFollowAvailable"
          size="small"
          :loading="platformFollowLoading"
          @click="emit('toggle-platform-follow')"
        >
          <Heart aria-hidden="true" :fill="platformFollowed ? 'currentColor' : 'none'" />
          {{ platformFollowed ? "已收藏平台" : `收藏${platformFollowLabel || "平台"}` }}
        </AppButton>
      </div>
    </section>

    <AppAlert
      v-if="snapshotStatusMessage"
      type="warning"
      show-icon
      :message="snapshotStatusMessage"
    />

    <section class="ideas-filter-panel" aria-label="热榜筛选">
      <div class="ideas-filter-body">
        <div v-for="group in activeFilterGroups" :key="group.key" class="ideas-filter-row">
          <span class="ideas-filter-label">{{ group.label }}</span>
          <div class="ideas-filter-chips">
            <template v-if="group.key === 'time'">
              <button
                type="button"
                :class="{ active: !draftPublishedStart && !draftPublishedEnd }"
                @click="clearPublishedRange"
              >
                <span>全部</span>
              </button>
              <div class="ideas-published-range">
                <AppDateTimePicker
                  class="ideas-published-time-picker"
                  :value="draftPublishedStart"
                  aria-label="发布时间开始时间"
                  placeholder="开始时间"
                  @update:value="updatePublishedStart"
                />
                <span class="ideas-published-range-separator">至</span>
                <AppDateTimePicker
                  class="ideas-published-time-picker"
                  :value="draftPublishedEnd"
                  aria-label="发布时间结束时间"
                  placeholder="结束时间"
                  @update:value="updatePublishedEnd"
                />
              </div>
            </template>
            <template v-else>
              <button
                v-for="option in group.options"
                :key="`${group.key}-${option.key}`"
                type="button"
                :class="{ active: activeFilterValue(group) === option.key }"
                @click="selectFilter(group, option.key)"
              >
                <PlatformAvatar
                  v-if="group.key === 'platform' && option.key !== 'all'"
                  :name="option.label"
                  :src="option.platformLogoUrl"
                  size="tiny"
                />
                <span>{{ option.label }}</span>
              </button>
            </template>
          </div>
        </div>
      </div>

      <div class="ideas-search-line">
        <span class="ideas-filter-label">搜索</span>
        <div class="ideas-search-control studio-workspace-search-group">
          <label class="ideas-search-input studio-workspace-search" aria-label="搜索灵感">
            <Search aria-hidden="true" />
            <AppInput
              type="search"
              :value="draftSearchKeyword"
              placeholder="搜索热点标题或概述"
              @keydown.enter.prevent="submitSearch"
              @update:value="draftSearchKeyword = $event"
            />
          </label>
          <AppButton
            type="primary"
            class="ideas-search-action studio-workspace-button-4char"
            @click="submitSearch"
          >
            搜索
          </AppButton>
        </div>
      </div>
    </section>

    <section
      class="ideas-result-section is-hotlist"
      aria-label="热榜结果"
      :aria-busy="state.loading"
    >
      <header class="ideas-result-head">
        <div>
          <span>全部热榜</span>
          <strong>{{ state.loading && !hasCurrentItems ? " " : hasCurrentItems ? `${currentItems.length} 条` : "暂无结果" }}</strong>
        </div>
        <AppButton
          size="small"
          :loading="state.hotspotRefreshLoading"
          @click="emit('refresh-hotspots')"
        >
          <RefreshCw aria-hidden="true" />
          刷新列表
        </AppButton>
      </header>

      <BoundedVirtualFeed
        v-if="hasCurrentItems"
        class-name="ideas-news-list"
        :items="currentItems"
        :item-key="(item) => item.id"
        :estimate-size="180"
        :gap="10"
        preserve-anchor
        @window-change="(keys) => emit('window-change', keys)"
      >
        <template #default="{ item }">
          <article
            class="ideas-news-row studio-card-base studio-card-base--interactive"
            role="button"
            tabindex="0"
            :aria-label="`查看热点：${item.title}`"
            @click="openHotspotDetail(item)"
            @keydown.enter.prevent="openHotspotDetail(item)"
            @keydown.space.prevent="openHotspotDetail(item)"
          >
            <div
              class="ideas-news-rank-tile"
              :class="{ 'is-top': item.rankNumber !== null && item.rankNumber <= 3 }"
              :aria-label="item.rankNumber === null ? '暂无排名' : `${item.rankContextLabel}第 ${item.rankNumber} 名`"
            >
              <span class="ideas-news-rank-context">{{ item.rankContextLabel }}</span>
              <strong class="ideas-news-rank-number">{{ item.rankNumber ?? "—" }}</strong>
              <span v-if="item.sourceCount > 1" class="ideas-news-rank-resonance">
                <Flame aria-hidden="true" />
                {{ item.sourceCount }} 源共振
              </span>
            </div>
            <div class="ideas-news-main">
              <div class="ideas-news-copy">
                <h2>{{ item.title }}</h2>
                <p>{{ item.summary }}</p>
              </div>
              <div class="ideas-news-signal" aria-label="热点排名与趋势">
                <div class="is-rank">
                  <span>{{ item.rankContextLabel }}</span>
                  <strong>{{ item.rankLabel }}</strong>
                  <small v-if="item.showGlobalHeat">{{ item.globalHeatLabel }}</small>
                </div>
                <div :class="`is-${String(item.original.trendStatus || 'unknown')}`">
                  <span>热度趋势</span>
                  <strong>{{ item.trendLabel }}</strong>
                  <small>{{ item.trendNote }}</small>
                </div>
              </div>
              <dl class="ideas-card-facts">
                <div class="is-platform">
                  <dt>来源</dt>
                  <dd class="ideas-platform-fact">
                    <span>{{ item.sourceCount > 1 ? `${item.platformLabel} 等 ${item.sourceCount} 个来源` : item.platformLabel }}</span>
                  </dd>
                </div>
                <div class="is-channel">
                  <dt>热榜</dt>
                  <dd>{{ item.channelLabel }}</dd>
                </div>
                <div class="is-industry">
                  <dt>行业</dt>
                  <dd>{{ item.industryLabels.join("、") || "未分类" }}</dd>
                </div>
                <div class="is-time">
                  <dt>发布时间</dt>
                  <dd>{{ item.publishedLabel }}</dd>
                </div>
                <div class="is-updated">
                  <dt>更新时间</dt>
                  <dd>{{ item.updatedLabel }}</dd>
                </div>
              </dl>
              <div class="ideas-raw-metrics">
                <span class="ideas-raw-metrics-label">
                  <Flame aria-hidden="true" />
                  原始热度
                </span>
                <span
                  v-for="metric in item.rawMetrics"
                  :key="`${item.id}-${metric.key}`"
                  class="ideas-raw-metric"
                >
                  <strong v-if="!rawMetricUsesSectionLabel(metric)">{{ metric.label }}</strong>
                  {{ metric.value }}
                </span>
                <span v-if="!item.rawMetrics.length" class="ideas-raw-metric is-empty">暂无原始指标</span>
              </div>
            </div>
            <div class="ideas-news-actions" @click.stop @keydown.stop>
              <AppButton :disabled="!item.url" @click="openOriginal(item)">
                <template #icon><ExternalLink aria-hidden="true" /></template>
                查看原文
              </AppButton>
              <AppButton type="primary" @click="openTopicModal(item)">
                <template #icon><Sparkles aria-hidden="true" /></template>
                话题拓展
              </AppButton>
            </div>
          </article>
        </template>
      </BoundedVirtualFeed>

      <section v-else-if="!state.loading" class="ideas-empty">
        <strong>{{ state.filling ? "正在补充热点" : "还没有热点" }}</strong>
        <p>
          {{
            state.filling
              ? "先不用等待，抓到新内容后会自动显示。"
              : "可以调整平台、行业、时间或搜索词后再看。"
          }}
        </p>
      </section>
    </section>

    <div
      v-if="props.hasItems && state.pagination.hasMore"
      :ref="setLoaderElement"
      class="ideas-infinite-sentinel"
      aria-live="polite"
    >
      {{ state.loadingMore ? "加载中" : "继续下滑加载更多热点" }}
    </div>
    <div v-else-if="props.hasItems && state.filling" class="ideas-infinite-sentinel" aria-live="polite">
      继续下滑加载更多热点
    </div>

    <AppModal
      :open="state.hotspotDetailOpen"
      title="热点详情"
      size="xl"
      width="1040px"
      class="ideas-detail-modal"
      overlay-class="ideas-detail-modal-overlay"
      body-class="ideas-detail-modal-body !pt-0"
      :footer="null"
      @update:open="handleHotspotDetailOpenChange"
    >
      <template #header-content>
        <div class="ideas-detail-header-context">
          <strong>热点榜</strong>
        </div>
      </template>
      <AppSkeleton v-if="state.hotspotDetailLoading" active :paragraph="{ rows: 6 }" />
      <AppAlert v-else-if="state.hotspotDetailError" type="error" show-icon :message="state.hotspotDetailError" />
      <div v-else-if="hotspotDetail" class="ideas-detail-layout">
        <main class="ideas-detail-main">
          <section class="ideas-detail-overview" aria-label="热点基本信息">
            <div class="ideas-detail-overview-head">
              <div
                class="ideas-detail-rank-tile"
                :class="{ 'is-top': (hotspotDetailDisplayItem?.rankNumber ?? 0) > 0 && (hotspotDetailDisplayItem?.rankNumber ?? 0) <= 3 }"
              >
                <span class="ideas-detail-rank-context">{{ hotspotDetailDisplayItem?.rankContextLabel || "全网排名" }}</span>
                <strong class="ideas-detail-rank-number">{{ hotspotDetailDisplayItem?.rankNumber ?? "—" }}</strong>
                <span v-if="hotspotSources.length > 1" class="ideas-detail-rank-resonance">
                  <Flame aria-hidden="true" />
                  {{ hotspotSources.length }} 源共振
                </span>
              </div>
              <div class="ideas-detail-heading">
                <div class="ideas-detail-kicker">
                  <span class="ideas-detail-industry">
                    {{ hotspotDetailIndustryLabels.join("、") || "未分类" }}
                  </span>
                  <span v-if="hotspotDetailPublishedLabel">{{ hotspotDetailPublishedLabel }} 发布</span>
                </div>
                <h3>{{ hotspotDetailTitle }}</h3>
                <AppButton
                  v-if="hotspotDetailDisplayItem?.original.id"
                  type="primary"
                  size="small"
                  @click="openTopicModal(hotspotDetailDisplayItem)"
                >
                  <template #icon><Sparkles aria-hidden="true" /></template>
                  用这个热点创作
                </AppButton>
                <div v-if="hotspotDetailSummary" class="ideas-detail-summary">
                  <p :class="{ 'is-expanded': hotspotDetailSummaryExpanded }">{{ hotspotDetailSummary }}</p>
                  <AppButton
                    v-if="hotspotDetailSummaryCanExpand"
                    type="text"
                    size="small"
                    class="ideas-detail-summary-toggle"
                    :aria-expanded="hotspotDetailSummaryExpanded"
                    :aria-label="hotspotDetailSummaryExpanded ? '收起副标题' : '展开副标题'"
                    @click="toggleHotspotDetailSummary"
                  >
                    <template #icon>
                      <ChevronUp v-if="hotspotDetailSummaryExpanded" aria-hidden="true" />
                      <ChevronDown v-else aria-hidden="true" />
                    </template>
                    {{ hotspotDetailSummaryExpanded ? "收起" : "展开" }}
                  </AppButton>
                </div>
              </div>
            </div>

            <div class="ideas-detail-signal">
              <div>
                <span>{{ hotspotDetailDisplayItem?.rankContextLabel || "平台排名" }}</span>
                <strong>{{ hotspotDetailDisplayItem?.rankLabel || formatDetailRank(hotspotDetail.item.rankNo) }}</strong>
              </div>
              <div>
                <span>全网热度</span>
                <strong>{{ hotspotDetailDisplayItem?.globalHeatValue || "未记录" }}</strong>
              </div>
              <div :class="`is-${String(hotspotDetail.item.trendStatus || 'unknown')}`">
                <span>热度趋势</span>
                <strong>{{ hotspotDetailDisplayItem?.trendLabel || trendStatusLabel(hotspotDetail.item.trendStatus) }}</strong>
              </div>
              <div class="ideas-detail-signal-raw">
                <span>原始热度</span>
                <div v-if="selectedHotspotSource" class="ideas-detail-raw-values">
                  <strong>{{ selectedHotspotSourceRawHeat }}</strong>
                </div>
                <div v-else-if="hotspotDetailDisplayItem?.rawMetrics.length" class="ideas-detail-raw-values">
                  <strong
                    v-for="metric in hotspotDetailDisplayItem.rawMetrics"
                    :key="`detail-${metric.key}`"
                  >
                    {{ rawMetricUsesSectionLabel(metric) ? metric.value : `${metric.label} ${metric.value}` }}
                  </strong>
                </div>
                <strong v-else>未记录</strong>
              </div>
            </div>
          </section>

          <section class="ideas-detail-section ideas-detail-trend" aria-label="热度趋势">
            <div class="ideas-detail-section-head">
              <div class="ideas-modal-section-title">
                <strong>热度趋势</strong>
                <span>{{ hotspotTrendMeta }}</span>
              </div>
              <div class="ideas-detail-trend-meta" aria-label="趋势摘要">
                <span>
                  <em>区间峰值</em>
                  <strong>{{ formatTrendMetric(hotspotTrendPeak) }}</strong>
                </span>
                <span>
                  <em>趋势记录</em>
                  <strong>{{ hotspotTrendChart.points.length }}</strong>
                </span>
                <span>
                  <em>观察范围</em>
                  <strong>{{ hotspotTrend?.timeRange || "24h" }}</strong>
                </span>
              </div>
            </div>
            <AppSkeleton v-if="state.hotspotTrendLoading" active :paragraph="{ rows: 4 }" />
            <AppAlert v-else-if="state.hotspotTrendError" type="warning" show-icon :message="state.hotspotTrendError" />
            <template v-else-if="hotspotTrendChart.points.length">
              <div class="ideas-trend-chart">
                <div class="ideas-trend-plot" @mouseleave="hotspotTrendHoverIndex = null">
                  <svg
                    :viewBox="`0 0 ${TREND_CHART_WIDTH} ${TREND_CHART_HEIGHT}`"
                    role="img"
                    aria-label="热点热度随时间变化的折线图"
                  >
                    <g v-for="tick in hotspotTrendChart.ticks" :key="`tick-${tick.y}`">
                      <line
                        class="ideas-trend-grid-line"
                        :x1="TREND_CHART_PADDING.left"
                        :x2="TREND_CHART_WIDTH - TREND_CHART_PADDING.right"
                        :y1="tick.y"
                        :y2="tick.y"
                      />
                      <text
                        class="ideas-trend-axis-label"
                        :x="TREND_CHART_PADDING.left - 10"
                        :y="tick.y + 4"
                        text-anchor="end"
                      >
                        {{ tick.label }}
                      </text>
                    </g>
                    <line
                      v-if="hotspotTrendHoverPoint"
                      class="ideas-trend-hover-line"
                      :x1="hotspotTrendHoverPoint.x"
                      :x2="hotspotTrendHoverPoint.x"
                      :y1="TREND_CHART_PADDING.top"
                      :y2="TREND_CHART_HEIGHT - TREND_CHART_PADDING.bottom"
                    />
                    <path class="ideas-trend-line" :d="hotspotTrendChart.linePath" />
                    <rect
                      v-for="(point, index) in hotspotTrendChart.points"
                      :key="`trend-hit-${point.capturedAt}-${index}`"
                      class="ideas-trend-hit-area"
                      :x="point.hitX"
                      :y="TREND_CHART_PADDING.top"
                      :width="point.hitWidth"
                      :height="TREND_CHART_HEIGHT - TREND_CHART_PADDING.top - TREND_CHART_PADDING.bottom"
                      @mouseenter="hotspotTrendHoverIndex = index"
                    />
                  </svg>
                  <div
                    v-if="hotspotTrendHoverPoint"
                    class="ideas-trend-hover-card"
                    :class="hotspotTrendHoverPlacement"
                    :style="hotspotTrendHoverStyle"
                    aria-live="polite"
                  >
                    <span>{{ hotspotTrendHoverPoint.label }}</span>
                    <strong>热度分 {{ formatTrendMetric(hotspotTrendHoverPoint.value) }}</strong>
                    <em>{{ hotspotTrendRankLabel }} {{ hotspotTrendHoverPoint.rankLabel }}</em>
                  </div>
                </div>
                <div class="ideas-trend-time-axis">
                  <span>{{ hotspotTrendChart.points[0]?.label }}</span>
                  <span>{{ hotspotTrendChart.points[hotspotTrendChart.points.length - 1]?.label }}</span>
                </div>
              </div>
            </template>
            <p v-else class="ideas-detail-empty">暂无热度趋势数据</p>
          </section>

          <section class="ideas-detail-section ideas-source-section" aria-label="热点来源">
            <div class="ideas-modal-section-title">
              <div class="ideas-source-heading">
                <strong>来源</strong>
                <AppTooltip
                  title="同一热点可能被多个热榜渠道收录。选择来源后，下方原文会同步切换。"
                  placement="right"
                >
                  <button type="button" class="ideas-detail-help" aria-label="查看热点来源说明">
                    <HelpCircle aria-hidden="true" />
                  </button>
                </AppTooltip>
              </div>
              <span>{{ hotspotSourceCountText }}</span>
            </div>

            <div v-if="hotspotSources.length" class="ideas-source-tabs" aria-label="热点来源列表">
              <article
                v-for="source in hotspotSources"
                :key="`${source.channelKey}-${source.id}`"
                class="ideas-source-tab"
                :class="{ 'is-active': isSelectedHotspotSource(source) }"
              >
                <button
                  type="button"
                  class="ideas-source-tab-select"
                  :aria-pressed="isSelectedHotspotSource(source)"
                  @click="selectHotspotSource(source)"
                >
                  <span class="ideas-source-tab-head">
                    <span class="ideas-source-tab-identity">
                      <PlatformAvatar
                        :name="source.platformName || source.channelName || '未知平台'"
                        :src="source.platformLogoUrl"
                        size="small"
                      />
                      <span class="ideas-source-tab-copy">
                        <strong>{{ source.platformName || source.platformKey || "未知平台" }}</strong>
                        <small :title="hotspotSourceSubtitle(source)">{{ hotspotSourceSubtitle(source) }}</small>
                      </span>
                    </span>
                    <em :class="`is-${hotspotSourceStatus(source)}`">
                      {{ hotspotSourceStatusText(source) }}
                    </em>
                  </span>
                  <span class="ideas-source-tab-meta">
                    <span class="is-rank">
                      <small>来源排名</small><strong>{{ formatDetailRank(source.latestRank) }}</strong>
                    </span>
                    <span class="is-heat">
                      <small>原始热度</small>
                      <strong :title="hotspotSourceRawHeatText(source)">{{ hotspotSourceRawHeatText(source) }}</strong>
                    </span>
                  </span>
                  <span class="ideas-source-published" :title="hotspotSourcePublishedText(source)">
                    <small>发布时间</small><strong>{{ hotspotSourcePublishedText(source) }}</strong>
                  </span>
                </button>
              </article>
            </div>
            <p v-else class="ideas-detail-empty">暂无来源记录</p>
          </section>

          <section class="ideas-detail-section ideas-source-original-section" aria-label="热点原文">
            <div class="ideas-modal-section-title">
              <strong>原文</strong>
              <AppButton
                v-if="selectedHotspotSource"
                type="text"
                size="small"
                class="ideas-source-original"
                :disabled="!hotspotSourceOriginalUrl(selectedHotspotSource)"
                @click="openHotspotSourceOriginal(selectedHotspotSource)"
              >
                <template #icon><ExternalLink aria-hidden="true" /></template>
                打开平台原文
              </AppButton>
            </div>

            <div v-if="selectedHotspotSource" class="ideas-source-reader">
              <AppSkeleton v-if="state.hotspotSourceLoading" active :paragraph="{ rows: 6 }" />
              <SubscriptionContentStatus
                v-else-if="state.hotspotSourceError"
                status="unavailable"
                :retryable="false"
              />
              <div v-else-if="state.hotspotSourceDetail" class="ideas-source-content">
                <SubscriptionContentStatus
                  :status="state.hotspotSourceDetail.contentStatus"
                  :loading="state.hotspotSourceContentLoading"
                  :retryable="false"
                  @retry="retryHotspotSourceContent"
                />
                <InspirationContentRenderer
                  v-if="state.hotspotSourceDetail.contentStatus === 'ready'"
                  body-only
                  :detail="state.hotspotSourceDetail"
                />
              </div>
              <p v-else class="ideas-detail-empty">该来源暂时没有可展示的内容</p>
            </div>
            <p v-else class="ideas-detail-empty">暂无来源记录</p>
          </section>
        </main>
      </div>
      <p v-else class="ideas-detail-empty">暂无热点详情</p>
    </AppModal>

    <AppModal
      v-model:open="topicModalOpen"
      title="话题拓展"
      :description="selectedItem ? `基于「${selectedItem.title}」开始创作。` : ''"
      size="xl"
      body-class="ideas-topic-modal-body"
    >
      <div v-if="selectedItem" class="ideas-topic-layout">
        <section class="ideas-topic-source" aria-label="当前灵感">
          <span>{{ selectedItem.source }}</span>
          <h3>{{ selectedItem.title }}</h3>
          <p>{{ selectedItem.summary }}</p>
          <div class="ideas-tag-row">
            <span v-for="tag in selectedItem.tags" :key="`modal-${tag}`">{{ tag }}</span>
          </div>
        </section>

        <section class="ideas-topic-block" aria-label="热点拓展选题包">
          <div class="ideas-modal-section-title">
            <strong>个性化选题包</strong>
            <span>发散结果仅临时保留，采用后才进入创作条件</span>
          </div>
          <div class="ideas-topic-actions">
            <AppButton
              size="small"
              :loading="state.hotspotArticlePreviewLoading"
              @click="requestTopicArticlePreview"
            >
              <template #icon><Newspaper aria-hidden="true" /></template>
              预览原文
            </AppButton>
          </div>
          <div
            v-if="state.hotspotArticlePreviewLoading || state.hotspotArticlePreviewError || hotspotArticlePreview"
            class="ideas-article-preview is-compact"
          >
            <AppSkeleton v-if="state.hotspotArticlePreviewLoading" active :paragraph="{ rows: 2 }" />
            <AppAlert
              v-else-if="state.hotspotArticlePreviewError"
              type="warning"
              show-icon
              :message="state.hotspotArticlePreviewError"
            />
            <template v-else-if="hotspotArticlePreview">
              <strong>{{ hotspotArticlePreview.title || selectedItem.title }}</strong>
              <p>{{ hotspotArticlePreviewSummary }}</p>
              <div v-if="hotspotArticlePreviewExcerpts.length" class="ideas-article-preview-list">
                <span v-for="excerpt in hotspotArticlePreviewExcerpts" :key="`topic-${excerpt}`">{{ excerpt }}</span>
              </div>
            </template>
          </div>
          <AppSkeleton v-if="!managedExpansion.requestId.value && state.hotspotExpansionLoading" active :paragraph="{ rows: 4 }" />
          <AppAlert
            v-else-if="!managedExpansion.requestId.value && state.hotspotExpansionError"
            type="error"
            show-icon
            :message="state.hotspotExpansionError"
          />
          <div v-else-if="!managedExpansion.requestId.value && currentExpansionItems.length" class="ideas-topic-grid ideas-expansion-grid">
            <button
              v-for="option in currentExpansionItems"
              :key="expansionItemKey(option)"
              type="button"
              :class="{ active: selectedExpansionItemId === expansionItemKey(option) }"
              @click="selectedExpansionItemId = expansionItemKey(option)"
            >
              <Check aria-hidden="true" />
              <strong>{{ option.topicTitle || "未命名选题" }}</strong>
              <span>{{ option.coreViewpoint || option.targetAudience || "等待补全观点" }}</span>
              <em>{{ expansionItemMeta(option) }}</em>
              <small v-if="expansionItemOutline(option)">{{ expansionItemOutline(option) }}</small>
            </button>
          </div>
          <AppAlert
            v-else-if="!managedExpansion.snapshot.value && !managedExpansion.requestId.value"
            type="info"
            show-icon
            message="可直接采用热点，也可在填写创作条件后生成方向"
          />
        </section>

        <section class="ideas-topic-block" aria-label="内容形态">
          <div class="ideas-modal-section-title">
            <strong>选择创作模式</strong>
            <span>社交媒体模式会在创作工作区推荐并选择实际账号</span>
          </div>
          <div class="ideas-create-type-grid">
            <button
              v-for="mode in CREATION_MODES"
              :key="mode.key"
              type="button"
              :class="{ active: selectedMode === mode.key }"
              @click="selectedMode = mode.key"
            >
              <Users aria-hidden="true" />
              <strong>{{ mode.label }}</strong>
            </button>
          </div>
        </section>

        <section class="ideas-topic-block" aria-label="内容形式">
          <div class="ideas-modal-section-title">
            <strong>内容形式</strong>
            <span>灵感来源形式不限制输出；视频和音频工作区尚未接入</span>
          </div>
          <div class="ideas-create-type-grid">
            <button
              v-for="form in CREATION_FORMS"
              :key="form.key"
              type="button"
              :class="{ active: selectedCreationType === form.key }"
              @click="selectedCreationType = form.key"
            >
              <Sparkles aria-hidden="true" />
              <strong>{{ form.label }}</strong>
            </button>
          </div>
        </section>

        <section v-if="selectedMode === 'social'" class="ideas-topic-block" aria-label="目标账号">
          <div class="ideas-modal-section-title">
            <strong>目标账号</strong>
            <span>可先选实际账号，也可进入创作工作区再选</span>
          </div>
          <AppSkeleton v-if="accountRecommendationBusy" active :paragraph="{ rows: 2 }" />
          <AppAlert v-else-if="accountRecommendationError" type="warning" :message="accountRecommendationError" />
          <div v-else-if="accountRecommendations?.length" class="ideas-target-grid">
            <button
              v-for="account in accountRecommendations"
              :key="account.accountId"
              type="button"
              :disabled="adoptionBusy"
              :class="{ active: selectedAccountId === account.accountId }"
              :aria-pressed="selectedAccountId === account.accountId"
              @click="selectedAccountId = selectedAccountId === account.accountId ? '' : account.accountId"
            >
              <Users aria-hidden="true" />
              <strong>{{ account.accountName || "未命名账号" }} · {{ account.platformName }}</strong>
              <span>{{ account.reasons.join("；") }}</span>
              <em v-if="account.attentionReasons.length">发送前需处理：{{ account.attentionReasons.join("；") }}</em>
            </button>
          </div>
          <p v-else class="ideas-detail-empty">暂无匹配账号，可进入创作工作区查找或配置账号。</p>
        </section>

        <label class="ideas-brief-field">
          <span>我的角度（可选）</span>
          <AppTextarea v-model:value="creationBrief" :rows="3" :maxlength="4000" :disabled="adoptionBusy" />
        </label>
        <section class="ideas-topic-block" aria-label="本次创作条件">
          <div class="ideas-modal-section-title"><strong>本次创作条件</strong></div>
          <label class="ideas-brief-field">
            <span>给谁看</span>
            <AppTextarea v-model:value="audience" :rows="2" :maxlength="4000" :disabled="adoptionBusy" />
          </label>
          <label class="ideas-brief-field">
            <span>表达风格</span>
            <AppTextarea v-model:value="writingStyle" :rows="2" :maxlength="8000" :disabled="adoptionBusy" />
          </label>
          <label class="ideas-brief-field">
            <span>本次要求</span>
            <AppTextarea v-model:value="notes" :rows="2" :maxlength="8000" :disabled="adoptionBusy" />
          </label>
          <div v-if="selectedCreationType === 'image'" class="ideas-image-dimensions">
            <label class="ideas-brief-field">
              <span>宽度 (px)</span>
              <AppInputNumber v-model:value="widthPx" :min="1" :max="16384" :precision="0" :disabled="adoptionBusy" />
            </label>
            <label class="ideas-brief-field">
              <span>高度 (px)</span>
              <AppInputNumber v-model:value="heightPx" :min="1" :max="16384" :precision="0" :disabled="adoptionBusy" />
            </label>
          </div>
          <p v-if="dimensionsInvalid" role="status">请填写有效的宽度和高度（1–16384 px）</p>
        </section>
        <section class="ideas-topic-block" aria-label="创作方向">
          <div class="ideas-modal-section-title"><strong>创作方向</strong></div>
          <p v-if="managedContextChanged" role="status">
            本轮方向使用准备时的账号、形式和要求；如需按新条件生成，请先完成原任务，再发起新一轮。
          </p>
          <AppAlert v-if="expansionRequirements.length > 2000" type="warning"
            message="用于生成方向的本次要求不能超过 2000 字，请精简后再试。" show-icon />
          <SubscriptionExpansionPanel :runtime="managedExpansion" source-label="热点"
            :locked="adoptionBusy || !authenticated || !writable" />
        </section>
      </div>

      <template #footer>
        <div class="ideas-modal-summary">
          <span>{{ managedExpansion.candidate.value?.angleTitle || selectedExpansionItem?.topicTitle || selectedItem?.title || "当前热点" }}</span>
          <ArrowUpRight aria-hidden="true" />
          <span>{{ CREATION_FORMS.find((form) => form.key === selectedCreationType)?.label }}</span>
          <ArrowUpRight aria-hidden="true" />
          <span>{{ selectedMode === "social" ? "社交媒体" : "通用创作" }}</span>
        </div>
        <AppButton :disabled="adoptionBusy" @click="topicModalOpen = false">先留在灵感池</AppButton>
        <AppButton
          type="primary"
          :loading="adoptionBusy"
          :disabled="!selectedItem?.original.id || dimensionsInvalid"
          @click="adoptHotspot(false)"
        >
          直接用热点创作
        </AppButton>
        <AppButton
          v-if="(managedExpansion.snapshot.value?.status === 'completed' && managedExpansion.candidate.value) ||
            (!managedExpansion.requestId.value && currentExpansionItems.length)"
          type="primary"
          :loading="adoptionBusy"
          :disabled="dimensionsInvalid || (managedExpansion.requestId.value
            ? !managedExpansion.candidate.value : !currentExpansion?.sessionId || !selectedExpansionItem?.sessionItemId)"
          @click="adoptHotspot(true)"
        >
          用选中方向创作
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

<style scoped src="./IdeasPageView.css"></style>
