import type { InspirationIdea, InspirationRecord } from "@/entities/inspiration";
import { parseApiUtcDateTime } from "@/shared/lib/dateTime";

export interface HotspotDisplayItem {
  category: string;
  changeLabel: string;
  dataSourceLabel: string;
  coverUrl: string;
  globalHeatValue: string;
  showGlobalHeat: boolean;
  id: string;
  industryLabels: string[];
  meta: string;
  original: InspirationIdea;
  platformLabel: string;
  platformLogoUrl: string;
  publishedLabel: string;
  firstSeenLabel: string;
  rankContextLabel: string;
  rankLabel: string;
  /** 当前视角下的排名数字，列表左侧排名块使用；无排名时为 null。 */
  rankNumber: number | null;
  sourceLabels: string[];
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
    globalHeatValue: formatHeatScore(item.heatScore),
    showGlobalHeat: globalScope,
    publishedLabel: publishedLabelFromIdea(item, context.ideaTime),
    firstSeenLabel: formatFullDateTime(item.firstSeenAt),
    meta: context.ideaTime(item) || "待观察",
    rankContextLabel: globalScope ? "全网排名" : "平台排名",
    rankLabel: formatDetailRank(rank),
    rankNumber: positiveRank(rank),
    sourceLabels: globalScope ? allSourceLabels(item, platformLabel) : [
      [...new Set([platformLabel, channelLabelFromIdea(item, "")].filter(Boolean))].join(" · "),
    ],
    changeLabel: changeLabelFromIdea(item),
    dataSourceLabel: dataSourceLabelFromIdea(item),
    trendLabel: trendLabelFromIdea(item),
    trendNote: trendNoteFromIdea(item),
    tags,
    url: context.ideaUrl(item),
    original: item,
  };
}

export function formatRawMetricValue(value: unknown): string {
  const number = Number(value);
  if (!Number.isFinite(number)) return String(value || "");
  return new Intl.NumberFormat("zh-CN", {
    maximumFractionDigits: number >= 100 ? 0 : 2,
    notation: Math.abs(number) >= 10000 ? "compact" : "standard",
  }).format(number);
}

function positiveRank(value: unknown): number | null {
  const number = Number(value);
  return Number.isFinite(number) && number > 0 ? Math.round(number) : null;
}

function allSourceLabels(item: InspirationIdea, platformLabel: string): string[] {
  if (item.sourceLabels?.length) return item.sourceLabels;
  const names = (item.platformChannels || [])
    .map((channel) => [...new Set([channel?.["platformName"], channel?.["channelName"]].filter(Boolean))].join(" · "))
    .filter(Boolean);
  return names.length ? [...new Set(names)] : [platformLabel];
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

function channelLabelFromIdea(item: InspirationIdea | null | undefined, fallback = "未标注热榜"): string {
  const channel = firstPlatformChannel(item);
  return String(channel["channelName"] || item?.channelName || channel["boardKey"] || fallback).trim();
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

export function formatHeatScore(value: number | undefined): string {
  return typeof value === "number" && Number.isFinite(value) && value >= 0
    ? value.toLocaleString("zh-CN", { maximumFractionDigits: 2 })
    : "未记录";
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
