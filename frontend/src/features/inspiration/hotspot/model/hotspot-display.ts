import type { InspirationIdea, InspirationRecord } from "@/entities/inspiration";
import { parseApiUtcDateTime } from "@/shared/lib/dateTime";

export interface HotspotMetricDisplayItem {
  key: string;
  label: string;
  value: string;
}

export interface HotspotDisplayItem {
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
  /** 当前视角下的排名数字，列表左侧排名块使用；无排名时为 null。 */
  rankNumber: number | null;
  /** 报道该热点的渠道来源数，来源越多说明跨平台共振越强。 */
  sourceCount: number;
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

export interface HotspotDisplayContext {
  activeChannel: string;
  activePlatform: string;
  ideaImage: (item: InspirationIdea) => string;
  ideaTags: (item: InspirationIdea) => string[];
  ideaTime: (item: InspirationIdea) => string;
  ideaTitle: (item: InspirationIdea) => string;
  ideaUrl: (item: InspirationIdea) => string;
  sourceLabel: (item: InspirationIdea) => string;
}

export const HOTSPOT_DETAIL_SUMMARY_EXPAND_THRESHOLD = 96;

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

export function createHotspotDisplayItem(
  item: InspirationIdea,
  index: number,
  context: HotspotDisplayContext
): HotspotDisplayItem {
  const tags = context.ideaTags(item);
  const platformLabel = platformLabelFromIdea(item, context.sourceLabel);
  const channelLabel = channelLabelFromIdea(item);
  const industryLabels = industryLabelsFromIdea(item);
  const globalScope = context.activePlatform === "all" && context.activeChannel === "all";
  const platformRank = item.rankNo
    ?? firstPlatformChannel(item)["rankNo"]
    ?? evidenceRecord(item.heatEvidence)["rankNo"];
  const globalRank = Number(item["heatRankNo"] || 0);
  const rank = globalScope
    ? Number.isFinite(globalRank) && globalRank > 0
      ? globalRank
      : null
    : platformRank;
  return {
    id: String(item.id || `${platformLabel}-${channelLabel}-${index}`),
    title: context.ideaTitle(item),
    summary: String(item.summary || "暂无概述").trim(),
    source: platformLabel,
    platformLabel,
    platformLogoUrl: platformLogoUrlFromIdea(item),
    channelLabel,
    category: industryLabels[0] || "未分类",
    industryLabels,
    coverUrl: coverUrlFromIdea(item, context.ideaImage),
    globalHeatLabel: globalScope ? heatContextLabelFromIdea(item) : "",
    globalHeatValue: globalHeatValueFromIdea(item),
    showGlobalHeat: globalScope,
    publishedLabel: publishedLabelFromIdea(item, context.ideaTime),
    updatedLabel: updatedLabelFromIdea(item),
    meta: context.ideaTime(item) || "待观察",
    rankContextLabel: globalScope ? "全网排名" : "平台排名",
    rankLabel: formatDetailRank(rank),
    rankNumber: positiveRank(rank),
    sourceCount: sourceCountFromIdea(item),
    rawMetrics: rawMetricsFromIdea(item, context.sourceLabel),
    changeLabel: changeLabelFromIdea(item),
    dataSourceLabel: dataSourceLabelFromIdea(item),
    trendLabel: trendLabelFromIdea(item),
    trendNote: trendNoteFromIdea(item),
    tags,
    url: context.ideaUrl(item),
    original: item,
  };
}

export function localizeRawMetricText(value: unknown): string {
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

export function formatRawMetricValue(value: unknown): string {
  const number = Number(value);
  if (!Number.isFinite(number)) return String(value || "");
  return new Intl.NumberFormat("zh-CN", {
    maximumFractionDigits: number >= 100 ? 0 : 2,
    notation: Math.abs(number) >= 10000 ? "compact" : "standard",
  }).format(number);
}

export function rawMetricUsesSectionLabel(metric: HotspotMetricDisplayItem): boolean {
  return ["原始热度", "热度"].includes(metric.label.trim());
}

function positiveRank(value: unknown): number | null {
  const number = Number(value);
  return Number.isFinite(number) && number > 0 ? Math.round(number) : null;
}

function sourceCountFromIdea(item: InspirationIdea): number {
  const count = Number(item.channelCoverageCount || 0);
  return Number.isFinite(count) && count > 0 ? Math.round(count) : 1;
}

export function formatDetailRank(value: unknown): string {
  const number = Number(value);
  if (!Number.isFinite(number) || number <= 0) return "未记录";
  return `#${Math.round(number)}`;
}

export function formatDetailTime(value: unknown): string {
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

export function formatFullDateTime(value: unknown): string {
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

export function trendStatusLabel(value: unknown): string {
  const key = String(value || "").trim();
  const labels: Record<string, string> = {
    burst: "爆发",
    falling: "回落",
    rising: "上升",
    stable: "稳定",
  };
  return labels[key] || key || "观察";
}

function evidenceRecord(value: unknown): InspirationRecord {
  return value !== null && typeof value === "object" ? (value as InspirationRecord) : {};
}

function firstPlatformChannel(item: InspirationIdea | null | undefined): InspirationRecord {
  const channels = Array.isArray(item?.platformChannels) ? item.platformChannels : [];
  const firstChannel = channels.find((channel) => channel !== null && typeof channel === "object");
  return evidenceRecord(firstChannel);
}

function platformLabelFromIdea(
  item: InspirationIdea | null | undefined,
  sourceLabel: (item: InspirationIdea) => string
): string {
  const channel = firstPlatformChannel(item);
  const platformName = String(channel["platformName"] || item?.platformName || item?.source || "").trim();
  return platformName || sourceLabel(item || {}) || "未知平台";
}

function platformLogoUrlFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  return String(channel["platformLogoUrl"] || item?.platformLogoUrl || "").trim();
}

function channelLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  return String(channel["channelName"] || item?.channelName || channel["boardKey"] || "未标注热榜").trim();
}

function publishedLabelFromIdea(
  item: InspirationIdea | null | undefined,
  ideaTime: (item: InspirationIdea) => string
): string {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.timeEvidence);
  const displayTime = String(
    evidence["publishedAt"]
      || evidence["displayTime"]
      || channel["publishedAt"]
      || item?.publishedAt
      || item?.firstSeenAt
      || ""
  ).trim();
  return displayTime ? formatFullDateTime(displayTime) : ideaTime(item || {}) || "未记录";
}

function updatedLabelFromIdea(item: InspirationIdea | null | undefined): string {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.timeEvidence);
  const updatedTime = String(
    channel["lastSeenAt"]
      || item?.lastSeenAt
      || evidence["observedAt"]
      || evidence["capturedAt"]
      || ""
  ).trim();
  return updatedTime ? formatFullDateTime(updatedTime) : "未记录";
}

function coverUrlFromIdea(
  item: InspirationIdea | null | undefined,
  ideaImage: (item: InspirationIdea) => string
): string {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.coverEvidence);
  return String(
    channel["coverUrl"]
      || evidence["coverUrl"]
      || item?.imageUrl
      || item?.image
      || ideaImage(item || {})
      || ""
  ).trim();
}

function heatContextLabelFromIdea(item: InspirationIdea | null | undefined): string {
  return `全网热度 ${globalHeatValueFromIdea(item)}`;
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

function rawMetricsFromIdea(
  item: InspirationIdea | null | undefined,
  sourceLabel: (item: InspirationIdea) => string
): HotspotMetricDisplayItem[] {
  const channel = firstPlatformChannel(item);
  const evidence = evidenceRecord(item?.heatEvidence);
  const platformLabel = platformLabelFromIdea(item, sourceLabel);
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

function changeLabelFromIdea(item: InspirationIdea): string {
  const rankDelta = Number(item.rankDelta1h ?? item.rankDelta ?? 0);
  if (Number.isFinite(rankDelta) && rankDelta !== 0) return rankDelta > 0 ? `+${rankDelta}` : String(rankDelta);
  const status = String(item.trendStatus || "").trim();
  if (status && !["unknown", "new"].includes(status)) return trendStatusLabel(status);
  const channelCoverageCount = Number(item.channelCoverageCount || 0);
  if (Number.isFinite(channelCoverageCount) && channelCoverageCount > 1) return `${channelCoverageCount}源`;
  return "未跟踪";
}

function trendLabelFromIdea(item: InspirationIdea): string {
  const status = String(item.trendStatus || "").trim();
  if (status && !["unknown", "new"].includes(status)) return trendStatusLabel(status);
  const rankDelta = Number(item.rankDelta1h ?? item.rankDelta ?? 0);
  if (Number.isFinite(rankDelta) && rankDelta > 0) return "上升";
  if (Number.isFinite(rankDelta) && rankDelta < 0) return "回落";
  return "观察";
}

function trendNoteFromIdea(item: InspirationIdea): string {
  const rankDelta = Number(item.rankDelta1h ?? item.rankDelta ?? 0);
  if (Number.isFinite(rankDelta) && rankDelta > 0) return `近 1 小时上升 ${rankDelta} 位`;
  if (Number.isFinite(rankDelta) && rankDelta < 0) return `近 1 小时下降 ${Math.abs(rankDelta)} 位`;
  if (String(item.trendStatus || "").trim() === "stable") return "近 1 小时基本稳定";
  return "暂未形成趋势";
}

function dataSourceLabelFromIdea(item: InspirationIdea): string {
  if (Number(item.rankDelta1h ?? item.rankDelta ?? 0) !== 0) return "排名变化";
  const status = String(item.trendStatus || "").trim();
  if (status && !["unknown", "new"].includes(status)) return "趋势状态";
  const channelCoverageCount = Number(item.channelCoverageCount || 0);
  if (Number.isFinite(channelCoverageCount) && channelCoverageCount > 1) return "渠道覆盖";
  return "暂无变化";
}
