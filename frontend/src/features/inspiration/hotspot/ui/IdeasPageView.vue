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
  AppModal,
  AppSkeleton,
  AppTextarea,
  AppTooltip,
} from "@/shared/ui";
import { parseApiUtcDateTime } from "@/shared/lib/dateTime";
import type { InspirationIdea, InspirationRecord } from "@/entities/inspiration";
import { PlatformAvatar } from "@/entities/platform";
import type {
  HotspotDetailChannelOccurrence,
  HotspotExpansionItem,
  HotspotTrendSnapshot,
} from "../api";
import InspirationContentRenderer from "../../ui/content/InspirationContentRenderer.vue";
import SubscriptionContentStatus from "../../ui/content/SubscriptionContentStatus.vue";
import { hotspotSortFilterKey } from "../model/runtime/useIdeasPageRuntime";
import type {
  HotspotExpansionGenerateAction,
  HotspotExpansionSelectAction,
  HotspotArticleReferenceAction,
  IdeasChannelOption,
  IdeasFilterOption,
} from "../model/runtime/useIdeasPageRuntime";
import type { IdeasState } from "../model/types";
import {
  HOTSPOT_CREATION_TYPE_OPTIONS,
  HOTSPOT_FILTER_GROUPS,
  HOTSPOT_TARGET_OPTIONS,
  type HotspotFilterGroup,
} from "../model/hotspotViewConfig";
import HotspotCover from "./HotspotCover.vue";

type ChannelOption = IdeasChannelOption;

interface IdeaColumnItem {
  item: InspirationIdea;
  index: number;
}

interface HotspotDisplayItem {
  category: string;
  changeLabel: string;
  dataSourceLabel: string;
  coverUrl: string;
  globalHeatLabel: string;
  globalHeatValue: string;
  showGlobalHeat: boolean;
  id: string;
  industryLabels: string[];
  meta: string;
  original: InspirationIdea;
  platformLabel: string;
  platformLogoUrl: string;
  publishedLabel: string;
  updatedLabel: string;
  rankContextLabel: string;
  rankLabel: string;
  rawMetrics: HotspotMetricDisplayItem[];
  source: string;
  summary: string;
  tags: string[];
  title: string;
  trendLabel: string;
  trendNote: string;
  url: string;
  channelLabel: string;
}

interface HotspotMetricDisplayItem {
  key: string;
  label: string;
  value: string;
}

interface HotspotChartPoint {
  capturedAt: string;
  hitWidth: number;
  hitX: number;
  label: string;
  rankLabel: string;
  trendLabel: string;
  value: number;
  x: number;
  y: number;
}

interface HotspotChartTick {
  label: string;
  y: number;
}

const TREND_CHART_WIDTH = 720;
const TREND_CHART_HEIGHT = 240;
const TREND_CHART_PADDING = {
  bottom: 36,
  left: 58,
  right: 20,
  top: 20,
};
// 副标题超过两行的内容提供展开入口，避免短副标题出现多余操作。
const HOTSPOT_DETAIL_SUMMARY_EXPAND_THRESHOLD = 96;
const RAW_METRIC_LABELS: Record<string, string> = {
  answercount: "回答",
  answers: "回答",
  bookmarkcount: "收藏",
  bookmarks: "收藏",
  clickcount: "点击",
  clicks: "点击",
  coincount: "投币",
  coins: "投币",
  collect: "收藏",
  collectcount: "收藏",
  collects: "收藏",
  collections: "收藏",
  comment: "评论",
  comments: "评论",
  commentcount: "评论",
  currentplayers: "当前在线",
  danmaku: "弹幕",
  diggcount: "点赞",
  diggs: "点赞",
  discussions: "讨论",
  downloadcount: "下载",
  downloads: "下载",
  favorite: "收藏",
  favorites: "收藏",
  followercount: "关注",
  followers: "关注",
  forwardcount: "转发",
  forwards: "转发",
  fork: "分叉",
  forks: "分叉",
  hot: "热度",
  hotrank: "热度",
  hotscore: "热度",
  hotvalue: "热度",
  interactions: "互动",
  like: "点赞",
  likes: "点赞",
  likecount: "点赞",
  participantcount: "参与",
  participants: "参与",
  peakplayers: "峰值在线",
  play: "播放",
  playcount: "播放",
  plays: "播放",
  points: "积分",
  praises: "点赞",
  ratingcount: "评分人数",
  read: "阅读",
  readcount: "阅读",
  readingcount: "阅读",
  reads: "阅读",
  recommendations: "推荐",
  replycount: "回复",
  replies: "回复",
  repost: "转发",
  reposts: "转发",
  salecount: "销量",
  sales: "销量",
  share: "转发",
  shares: "转发",
  sharecount: "转发",
  starcount: "星标",
  stars: "星标",
  starstoday: "今日新增",
  subscribercount: "订阅",
  subscribers: "订阅",
  totalstars: "总星标",
  upvotes: "点赞",
  view: "浏览",
  views: "浏览",
  viewcount: "浏览",
  watchcount: "观看",
  watches: "观看",
};
const RAW_METRIC_TOKEN_LABELS: Record<string, string> = {
  amount: "数量",
  average: "平均",
  avg: "平均",
  change: "变化",
  count: "数量",
  current: "当前",
  daily: "每日",
  delta: "变化",
  engagement: "互动",
  favorite: "收藏",
  favorites: "收藏",
  follower: "关注",
  followers: "关注",
  forward: "转发",
  forwards: "转发",
  growth: "增长",
  heat: "热度",
  hot: "热度",
  interaction: "互动",
  interactions: "互动",
  like: "点赞",
  likes: "点赞",
  number: "数量",
  online: "在线",
  participant: "参与",
  participants: "参与",
  peak: "峰值",
  play: "播放",
  plays: "播放",
  point: "积分",
  points: "积分",
  rank: "排名",
  rate: "比例",
  ratio: "比例",
  read: "阅读",
  reads: "阅读",
  reply: "回复",
  replies: "回复",
  repost: "转发",
  reposts: "转发",
  sale: "销量",
  sales: "销量",
  score: "评分",
  share: "转发",
  shares: "转发",
  star: "星标",
  stars: "星标",
  subscriber: "订阅",
  subscribers: "订阅",
  today: "今日",
  total: "总计",
  unique: "独立",
  user: "用户",
  users: "用户",
  value: "数值",
  view: "浏览",
  views: "浏览",
  watch: "观看",
  watches: "观看",
  weekly: "每周",
  yesterday: "昨日",
};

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
}>();

const emit = defineEmits<{
  (event: "close-hotspot-detail"): void;
  (event: "generate-hotspot-expansion", payload: HotspotExpansionGenerateAction): void;
  (event: "open-idea", item: InspirationIdea): void;
  (event: "open-hotspot-expansion", item: InspirationIdea): void;
  (event: "open-hotspot-detail", item: InspirationIdea, rankScope: "global" | "channel"): void;
  (event: "select-hotspot-source", channelItemId: string | number): void;
  (event: "fetch-hotspot-source-content", channelItemId: string | number): void;
  (event: "preview-hotspot-article", payload?: HotspotArticleReferenceAction): void;
  (event: "refresh-hotspots"): void;
  (event: "select-hotspot-expansion-item", payload: HotspotExpansionSelectAction): void;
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
const selectedCreationType = ref(HOTSPOT_CREATION_TYPE_OPTIONS[0]?.key || "");
const selectedTargetKey = ref(HOTSPOT_TARGET_OPTIONS[0]?.key || "");
const creationBrief = ref("");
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
const selectedCreation = computed(
  () =>
    HOTSPOT_CREATION_TYPE_OPTIONS.find((item) => item.key === selectedCreationType.value) ||
    HOTSPOT_CREATION_TYPE_OPTIONS[0]
);
const selectedTarget = computed(
  () => HOTSPOT_TARGET_OPTIONS.find((item) => item.key === selectedTargetKey.value) || HOTSPOT_TARGET_OPTIONS[0]
);
const hotspotDetail = computed(() => props.state.hotspotDetail);
const hotspotDetailItem = computed(() => hotspotDetail.value?.item);
const hotspotDetailTitle = computed(() =>
  String(hotspotDetailItem.value?.displayTitle || hotspotDetailItem.value?.title || "热点详情")
);
const hotspotDetailSummary = computed(() => {
  const title = String(hotspotDetailItem.value?.displayTitle || hotspotDetailItem.value?.title || "").trim();
  const summary = String(hotspotDetailItem.value?.summary || "").trim();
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
  return displayItemFromIdea({
    ...(matched?.original || {}),
    ...item,
    heatRankNo: matched?.original?.heatRankNo ?? item.heatRankNo,
    rankNo: matched?.original?.rankNo ?? item.rankNo,
  } as InspirationIdea, 0);
});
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
const hotspotSourceRawHeat = computed(() => {
  const rawText = localizeRawMetricText(props.state.hotspotSourceDetail?.rawHeatText);
  if (rawText && !["unavailable", "unknown", "未记录"].includes(rawText.toLowerCase())) return rawText;
  const value = Number(selectedHotspotSource.value?.latestRawHotValue || 0);
  return value > 0 ? formatRawMetricValue(value) : "未记录";
});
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

const newsItems = computed<HotspotDisplayItem[]>(() =>
  (props.ideaColumns[0] || []).map(({ item, index }) => displayItemFromIdea(item, index))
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
  selectedCreationType.value = HOTSPOT_CREATION_TYPE_OPTIONS[0]?.key || "";
  selectedTargetKey.value = HOTSPOT_TARGET_OPTIONS[0]?.key || "";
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
  selectedItem.value = item;
  creationBrief.value = `${item.title}。${item.summary}`;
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
  if (hasHotspotSourceDetail(source)) return hotspotSourceRawHeat.value;
  const value = Number(source.latestRawHotValue || 0);
  return value > 0 ? formatRawMetricValue(value) : "未记录";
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

function requestHotspotExpansion(force = false) {
  const item = selectedItem.value;
  if (!item) return;
  emit("generate-hotspot-expansion", {
    angleCount: 6,
    contentForm: selectedCreation.value?.label || selectedCreationType.value,
    force,
    item: item.original,
    targetPlatformKey: selectedTarget.value?.key || selectedTargetKey.value,
  });
}

function confirmTopicSelection() {
  const item = selectedItem.value;
  if (!item) return;
  const sessionId = currentExpansion.value?.sessionId;
  const sessionItemId = selectedExpansionItem.value?.sessionItemId;
  if (sessionId && sessionItemId) {
    emit("select-hotspot-expansion-item", { sessionId, sessionItemId });
    topicModalOpen.value = false;
    return;
  }
  requestHotspotExpansion(false);
}

function evidenceRecord(value: unknown): InspirationRecord {
  return value !== null && typeof value === "object" ? (value as InspirationRecord) : {};
}

function firstPlatformChannel(item: InspirationIdea | null | undefined): InspirationRecord {
  const channels = Array.isArray(item?.platformChannels) ? item.platformChannels : [];
  const firstChannel = channels.find((channel) => channel !== null && typeof channel === "object");
  return evidenceRecord(firstChannel);
}

function displayItemFromIdea(item: InspirationIdea, index: number): HotspotDisplayItem {
  const tags = props.ideaTags(item);
  const platformLabel = platformLabelFromIdea(item);
  const channelLabel = channelLabelFromIdea(item);
  const industryLabels = industryLabelsFromIdea(item);
  const globalScope = props.activePlatform === "all" && props.activeChannel === "all";
  const platformRank = item.rankNo ?? firstPlatformChannel(item)["rankNo"] ?? evidenceRecord(item.heatEvidence)["rankNo"];
  const globalRank = Number(item["heatRankNo"] || 0);
  const rank = globalScope
    ? Number.isFinite(globalRank) && globalRank > 0
      ? globalRank
      : null
    : platformRank;
  return {
    id: String(item.id || `${platformLabel}-${channelLabel}-${index}`),
    title: props.ideaTitle(item),
    summary: String(item.summary || "暂无概述").trim(),
    source: platformLabel,
    platformLabel,
    platformLogoUrl: platformLogoUrlFromIdea(item),
    channelLabel,
    category: industryLabels[0] || "未分类",
    industryLabels,
    coverUrl: coverUrlFromIdea(item),
    globalHeatLabel: globalScope ? heatContextLabelFromIdea(item) : "",
    globalHeatValue: globalHeatValueFromIdea(item),
    showGlobalHeat: globalScope,
    publishedLabel: publishedLabelFromIdea(item),
    updatedLabel: updatedLabelFromIdea(item),
    meta: props.ideaTime(item) || "待观察",
    rankContextLabel: globalScope ? "全网排名" : "平台排名",
    rankLabel: formatDetailRank(rank),
    rawMetrics: rawMetricsFromIdea(item),
    changeLabel: changeLabelFromIdea(item),
    dataSourceLabel: dataSourceLabelFromIdea(item),
    trendLabel: trendLabelFromIdea(item),
    trendNote: trendNoteFromIdea(item),
    tags,
    url: props.ideaUrl(item),
    original: item,
  };
}

function platformLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  const platformName = String(channel["platformName"] || item?.platformName || item?.source || "").trim();
  return platformName || props.sourceLabel(item || {}) || "未知平台";
}

function platformLogoUrlFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  return String(channel["platformLogoUrl"] || item?.platformLogoUrl || "").trim();
}

function channelLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  return String(channel["channelName"] || item?.channelName || channel["boardKey"] || "未标注热榜").trim();
}

function publishedLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.timeEvidence);
  const displayTime = String(
    evidence["publishedAt"] ||
      evidence["displayTime"] ||
      channel["publishedAt"] ||
      item?.publishedAt ||
      item?.firstSeenAt ||
      ""
  ).trim();
  return displayTime ? formatFullDateTime(displayTime) : props.ideaTime(item || {}) || "未记录";
}

function updatedLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.timeEvidence);
  const updatedTime = String(
    channel["lastSeenAt"] ||
      item?.lastSeenAt ||
      evidence["observedAt"] ||
      evidence["capturedAt"] ||
      ""
  ).trim();
  return updatedTime ? formatFullDateTime(updatedTime) : "未记录";
}

function coverUrlFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.coverEvidence);
  return String(
    channel["coverUrl"] ||
      evidence["coverUrl"] ||
      item?.imageUrl ||
      item?.image ||
      props.ideaImage(item || {}) ||
      ""
  ).trim();
}

function heatContextLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const value = globalHeatValueFromIdea(item);
  return `全网热度 ${value}`;
}

function globalHeatValueFromIdea(item: InspirationIdea | null | undefined): string {
  const value = Number(item?.heatScore ?? 0);
  return Number.isFinite(value) && value > 0 ? formatRawMetricValue(value) : "未记录";
}

function industryLabelsFromIdea(item: InspirationIdea | null | undefined): string[] {
  const rawIndustries = Array.isArray(item?.industries) ? item.industries : [];
  const labels = rawIndustries
    .map((industry) => {
      const record = evidenceRecord(industry);
      return record["label"] || record["name"] || record["key"];
    })
    .map((value) => String(value || "").trim())
    .filter(Boolean);
  return [...new Set(labels)].slice(0, 3);
}

function rawMetricsFromIdea(item: InspirationIdea | null | undefined): HotspotMetricDisplayItem[] {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.heatEvidence);
  const platformLabel = platformLabelFromIdea(item);
  const metricRecord = parseMetricRecord(channel["metricJson"] || evidence["metricJson"] || item?.["metricJson"]);
  const metrics = Object.entries(metricRecord)
    .map(([key, value]) => metricDisplayItem(key, value))
    .filter((metric): metric is HotspotMetricDisplayItem => metric !== null)
    .map((metric) => qualifyHeatMetricLabel(metric, platformLabel))
    .slice(0, 5);
  if (metrics.length) return metrics;

  const rawHeatText = String(channel["rawHeatText"] || evidence["rawHeatText"] || item?.rawHeatText || "").trim();
  const rawHeatValue = Number(channel["rawHeatValue"] ?? evidence["rawHeatValue"] ?? item?.rawHeatValue);
  if (!rawHeatText && (!Number.isFinite(rawHeatValue) || rawHeatValue <= 0)) return [];
  const metricType = String(channel["metricType"] || evidence["metricType"] || "").trim();
  const rawMetricLabel = qualifyHeatLabel(
    recognizedMetricLabel(metricType) || inferRawMetricLabel(rawHeatText) || "来源热度",
    platformLabel
  );
  return [{
    key: metricType || "raw-heat",
    label: rawMetricLabel,
    value: rawMetricValue(metricType, rawHeatText, rawHeatValue),
  }];
}

function qualifyHeatMetricLabel(
  metric: HotspotMetricDisplayItem,
  platformLabel: string
): HotspotMetricDisplayItem {
  return {
    ...metric,
    label: qualifyHeatLabel(metric.label, platformLabel),
  };
}

function qualifyHeatLabel(label: string, platformLabel: string): string {
  if (!["热度", "原始热度", "来源热度"].includes(label)) return label;
  const platform = String(platformLabel || "").trim();
  return platform && platform !== "未知平台" ? `${platform}热度` : "来源热度";
}

function parseMetricRecord(value: unknown): InspirationRecord {
  if (value !== null && typeof value === "object" && !Array.isArray(value)) {
    return value as InspirationRecord;
  }
  const raw = String(value || "").trim();
  if (!raw || raw === "{}") return {};
  try {
    const parsed: unknown = JSON.parse(raw);
    return parsed !== null && typeof parsed === "object" && !Array.isArray(parsed)
      ? parsed as InspirationRecord
      : {};
  } catch {
    return {};
  }
}

function metricDisplayItem(key: string, value: unknown): HotspotMetricDisplayItem | null {
  if (value === null || value === undefined || typeof value === "boolean") return null;
  if (typeof value === "object") return null;
  const text = String(value).trim();
  if (!text || text.length > 28) return null;
  const label = recognizedMetricLabel(key);
  if (!label) return null;
  const numericValue = Number(text.replace(/,/g, ""));
  return {
    key,
    label,
    value: Number.isFinite(numericValue)
      ? formatRawMetricValue(numericValue)
      : rawMetricValue(key, text, Number.NaN),
  };
}

function normalizeMetricKey(value: unknown): string {
  return String(value || "").trim().toLowerCase().replace(/[_-]/g, "");
}

function metricLabel(value: unknown): string {
  return recognizedMetricLabel(value) || "原始热度";
}

function recognizedMetricLabel(value: unknown): string | null {
  const raw = String(value || "").trim();
  if (!raw) return null;
  const directLabel = RAW_METRIC_LABELS[normalizeMetricKey(raw)];
  if (directLabel) return directLabel;
  if (/[\u3400-\u9fff]/u.test(raw)) return raw.includes("自定义") ? null : raw;

  const translatedParts = metricKeyParts(raw).map((part) => RAW_METRIC_TOKEN_LABELS[part]);
  if (!translatedParts.length || translatedParts.some((part) => !part || part === "自定义")) return null;
  return translatedParts.filter((part, index, parts) => part !== parts[index - 1]).join("");
}

function inferRawMetricLabel(value: string): string | null {
  const raw = String(value || "").trim().toLowerCase();
  if (!raw) return null;
  if (/\bpoints?\b|积分/u.test(raw)) return "积分";
  if (/\bviews?\b|浏览|阅读量/u.test(raw)) return "浏览";
  if (/\breads?\b|阅读/u.test(raw)) return "阅读";
  if (/\blikes?\b|点赞/u.test(raw)) return "点赞";
  if (/\bcomments?\b|评论/u.test(raw)) return "评论";
  if (/\bshares?\b|\breposts?\b|转发/u.test(raw)) return "转发";
  if (/\bplays?\b|\bwatches?\b|播放|观看/u.test(raw)) return "播放";
  if (/\bhot(?:value|score|rank)?\b|热度/u.test(raw)) return "热度";
  return null;
}

function metricKeyParts(value: string): string[] {
  return value
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .replace(/[^a-zA-Z0-9]+/g, " ")
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .filter(Boolean);
}

function rawMetricValue(metricType: string, rawText: string, rawValue: number): string {
  if (Number.isFinite(rawValue) && rawValue > 0) return formatRawMetricValue(rawValue);
  const localized = localizeRawMetricText(rawText);
  const label = metricLabel(metricType);
  if (!localized) return "未记录";
  if (label !== "原始热度") {
    const valueWithoutRepeatedLabel = localized.split(label).join("").trim();
    return valueWithoutRepeatedLabel || localized;
  }
  return localized;
}

function localizeRawMetricText(value: unknown): string {
  return String(value || "")
    .trim()
    .replace(/(\d+(?:\.\d+)?)\s*k\b/gi, "$1千")
    .replace(/(\d+(?:\.\d+)?)\s*m\b/gi, "$1百万")
    .replace(/(\d+(?:\.\d+)?)\s*b\b/gi, "$1十亿")
    .replace(/\bpoints?\b/gi, "积分")
    .replace(/\bviews?\b/gi, "浏览")
    .replace(/\breads?\b/gi, "阅读")
    .replace(/\blikes?\b/gi, "点赞")
    .replace(/\bshares?\b/gi, "转发")
    .replace(/\breposts?\b/gi, "转发")
    .replace(/\bcomments?\b/gi, "评论")
    .replace(/\breplies?\b/gi, "回复")
    .replace(/\bplays?\b/gi, "播放")
    .replace(/\bwatches?\b/gi, "观看")
    .replace(/\bfavorites?\b/gi, "收藏")
    .replace(/\bbookmarks?\b/gi, "收藏")
    .replace(/\bclicks?\b/gi, "点击")
    .replace(/\bdownloads?\b/gi, "下载")
    .replace(/\bfollowers?\b/gi, "关注")
    .replace(/\bsubscribers?\b/gi, "订阅")
    .replace(/\banswers?\b/gi, "回答")
    .replace(/\bparticipants?\b/gi, "参与")
    .replace(/\bsales?\b/gi, "销量")
    .replace(/\bstars?\b/gi, "星标")
    .replace(/\s+/g, " ")
    .trim();
}

function formatRawMetricValue(value: unknown): string {
  const number = Number(value);
  if (!Number.isFinite(number)) return String(value || "");
  return new Intl.NumberFormat("zh-CN", {
    maximumFractionDigits: number >= 100 ? 0 : 2,
    notation: Math.abs(number) >= 10000 ? "compact" : "standard",
  }).format(number);
}

function rawMetricUsesSectionLabel(metric: HotspotMetricDisplayItem): boolean {
  return ["原始热度", "热度"].includes(metric.label.trim());
}

function buildTrendChart(points: HotspotTrendSnapshot[]) {
  const samples = points
    .map((snapshot, index) => {
      const value = Number(snapshot.heatScore);
      const capturedAt = String(snapshot.capturedAt || "");
      return {
        capturedAt,
        index,
        rankLabel: formatDetailRank(snapshot.heatRankNo),
        sortTime: parseApiUtcDateTime(capturedAt)?.getTime() ?? index,
        trendLabel: trendStatusLabel(snapshot.trendStatus),
        value,
      };
    })
    .filter((sample) => Number.isFinite(sample.value))
    .sort((left, right) => left.sortTime - right.sortTime);
  if (!samples.length) {
    return {
      areaPath: "",
      linePath: "",
      points: [] as HotspotChartPoint[],
      ticks: [] as HotspotChartTick[],
    };
  }

  const values = samples.map((sample) => sample.value);
  const rawMin = Math.min(...values);
  const rawMax = Math.max(...values);
  const rangePadding = rawMax === rawMin ? Math.max(Math.abs(rawMax) * 0.08, 1) : 0;
  const min = rawMin - rangePadding;
  const max = rawMax + rangePadding;
  const plotWidth = TREND_CHART_WIDTH - TREND_CHART_PADDING.left - TREND_CHART_PADDING.right;
  const plotHeight = TREND_CHART_HEIGHT - TREND_CHART_PADDING.top - TREND_CHART_PADDING.bottom;
  const positionedPoints = samples.map((sample, index) => {
    const x = samples.length === 1
      ? TREND_CHART_PADDING.left + plotWidth / 2
      : TREND_CHART_PADDING.left + (index / (samples.length - 1)) * plotWidth;
    const y = TREND_CHART_PADDING.top + ((max - sample.value) / Math.max(max - min, 1)) * plotHeight;
    return {
      capturedAt: sample.capturedAt,
      label: formatDetailTime(sample.capturedAt),
      rankLabel: sample.rankLabel,
      trendLabel: sample.trendLabel,
      value: sample.value,
      x,
      y,
    };
  });
  const chartPoints: HotspotChartPoint[] = positionedPoints.map((point, index, allPoints) => {
    const previousPoint = allPoints[index - 1];
    const nextPoint = allPoints[index + 1];
    const hitX = previousPoint
      ? (previousPoint.x + point.x) / 2
      : TREND_CHART_PADDING.left;
    const hitRight = nextPoint
      ? (point.x + nextPoint.x) / 2
      : TREND_CHART_WIDTH - TREND_CHART_PADDING.right;
    return {
      ...point,
      hitWidth: Math.max(hitRight - hitX, 8),
      hitX,
    };
  });
  const linePath = chartPoints.map((point, index) => `${index ? "L" : "M"} ${point.x} ${point.y}`).join(" ");
  const chartBottom = TREND_CHART_HEIGHT - TREND_CHART_PADDING.bottom;
  const areaPath = `${linePath} L ${chartPoints[chartPoints.length - 1]?.x || 0} ${chartBottom} L ${chartPoints[0]?.x || 0} ${chartBottom} Z`;
  const ticks: HotspotChartTick[] = [max, (max + min) / 2, min].map((value, index) => ({
    label: formatTrendMetric(value),
    y: TREND_CHART_PADDING.top + (index / 2) * plotHeight,
  }));
  return { areaPath, linePath, points: chartPoints, ticks };
}

function formatTrendMetric(value: unknown): string {
  const number = Number(value);
  if (!Number.isFinite(number)) return "0";
  return formatRawMetricValue(Math.round(number * 100) / 100);
}

function changeLabelFromIdea(item: InspirationIdea) {
  const rankDelta = Number(item.rankDelta1h ?? item.rankDelta ?? 0);
  if (Number.isFinite(rankDelta) && rankDelta !== 0) return rankDelta > 0 ? `+${rankDelta}` : String(rankDelta);
  const status = String(item.trendStatus || "").trim();
  if (status && !["unknown", "new"].includes(status)) return trendStatusLabel(status);
  const channelCoverageCount = Number(item.channelCoverageCount || 0);
  if (Number.isFinite(channelCoverageCount) && channelCoverageCount > 1) return `${channelCoverageCount}源`;
  return "未跟踪";
}

function trendLabelFromIdea(item: InspirationIdea) {
  const status = String(item.trendStatus || "").trim();
  if (status && !["unknown", "new"].includes(status)) return trendStatusLabel(status);
  const rankDelta = Number(item.rankDelta1h ?? item.rankDelta ?? 0);
  if (Number.isFinite(rankDelta) && rankDelta > 0) return "上升";
  if (Number.isFinite(rankDelta) && rankDelta < 0) return "回落";
  return "观察";
}

function trendNoteFromIdea(item: InspirationIdea) {
  const rankDelta = Number(item.rankDelta1h ?? item.rankDelta ?? 0);
  if (Number.isFinite(rankDelta) && rankDelta > 0) return `近 1 小时上升 ${rankDelta} 位`;
  if (Number.isFinite(rankDelta) && rankDelta < 0) return `近 1 小时下降 ${Math.abs(rankDelta)} 位`;
  if (String(item.trendStatus || "").trim() === "stable") return "近 1 小时基本稳定";
  return "暂未形成趋势";
}

function dataSourceLabelFromIdea(item: InspirationIdea) {
  if (Number(item.rankDelta1h ?? item.rankDelta ?? 0) !== 0) return "排名变化";
  const status = String(item.trendStatus || "").trim();
  if (status && !["unknown", "new"].includes(status)) return "趋势状态";
  const channelCoverageCount = Number(item.channelCoverageCount || 0);
  if (Number.isFinite(channelCoverageCount) && channelCoverageCount > 1) return "渠道覆盖";
  return "暂无变化";
}

function formatDetailRank(value: unknown) {
  const number = Number(value);
  if (!Number.isFinite(number) || number <= 0) return "未记录";
  return `#${Math.round(number)}`;
}

function formatDetailPercent(value: unknown) {
  const number = Number(value);
  if (!Number.isFinite(number) || number <= 0) return "未评分";
  return `${Math.round(number * 100)}%`;
}

function formatDetailTime(value: unknown) {
  const raw = String(value || "").trim();
  if (!raw) return "无时间";
  const time = parseApiUtcDateTime(raw);
  if (!time) return raw;
  return time.toLocaleString("zh-CN", {
    day: "2-digit",
    hour: "2-digit",
    hour12: false,
    minute: "2-digit",
    month: "2-digit",
  });
}

function formatFullDateTime(value: unknown) {
  const raw = String(value || "").trim();
  if (!raw) return "未记录";
  const time = parseApiUtcDateTime(raw);
  if (!time) return raw;
  return time.toLocaleString("zh-CN", {
    day: "2-digit",
    hour: "2-digit",
    hour12: false,
    minute: "2-digit",
    month: "2-digit",
    year: "numeric",
  }).replace(/\//g, "-");
}

function trendStatusLabel(value: unknown) {
  const key = String(value || "").trim();
  const labels: Record<string, string> = {
    burst: "爆发",
    falling: "回落",
    rising: "上升",
    stable: "稳定",
  };
  return labels[key] || key || "观察";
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

      <div v-if="hasCurrentItems" class="ideas-news-list">
        <article
          v-for="item in currentItems"
          :key="item.id"
          class="ideas-news-row studio-card-base studio-card-base--interactive"
          role="button"
          tabindex="0"
          :aria-label="`查看热点：${item.title}`"
          @click="openHotspotDetail(item)"
          @keydown.enter.prevent="openHotspotDetail(item)"
          @keydown.space.prevent="openHotspotDetail(item)"
        >
          <HotspotCover
            class="ideas-news-cover"
            :cover-url="item.coverUrl"
            :platform-logo-url="item.platformLogoUrl"
            :platform-name="item.platformLabel"
            :title="item.title"
          />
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
                <dt>平台</dt>
                <dd class="ideas-platform-fact">
                  <PlatformAvatar :name="item.platformLabel" :src="item.platformLogoUrl" size="tiny" />
                  <span>{{ item.platformLabel }}</span>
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
      </div>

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
          <PlatformAvatar
            :name="hotspotDetailDisplayItem?.platformLabel || hotspotDetailSource"
            :src="hotspotDetailDisplayItem?.platformLogoUrl"
            size="small"
          />
          <strong>{{ hotspotDetailDisplayItem?.platformLabel || hotspotDetailSource }}</strong>
          <span>/</span>
          <span>{{ hotspotDetailDisplayItem?.channelLabel || hotspotDetailItem?.channelName || "热榜" }}</span>
        </div>
      </template>
      <AppSkeleton v-if="state.hotspotDetailLoading" active :paragraph="{ rows: 6 }" />
      <AppAlert v-else-if="state.hotspotDetailError" type="error" show-icon :message="state.hotspotDetailError" />
      <div v-else-if="hotspotDetail" class="ideas-detail-layout">
        <main class="ideas-detail-main">
          <section class="ideas-detail-overview" aria-label="热点基本信息">
            <div class="ideas-detail-overview-head">
              <HotspotCover
                class="ideas-detail-cover"
                :cover-url="hotspotDetailDisplayItem?.coverUrl"
                :platform-logo-url="hotspotDetailDisplayItem?.platformLogoUrl"
                :platform-name="hotspotDetailDisplayItem?.platformLabel || hotspotDetailSource"
                :title="hotspotDetailTitle"
              />
              <div class="ideas-detail-heading">
                <div class="ideas-detail-kicker">
                  <span class="ideas-detail-industry">
                    {{ hotspotDetailIndustryLabels.join("、") || "未分类" }}
                  </span>
                  <span v-if="hotspotDetailPublishedLabel">{{ hotspotDetailPublishedLabel }} 发布</span>
                </div>
                <h3>{{ hotspotDetailTitle }}</h3>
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
                <div v-if="hotspotDetailDisplayItem?.rawMetrics.length" class="ideas-detail-raw-values">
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
              <span>{{ hotspotSources.length ? `${hotspotSources.length} 个来源` : "暂无来源" }}</span>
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
                      <small>原始热度</small><strong>{{ hotspotSourceRawHeatText(source) }}</strong>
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
      :description="selectedItem ? `基于「${selectedItem.title}」选择话题方向、内容形态和账号目标。` : ''"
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
            <span>来自后端 AI 拓展结果，按当前用户和目标平台保存</span>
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
            <AppButton
              size="small"
              :loading="state.hotspotExpansionGenerating"
              @click="requestHotspotExpansion(false)"
            >
              生成拓展
            </AppButton>
            <AppButton
              size="small"
              :loading="state.hotspotExpansionGenerating"
              @click="requestHotspotExpansion(true)"
            >
              刷新拓展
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
          <AppSkeleton v-if="state.hotspotExpansionLoading" active :paragraph="{ rows: 4 }" />
          <AppAlert
            v-else-if="state.hotspotExpansionError"
            type="error"
            show-icon
            :message="state.hotspotExpansionError"
          />
          <div v-else-if="currentExpansionItems.length" class="ideas-topic-grid ideas-expansion-grid">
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
            v-else
            type="info"
            show-icon
            message="暂无拓展结果"
            description="可以先生成拓展；如果任务刚提交，稍后刷新历史结果。"
          />
        </section>

        <section class="ideas-topic-block" aria-label="内容形态">
          <div class="ideas-modal-section-title">
            <strong>选择内容形态</strong>
            <span>保存选题时记录输出形态</span>
          </div>
          <div class="ideas-create-type-grid">
            <button
              v-for="type in HOTSPOT_CREATION_TYPE_OPTIONS"
              :key="type.key"
              type="button"
              :class="{ active: selectedCreationType === type.key }"
              @click="selectedCreationType = type.key"
            >
              <Sparkles aria-hidden="true" />
              <strong>{{ type.label }}</strong>
              <span>{{ type.description }}</span>
            </button>
          </div>
        </section>

        <section class="ideas-topic-block" aria-label="匹配账号或矩阵">
          <div class="ideas-modal-section-title">
            <strong>匹配账号 / 矩阵</strong>
            <span>发布准备阶段会回到具体账号或矩阵</span>
          </div>
          <div class="ideas-target-grid">
            <button
              v-for="target in HOTSPOT_TARGET_OPTIONS"
              :key="target.key"
              type="button"
              :class="{ active: selectedTargetKey === target.key }"
              @click="selectedTargetKey = target.key"
            >
              <Users aria-hidden="true" />
              <strong>{{ target.label }}</strong>
              <span>{{ target.platform }}</span>
              <em>{{ target.description }}</em>
            </button>
          </div>
        </section>

        <label class="ideas-brief-field">
          <span>选题补充</span>
          <AppTextarea v-model:value="creationBrief" :rows="3" />
        </label>
      </div>

      <template #footer>
        <div class="ideas-modal-summary">
          <span>{{ selectedExpansionItem?.topicTitle || "待生成拓展" }}</span>
          <ArrowUpRight aria-hidden="true" />
          <span>{{ selectedCreation?.label }}</span>
          <ArrowUpRight aria-hidden="true" />
          <span>{{ selectedTarget?.label }}</span>
        </div>
        <AppButton @click="topicModalOpen = false">先留在灵感池</AppButton>
        <AppButton
          type="primary"
          :loading="state.hotspotExpansionSelecting || state.hotspotExpansionGenerating"
          @click="confirmTopicSelection"
        >
          {{ !currentExpansionItems.length ? "生成拓展" : "保存选题" }}
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

<style scoped src="./IdeasPageView.css"></style>
