import type { InspirationMedia, InspirationSubscriptionItem } from "../api";
import { parseApiUtcDateTime } from "@/shared/lib/dateTime";

export type InspirationMediaAsset = InspirationMedia;

export function socialFeedKey(item: InspirationSubscriptionItem) {
  const url = item.sourceUrl || item.canonicalUrl;
  return url ? `${item.channelId}:${url}` : item.itemId;
}

export interface InspirationMetricDisplay {
  key: string;
  label: string;
  value: string;
}

interface InspirationIndustry {
  key?: string | undefined;
  label?: string | undefined;
  name?: string | undefined;
}

const METRIC_LABELS: Record<string, string> = {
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
  commentcount: "评论",
  comments: "评论",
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
  likecount: "点赞",
  likes: "点赞",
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
  replies: "回复",
  replycount: "回复",
  repost: "转发",
  reposts: "转发",
  salecount: "销量",
  sales: "销量",
  share: "转发",
  sharecount: "转发",
  shares: "转发",
  starcount: "星标",
  stars: "星标",
  starstoday: "今日新增",
  subscribercount: "订阅",
  subscribers: "订阅",
  totalstars: "总星标",
  upvotes: "点赞",
  view: "浏览",
  viewcount: "浏览",
  views: "浏览",
  watchcount: "观看",
  watches: "观看",
};

/**
 * 返回指定类型的第一个有效媒体地址。
 */
export function inspirationMediaUrl(
  item: InspirationSubscriptionItem,
  type: "audio" | "image" | "video"
): string {
  const asset = (item.mediaPreview || []).find(
    (candidate) => candidate.type === type && String(candidate.sourceUrl || "").trim()
  );
  return String(asset?.sourceUrl || "").trim();
}

/**
 * 返回后端已确认可以由浏览器直接播放的媒体地址。
 */
export function inspirationPlayableMediaUrl(
  item: InspirationSubscriptionItem,
  type: "audio" | "video"
): string {
  const asset = (item.mediaPreview || []).find(
    (candidate) =>
      candidate.type === type
      && candidate.playbackAvailable
      && candidate.playbackMode === "direct"
      && String(candidate.playbackUrl || candidate.sourceUrl || "").trim()
  );
  return String(asset?.playbackUrl || asset?.sourceUrl || "").trim();
}

/**
 * 返回媒体条目的海报地址，避免把视频文件地址直接交给图片组件。
 */
export function inspirationMediaPosterUrl(
  item: InspirationSubscriptionItem,
  type: "audio" | "image" | "video"
): string {
  const assets = item.mediaPreview || [];
  const asset = assets.find(
    (candidate) => candidate.type === type && String(candidate.posterUrl || "").trim()
  );
  const explicitPoster = String(asset?.posterUrl || "").trim();
  if (explicitPoster) return explicitPoster;

  const providerAsset = assets.find((candidate) => candidate.type === type);
  const provider = String(providerAsset?.provider || "").trim().toLowerCase();
  const providerMediaId = String(providerAsset?.providerMediaId || "").trim();
  if (provider === "youtube" && /^[A-Za-z0-9_-]{11}$/.test(providerMediaId)) {
    return `https://i.ytimg.com/vi/${providerMediaId}/hqdefault.jpg`;
  }
  return "";
}

/**
 * 订阅时间统一使用包含年月日和时分的中文格式。
 */
export function formatInspirationFeedTime(value: string | undefined): string {
  if (!value) return "时间未知";
  const date = parseApiUtcDateTime(value);
  if (!date) return value;
  return new Intl.DateTimeFormat("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
}

/**
 * 解析订阅内容关联的行业标签。
 */
export function inspirationIndustryLabels(item: InspirationSubscriptionItem): string[] {
  const raw = String(item.industryJson || "").trim();
  if (!raw || raw === "[]") return [];
  try {
    const industries = JSON.parse(raw) as unknown;
    if (!Array.isArray(industries)) return [];
    return [...new Set(
      industries
        .filter((industry): industry is InspirationIndustry => Boolean(industry && typeof industry === "object"))
        .map((industry) => String(industry.label || industry.name || industry.key || "").trim())
        .filter(Boolean)
    )].slice(0, 3);
  } catch {
    return [];
  }
}

/**
 * 返回订阅来源真实提供的阅读、点赞、评论等指标，不为缺失数据造值。
 */
export function inspirationMetricDisplays(
  item: InspirationSubscriptionItem
): InspirationMetricDisplay[] {
  const metrics = parseMetricRecord(item.metricJson);
  const displays = Object.entries(metrics)
    .map(([key, value]) => metricDisplay(key, value))
    .filter((metric): metric is InspirationMetricDisplay => metric !== null)
    .map((metric) => qualifyHeatMetricLabel(metric, item.platformName))
    .slice(0, 5);
  if (displays.length) return displays;

  const rawText = String(item.rawHeatText || "").trim();
  const rawValue = Number(item.rawHeatValue);
  const unavailable = !rawText || ["unavailable", "unknown", "none"].includes(rawText.toLowerCase());
  if (!item.heatAvailable && unavailable && (!Number.isFinite(rawValue) || rawValue <= 0)) return [];
  return [{
    key: "raw-heat",
    label: qualifyHeatLabel(inferRawMetricLabel(rawText) || "来源热度", item.platformName),
    value: Number.isFinite(rawValue) && rawValue > 0
      ? formatMetricValue(rawValue)
      : localizeMetricText(rawText) || "未记录",
  }];
}

function qualifyHeatMetricLabel(
  metric: InspirationMetricDisplay,
  platformName: string | undefined
): InspirationMetricDisplay {
  return {
    ...metric,
    label: qualifyHeatLabel(metric.label, platformName),
  };
}

function qualifyHeatLabel(label: string, platformName: string | undefined): string {
  if (!["热度", "原始热度", "来源热度"].includes(label)) return label;
  const platform = String(platformName || "").trim();
  return platform ? `${platform}热度` : "来源热度";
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

function parseMetricRecord(value: string | undefined): Record<string, unknown> {
  const raw = String(value || "").trim();
  if (!raw || raw === "{}") return {};
  try {
    const parsed = JSON.parse(raw) as unknown;
    return parsed !== null && typeof parsed === "object" && !Array.isArray(parsed)
      ? parsed as Record<string, unknown>
      : {};
  } catch {
    return {};
  }
}

function metricDisplay(key: string, value: unknown): InspirationMetricDisplay | null {
  if (value === null || value === undefined || typeof value === "boolean" || typeof value === "object") {
    return null;
  }
  const text = String(value).trim();
  if (!text || text.length > 28) return null;
  const numericValue = Number(text.replace(/,/g, ""));
  const label = metricLabel(key);
  if (!label) return null;
  return {
    key,
    label,
    value: Number.isFinite(numericValue)
      ? formatMetricValue(numericValue)
      : localizeMetricText(text),
  };
}

function metricLabel(value: string): string | null {
  const raw = String(value || "").trim();
  const normalized = raw.toLowerCase().replace(/[_-]/g, "");
  if (METRIC_LABELS[normalized]) return METRIC_LABELS[normalized];
  if (/[\u3400-\u9fff]/u.test(raw)) return raw.includes("自定义") ? null : raw;

  const tokens = raw
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .replace(/[^a-zA-Z0-9]+/g, " ")
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .filter(Boolean);
  const translated = tokens.map((token) => METRIC_LABELS[token] || {
      amount: "数量",
      average: "平均",
      avg: "平均",
      count: "数量",
      current: "当前",
      daily: "每日",
      delta: "变化",
      growth: "增长",
      online: "在线",
      peak: "峰值",
      rank: "排名",
      rate: "比例",
      ratio: "比例",
      score: "评分",
      today: "今日",
      total: "总计",
      unique: "独立",
      user: "用户",
      users: "用户",
      value: "数值",
      weekly: "每周",
    }[token]);
  if (!translated.length || translated.some((label) => !label || label === "自定义")) return null;
  return [...new Set(translated)].join("");
}

function formatMetricValue(value: number): string {
  if (!Number.isFinite(value)) return "未记录";
  if (Math.abs(value) >= 100000000) return `${stripZeros(value / 100000000)}亿`;
  if (Math.abs(value) >= 10000) return `${stripZeros(value / 10000)}万`;
  return new Intl.NumberFormat("zh-CN", { maximumFractionDigits: 2 }).format(value);
}

function stripZeros(value: number): string {
  const formatted = value.toFixed(value >= 100 ? 0 : value >= 10 ? 1 : 2);
  return formatted.includes(".") ? formatted.replace(/\.?0+$/, "") : formatted;
}

function localizeMetricText(value: string): string {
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
    .replace(/\bclicks?\b/gi, "点击");
}
