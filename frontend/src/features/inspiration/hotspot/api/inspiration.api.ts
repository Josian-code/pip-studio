import { resolvePlatformLogoUrl } from "@/entities/platform/config/platformLogoAssets";
import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import { normalizeInspirationContentStatus } from "../../api/inspiration.api";
import type {
  InspirationContentFetchResult,
  InspirationContentStatus,
  InspirationContentStatusResult,
  InspirationSubscriptionDetail,
} from "../../api/inspiration.api";

export type {
  InspirationContentFetchResult,
  InspirationContentStatusResult,
  InspirationSubscriptionDetail,
} from "../../api/inspiration.api";

interface HotspotApiRecord {
  [key: string]: unknown;
}
type HotspotId = string | number;

export type HotspotCacheStatus = "fresh" | "rebuilt" | "fallback" | "empty" | "stale" | string;

export interface HotspotPlatformChannel extends HotspotApiRecord {
  boardKey?: string | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  coverUrl?: string | undefined;
  heatReason?: string | undefined;
  metricJson?: string | undefined;
  metricType?: string | undefined;
  platformKey?: string | undefined;
  platformLogoUrl?: string | undefined;
  platformName?: string | undefined;
  publishedAt?: string | undefined;
  rankNo?: number | undefined;
  rawHeatText?: string | undefined;
  rawHeatValue?: number | undefined;
}

export interface HotspotHeatEvidence extends HotspotApiRecord {
  heatConfidence?: number | undefined;
  heatReason?: string | undefined;
  heatVersion?: string | undefined;
  metricJson?: string | undefined;
  metricType?: string | undefined;
  metricUnit?: string | undefined;
  rankNo?: number | undefined;
  rawHeatText?: string | undefined;
  rawHeatValue?: number | undefined;
  sourceWeight?: number | undefined;
}

export interface HotspotTimeEvidence extends HotspotApiRecord {
  capturedAt?: string | undefined;
  displaySource?: string | undefined;
  displayTime?: string | undefined;
  observedAt?: string | undefined;
  publishedAt?: string | undefined;
  publishedAtConfidence?: number | undefined;
  publishedAtPrecision?: string | undefined;
  publishedAtRawText?: string | undefined;
}

export interface HotspotCoverEvidence extends HotspotApiRecord {
  coverConfidence?: number | undefined;
  coverFallbackReason?: string | undefined;
  coverSource?: string | undefined;
  coverUrl?: string | undefined;
}

export interface HotspotFieldCoverage extends HotspotApiRecord {
  coverCoverage?: number | undefined;
  metricCoverage?: number | undefined;
  publishedAtCoverage?: number | undefined;
  titleCoverage?: number | undefined;
  totalItems?: number | undefined;
  urlCoverage?: number | undefined;
}

export interface HotspotFailedChannel extends HotspotApiRecord {
  channelKey?: string | undefined;
  channelName?: string | undefined;
  errorCode?: string | undefined;
  errorMessage?: string | undefined;
  platformKey?: string | undefined;
  platformName?: string | undefined;
}

export type HotspotChannelHealthSummary = HotspotApiRecord;

export interface HotspotItem extends HotspotApiRecord {
  channelItemId?: HotspotId | undefined;
  channelItemKey?: string | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  contentType?: string | undefined;
  heatScore?: number | undefined;
  id?: HotspotId | undefined;
  displayTitle?: string | undefined;
  firstSeenAt?: string | undefined;
  fitLabel?: string | undefined;
  heatConfidence?: number | undefined;
  heatEvidence?: HotspotHeatEvidence | undefined;
  heatReason?: string | undefined;
  industries?: HotspotDetailIndustry[] | undefined;
  imageUrl?: string | undefined;
  lastSeenAt?: string | undefined;
  platformKey?: string | undefined;
  platformLogoUrl?: string | undefined;
  platformName?: string | undefined;
  platformChannels?: HotspotPlatformChannel[] | undefined;
  publishedAt?: string | undefined;
  heatDelta1h?: number | undefined;
  heatDelta6h?: number | undefined;
  heatDelta24h?: number | undefined;
  heatDelta7d?: number | undefined;
  heatRankNo?: number | undefined;
  hotspotKey?: string | undefined;
  rankDelta?: number | undefined;
  rankDelta1h?: number | undefined;
  rankDelta6h?: number | undefined;
  rankDelta24h?: number | undefined;
  rankDelta7d?: number | undefined;
  rankNo?: number | undefined;
  rawHeatText?: string | undefined;
  rawHeatValue?: number | undefined;
  source?: string | undefined;
  channelCoverageCount?: number | undefined;
  sourceHost?: string | undefined;
  region?: string | undefined;
  regionLabel?: string | undefined;
  summary?: string | undefined;
  tags?: string[] | undefined;
  trendStatus?: string | undefined;
  timeLabel?: string | undefined;
  timeEvidence?: HotspotTimeEvidence | undefined;
  title?: string | undefined;
  translatedTitle?: string | undefined;
  url?: string | undefined;
  coverEvidence?: HotspotCoverEvidence | undefined;
  fieldCoverage?: HotspotFieldCoverage | undefined;
  cacheStatus?: HotspotCacheStatus | undefined;
  partial?: boolean | undefined;
}

export interface HotspotChannel extends HotspotApiRecord {
  channelId?: HotspotId | undefined;
  collectMode?: string | undefined;
  contentType?: string | undefined;
  count?: number | undefined;
  defaultIndustry?: string | undefined;
  enabled?: boolean | undefined;
  key?: string | undefined;
  label?: string | undefined;
  language?: string | undefined;
  platformId?: HotspotId | undefined;
  platformKey?: string | undefined;
  platformLogoUrl?: string | undefined;
  platformName?: string | undefined;
  primaryHotlist?: boolean | undefined;
  region?: string | undefined;
  status?: string | undefined;
}

export interface HotspotIndustry extends HotspotApiRecord {
  count?: number | undefined;
  enabled?: boolean | undefined;
  key?: string | undefined;
  label?: string | undefined;
}

export interface HotspotFilterPayload extends HotspotApiRecord {
  channels: HotspotChannel[];
  industries: HotspotIndustry[];
}

export interface HotspotInventory extends HotspotApiRecord {
  currentCount?: number | undefined;
  filling?: boolean | undefined;
  source?: string | undefined;
  targetCount?: number | undefined;
}

export interface HotspotPagination extends HotspotApiRecord {
  hasMore: boolean;
  limit: number;
  nextOffset: number;
  offset: number;
  total: number;
}

export interface HotspotListPayload extends HotspotApiRecord {
  ok?: boolean | undefined;
  cacheStatus?: HotspotCacheStatus | undefined;
  channels?: HotspotChannel[] | undefined;
  cooldownSeconds?: number | undefined;
  failedChannels?: HotspotFailedChannel[] | undefined;
  fetchedAt?: string | undefined;
  hotspotInventory?: HotspotInventory | undefined;
  items?: HotspotItem[] | undefined;
  nextRefreshAt?: string | undefined;
  pagination?: HotspotPagination | undefined;
  partial?: boolean | undefined;
  rateLimited?: boolean | undefined;
  refreshRecommended?: boolean | undefined;
  retryAfterAt?: string | undefined;
  channelHealthSummary?: HotspotChannelHealthSummary | undefined;
  staleAt?: string | undefined;
}

export interface HotspotRefreshPayload extends HotspotApiRecord {
  ok?: boolean | undefined;
  message?: string | undefined;
  refreshedCount?: number | undefined;
  count?: number | undefined;
  failedCount?: number | undefined;
  skippedCount?: number | undefined;
  cooldownCount?: number | undefined;
  channelCount?: number | undefined;
  plannedChannelCount?: number | undefined;
  executedChannelCount?: number | undefined;
  partialChannelCount?: number | undefined;
  degradedChannelCount?: number | undefined;
  qualitySnapshotCount?: number | undefined;
  cacheUpdatedCount?: number | undefined;
  trendPointCount?: number | undefined;
  partial?: boolean | undefined;
  failedChannels?: HotspotFailedChannel[] | undefined;
  rateLimitedChannels?: HotspotFailedChannel[] | undefined;
  commandId?: number | undefined;
  commandStatus?: string | undefined;
  jobId?: number | undefined;
  jobStatus?: string | undefined;
  traceId?: string | undefined;
}

export interface HotspotDetailIndustry extends HotspotApiRecord {
  key?: string | undefined;
  label?: string | undefined;
  confidence?: number | undefined;
  evidence?: string | undefined;
  classifierVersion?: string | undefined;
  classifiedBy?: string | undefined;
  manualCorrected?: boolean | undefined;
}

export interface HotspotDetailChannelOccurrence extends HotspotApiRecord {
  channelId?: HotspotId | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  channelItemKey?: string | undefined;
  channelUrl?: string | undefined;
  contentAvailable?: boolean | undefined;
  contentStatus?: InspirationContentStatus | undefined;
  id?: HotspotId | undefined;
  platformKey?: string | undefined;
  platformLogoUrl?: string | undefined;
  platformName?: string | undefined;
  externalId?: string | undefined;
  latestRank?: number | undefined;
  latestRawHotValue?: number | undefined;
  heatScore?: number | undefined;
  firstSeenAt?: string | undefined;
  lastSeenAt?: string | undefined;
}

export interface HotspotTrendSnapshot extends HotspotApiRecord {
  capturedAt?: string | undefined;
  channelKey?: string | undefined;
  heatRankNo?: number | undefined;
  rawHeatValue?: number | undefined;
  rawHeatText?: string | undefined;
  metricJson?: string | undefined;
  heatScore?: number | undefined;
  heatDelta?: number | undefined;
  rankDelta?: number | undefined;
  trendStatus?: string | undefined;
  observationStatus?: string | undefined;
  observationReason?: string | undefined;
  missCount?: number | undefined;
  surge?: boolean | undefined;
  surgeReason?: string | undefined;
  heatVersion?: string | undefined;
}

export interface HotspotTrendPayload extends HotspotApiRecord {
  cacheStatus?: HotspotCacheStatus | undefined;
  empty?: boolean | undefined;
  fetchedAt?: string | undefined;
  heatVersion?: string | undefined;
  hotspotKey?: string | undefined;
  latestPoint?: HotspotTrendSnapshot | null | undefined;
  points: HotspotTrendSnapshot[];
  rankScope?: "global" | "channel" | string | undefined;
  surge?: boolean | undefined;
  surgeReason?: string | undefined;
  timeRange?: string | undefined;
  trendStatus?: string | undefined;
}

export interface HotspotDetail extends HotspotApiRecord {
  item: HotspotItem;
  industries: HotspotDetailIndustry[];
  channelOccurrences: HotspotDetailChannelOccurrence[];
}

export interface HotspotExpansionCreatePayload extends HotspotApiRecord {
  contentForm?: string | undefined;
  coreViewpoint?: string | undefined;
  hotspotItemId?: HotspotId | undefined;
  outline?: string[] | undefined;
  referenceLinks?: string[] | undefined;
  riskTips?: string[] | undefined;
  sourceType?: string | undefined;
  targetAccountId?: HotspotId | undefined;
  targetPlatformKey?: string | undefined;
  title?: string | undefined;
}

export interface HotspotExpansionItem extends HotspotApiRecord {
  angleType?: string | undefined;
  contentForm?: string | undefined;
  coreViewpoint?: string | undefined;
  createPayload?: HotspotExpansionCreatePayload | undefined;
  id?: HotspotId | undefined;
  sessionItemId?: HotspotId | undefined;
  outline?: string[] | undefined;
  recommendedPlatformKey?: string | undefined;
  reference?: HotspotApiRecord | undefined;
  riskTips?: string[] | undefined;
  selected?: boolean | undefined;
  sortWeight?: number | undefined;
  targetAudience?: string | undefined;
  topicTitle?: string | undefined;
}

export interface HotspotExpansion extends HotspotApiRecord {
  commandId?: HotspotId | undefined;
  context?: HotspotApiRecord | undefined;
  errorCode?: string | undefined;
  errorMessage?: string | undefined;
  sessionId?: string | undefined;
  expiresAt?: string | undefined;
  cacheStatus?: string | undefined;
  generationStatus?: string | undefined;
  status?: string | undefined;
  hotspot?: HotspotItem | undefined;
  items: HotspotExpansionItem[];
  jobId?: HotspotId | undefined;
  rateLimited?: boolean | undefined;
  cooldownSeconds?: number | undefined;
  retryAfterAt?: string | undefined;
  quotaStatus?: string | undefined;
}

export interface HotspotArticlePreview extends HotspotApiRecord {
  author?: string | undefined;
  cacheKey?: string | undefined;
  cacheStatus?: string | undefined;
  canonicalUrl?: string | undefined;
  contentHash?: string | undefined;
  cooldownSeconds?: number | undefined;
  excerpts?: string[] | undefined;
  extractConfidence?: number | undefined;
  extractStatus?: string | undefined;
  fetchedAt?: string | undefined;
  finalUrl?: string | undefined;
  hotspotKey?: string | undefined;
  itemId?: HotspotId | undefined;
  platformKey?: string | undefined;
  publishedAt?: string | undefined;
  rateLimited?: boolean | undefined;
  retryAfterAt?: string | undefined;
  riskTips?: string[] | undefined;
  channelKey?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
  url?: string | undefined;
}

export interface HotspotChannelStatus extends HotspotApiRecord {
  channelId?: number | undefined;
  platformKey?: string | undefined;
  platformName?: string | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  channelProjectRefs?: string[] | undefined;
  region?: string | undefined;
  language?: string | undefined;
  contentType?: string | undefined;
  defaultIndustry?: string | undefined;
  collectMode?: string | undefined;
  refreshIntervalSeconds?: number | undefined;
  authRequired?: boolean | undefined;
  antiBotLevel?: string | undefined;
  status?: string | undefined;
  licenseRisk?: string | undefined;
  healthStatus?: string | undefined;
  collectable?: boolean | undefined;
  collectBlockReason?: string | undefined;
  consecutiveSuccessCount?: number | undefined;
  consecutiveFailureCount?: number | undefined;
  lastSuccessTime?: string | undefined;
  lastFailureTime?: string | undefined;
  lastErrorCode?: string | undefined;
  lastErrorMessage?: string | undefined;
  avgLatencyMillis?: number | undefined;
  lastRunTriggerType?: string | undefined;
  lastRunStatus?: string | undefined;
  lastRunStartedTime?: string | undefined;
  lastRunFinishedTime?: string | undefined;
  lastFetchedCount?: number | undefined;
  lastInsertedCount?: number | undefined;
  lastUpdatedCount?: number | undefined;
  lastFailedCount?: number | undefined;
  lastRunErrorCode?: string | undefined;
  lastRunErrorMessage?: string | undefined;
  lastRunLatencyMillis?: number | undefined;
  qualityScore?: number | undefined;
  qualityLevel?: string | undefined;
  qualityReason?: string | undefined;
}

export interface HotspotChannelStatusQuery {
  status?: string | undefined;
  region?: string | undefined;
  collectMode?: string | undefined;
  limit?: string | number | undefined;
  offset?: string | number | undefined;
}

export interface HotspotChannelRefreshQuery {
  channelKey: string;
}

export interface HotspotDetailQuery {
  channelKey?: string | undefined;
  hotspotKey?: string | undefined;
  itemId?: HotspotId | undefined;
  url?: string | undefined;
}

export interface HotspotSourceQuery {
  channelItemId: HotspotId;
  hotspotItemId: HotspotId;
}

export interface HotspotTrendQuery {
  channelKey?: string | undefined;
  hotspotKey?: string | undefined;
  itemId?: HotspotId | undefined;
  rankScope?: "global" | "channel" | string | undefined;
  timeRange?: "6h" | "24h" | "7d" | string | undefined;
  url?: string | undefined;
}

export interface HotspotExpansionSessionQuery {
  sessionId: string;
}

export interface HotspotExpansionGenerateRequest {
  angleCount?: number | undefined;
  channelKey?: string | undefined;
  contentForm?: string | undefined;
  force?: boolean | undefined;
  hotspotKey?: string | undefined;
  itemId?: HotspotId | undefined;
  targetAccountId?: HotspotId | undefined;
  targetPlatformKey?: string | undefined;
  url?: string | undefined;
}

export interface HotspotExpansionSelectRequest {
  sessionId: string;
  sessionItemId: HotspotId;
}

export interface HotspotArticlePreviewRequest {
  channelKey?: string | undefined;
  hotspotKey?: string | undefined;
  itemId?: HotspotId | undefined;
  url?: string | undefined;
  workspaceScoped?: boolean | undefined;
}

function numberField(source: HotspotApiRecord | null | undefined, key: string, fallback: number): number {
  return Number(source?.[key] ?? fallback);
}

function idField(source: HotspotApiRecord | null | undefined, key: string): HotspotId | undefined {
  const value = source?.[key];
  return value === null || value === undefined || value === "" ? undefined : (value as HotspotId);
}

function recordField(value: unknown): HotspotApiRecord | undefined {
  return value !== null && typeof value === "object" ? (value as HotspotApiRecord) : undefined;
}

function recordArrayField(value: unknown): HotspotApiRecord[] {
  return Array.isArray(value) ? value.filter((item) => item !== null && typeof item === "object") as HotspotApiRecord[] : [];
}

function evidenceRecord<T extends HotspotApiRecord>(value: unknown): T | undefined {
  const record = recordField(value);
  return record ? ({ ...record } as T) : undefined;
}

/**
 * 归一化热点分页信息。
 * @param raw 后端分页原始数据。
 * @param loadedCount 当前已加载条数。
 * @param pageSize 默认分页大小。
 * @returns 前端分页结构，不改变后端业务状态。
 */
export function normalizeHotspotPagination(
  raw: HotspotApiRecord | null | undefined,
  loadedCount = 0,
  pageSize = 10
): HotspotPagination {
  const limit = numberField(raw, "limit", pageSize) || pageSize;
  const offset = numberField(raw, "offset", 0);
  const total = numberField(raw, "total", loadedCount);
  const nextOffset = Number(raw?.["nextOffset"] ?? offset + loadedCount);
  return {
    hasMore: Boolean(raw?.["hasMore"] ?? nextOffset < total),
    limit,
    nextOffset,
    offset,
    total,
  };
}

function normalizeStringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.map((item) => String(item || "").trim()).filter(Boolean) : [];
}

/**
 * 归一化单条热点记录。
 * @param item 后端热点原始数据。
 * @returns 前端热点卡片数据，不改变后端业务状态。
 */
export function normalizeHotspotItem(item: HotspotApiRecord | null | undefined): HotspotItem {
  return {
    cacheStatus: String(item?.["cacheStatus"] ?? ""),
    channelItemId: item?.["channelItemId"] as HotspotId | undefined,
    channelItemKey: String(item?.["channelItemKey"] ?? ""),
    channelKey: String(item?.["channelKey"] ?? ""),
    channelName: String(item?.["channelName"] ?? ""),
    contentType: String(item?.["contentType"] ?? ""),
    coverEvidence: evidenceRecord<HotspotCoverEvidence>(item?.["coverEvidence"]),
    heatScore: Number(item?.["heatScore"] ?? 0),
    displayTitle: String(item?.["displayTitle"] ?? item?.["title"] ?? ""),
    fieldCoverage: evidenceRecord<HotspotFieldCoverage>(item?.["fieldCoverage"]),
    firstSeenAt: String(item?.["firstSeenAt"] ?? ""),
    fitLabel: String(item?.["fitLabel"] ?? ""),
    heatConfidence: Number(item?.["heatConfidence"] ?? 0),
    heatEvidence: evidenceRecord<HotspotHeatEvidence>(item?.["heatEvidence"]),
    heatReason: String(item?.["heatReason"] ?? ""),
    id: item?.["id"] as HotspotId | undefined,
    industries: Array.isArray(item?.["industries"])
      ? item["industries"].map((industry) => normalizeHotspotDetailIndustry(industry as HotspotApiRecord))
      : [],
    imageUrl: String(item?.["imageUrl"] ?? ""),
    lastSeenAt: String(item?.["lastSeenAt"] ?? ""),
    partial: Boolean(item?.["partial"] ?? false),
    platformKey: String(item?.["platformKey"] ?? ""),
    platformLogoUrl: resolvePlatformLogoUrl(item?.["platformLogoUrl"]),
    platformName: String(item?.["platformName"] ?? ""),
    platformChannels: recordArrayField(item?.["platformChannels"]).map((channel) => ({
      ...channel,
      channelKey: String(channel["channelKey"] ?? ""),
      channelName: String(channel["channelName"] ?? ""),
      metricJson: String(channel["metricJson"] ?? ""),
      platformLogoUrl: resolvePlatformLogoUrl(channel["platformLogoUrl"]),
    }) as HotspotPlatformChannel),
    publishedAt: String(item?.["publishedAt"] ?? ""),
    heatDelta1h: Number(item?.["heatDelta1h"] ?? 0),
    heatDelta6h: Number(item?.["heatDelta6h"] ?? 0),
    heatDelta24h: Number(item?.["heatDelta24h"] ?? 0),
    heatDelta7d: Number(item?.["heatDelta7d"] ?? 0),
    heatRankNo: Number(item?.["heatRankNo"] ?? 0),
    hotspotKey: String(item?.["hotspotKey"] ?? ""),
    rankDelta: Number(item?.["rankDelta"] ?? 0),
    rankDelta1h: Number(item?.["rankDelta1h"] ?? item?.["rankDelta"] ?? 0),
    rankDelta6h: Number(item?.["rankDelta6h"] ?? 0),
    rankDelta24h: Number(item?.["rankDelta24h"] ?? 0),
    rankDelta7d: Number(item?.["rankDelta7d"] ?? 0),
    rankNo: Number(item?.["rankNo"] ?? 0),
    rawHeatText: String(item?.["rawHeatText"] ?? ""),
    rawHeatValue: Number(item?.["rawHeatValue"] ?? 0),
    source: String(item?.["source"] ?? ""),
    channelCoverageCount: Number(item?.["channelCoverageCount"] ?? 0),
    sourceHost: String(item?.["sourceHost"] ?? ""),
    region: String(item?.["region"] ?? ""),
    regionLabel: String(item?.["regionLabel"] ?? ""),
    summary: String(item?.["summary"] ?? ""),
    tags: normalizeStringArray(item?.["tags"]),
    timeEvidence: evidenceRecord<HotspotTimeEvidence>(item?.["timeEvidence"]),
    trendStatus: String(item?.["trendStatus"] ?? ""),
    timeLabel: String(item?.["timeLabel"] ?? ""),
    title: String(item?.["title"] ?? ""),
    translatedTitle: String(item?.["translatedTitle"] ?? ""),
    url: String(item?.["url"] ?? ""),
  };
}

/**
 * 归一化热点列表。
 * @param items 后端热点数组或未知输入。
 * @returns 前端热点列表，不改变后端业务状态。
 */
export function normalizeHotspotItems(items: unknown): HotspotItem[] {
  return Array.isArray(items) ? items.map((item) => normalizeHotspotItem(item as HotspotApiRecord)) : [];
}

/**
 * 归一化热点详情行业分类。
 * @param industry 后端行业分类原始数据。
 * @returns 前端行业分类数据，不改变后端业务状态。
 */
export function normalizeHotspotDetailIndustry(
  industry: HotspotApiRecord | null | undefined
): HotspotDetailIndustry {
  return {
    key: String(industry?.["key"] ?? ""),
    label: String(industry?.["label"] ?? ""),
    confidence: Number(industry?.["confidence"] ?? 0),
    evidence: String(industry?.["evidence"] ?? ""),
    classifierVersion: String(industry?.["classifierVersion"] ?? ""),
    classifiedBy: String(industry?.["classifiedBy"] ?? ""),
    manualCorrected: Boolean(industry?.["manualCorrected"] ?? false),
  };
}

/**
 * 归一化热点详情渠道命中。
 * @param channel 后端渠道命中原始数据。
 * @returns 前端渠道命中数据，不改变后端业务状态。
 */
export function normalizeHotspotDetailChannelOccurrence(
  channel: HotspotApiRecord | null | undefined
): HotspotDetailChannelOccurrence {
  return {
    id: channel?.["id"] as HotspotId | undefined,
    channelId: channel?.["channelId"] as HotspotId | undefined,
    channelKey: String(channel?.["channelKey"] ?? ""),
    channelName: String(channel?.["channelName"] ?? ""),
    platformKey: String(channel?.["platformKey"] ?? ""),
    platformLogoUrl: resolvePlatformLogoUrl(channel?.["platformLogoUrl"]),
    platformName: String(channel?.["platformName"] ?? ""),
    channelItemKey: String(channel?.["channelItemKey"] ?? ""),
    externalId: String(channel?.["externalId"] ?? ""),
    channelUrl: String(channel?.["channelUrl"] ?? ""),
    contentAvailable: Boolean(channel?.["contentAvailable"] ?? false),
    contentStatus: normalizeInspirationContentStatus(channel?.["contentStatus"]),
    latestRank: Number(channel?.["latestRank"] ?? 0),
    latestRawHotValue: Number(channel?.["latestRawHotValue"] ?? 0),
    heatScore: Number(channel?.["heatScore"] ?? 0),
    firstSeenAt: String(channel?.["firstSeenAt"] ?? ""),
    lastSeenAt: String(channel?.["lastSeenAt"] ?? ""),
  };
}

/**
 * 归一化热点趋势快照。
 * @param snapshot 后端趋势快照原始数据。
 * @returns 前端趋势快照数据，不改变后端业务状态。
 */
export function normalizeHotspotTrendSnapshot(snapshot: HotspotApiRecord | null | undefined): HotspotTrendSnapshot {
  return {
    capturedAt: String(snapshot?.["capturedAt"] ?? ""),
    channelKey: String(snapshot?.["channelKey"] ?? ""),
    heatRankNo: Number(snapshot?.["heatRankNo"] ?? 0),
    rawHeatValue: Number(snapshot?.["rawHeatValue"] ?? 0),
    rawHeatText: String(snapshot?.["rawHeatText"] ?? ""),
    metricJson: String(snapshot?.["metricJson"] ?? ""),
    heatScore: Number(snapshot?.["heatScore"] ?? 0),
    heatDelta: Number(snapshot?.["heatDelta"] ?? 0),
    rankDelta: Number(snapshot?.["rankDelta"] ?? 0),
    trendStatus: String(snapshot?.["trendStatus"] ?? ""),
    observationStatus: String(snapshot?.["observationStatus"] ?? ""),
    observationReason: String(snapshot?.["observationReason"] ?? ""),
    missCount: Number(snapshot?.["missCount"] ?? 0),
    surge: Boolean(snapshot?.["surge"] ?? false),
    surgeReason: String(snapshot?.["surgeReason"] ?? ""),
    heatVersion: String(snapshot?.["heatVersion"] ?? ""),
  };
}

/**
 * 归一化热点短窗口趋势。
 * @param trend 后端趋势响应原始数据。
 * @returns 前端趋势图可用数据，不改变后端业务状态。
 */
export function normalizeHotspotTrend(trend: HotspotApiRecord | null | undefined): HotspotTrendPayload {
  const points = Array.isArray(trend?.["points"])
    ? trend["points"].map((point) => normalizeHotspotTrendSnapshot(point as HotspotApiRecord))
    : [];
  const latestPoint = recordField(trend?.["latestPoint"])
    ? normalizeHotspotTrendSnapshot(trend?.["latestPoint"] as HotspotApiRecord)
    : points[points.length - 1] || null;
  return {
    cacheStatus: String(trend?.["cacheStatus"] ?? ""),
    empty: Boolean(trend?.["empty"] ?? points.length === 0),
    fetchedAt: String(trend?.["fetchedAt"] ?? ""),
    heatVersion: String(trend?.["heatVersion"] ?? latestPoint?.heatVersion ?? ""),
    hotspotKey: String(trend?.["hotspotKey"] ?? ""),
    latestPoint,
    points,
    rankScope: String(trend?.["rankScope"] ?? "global"),
    surge: Boolean(trend?.["surge"] ?? latestPoint?.surge ?? false),
    surgeReason: String(trend?.["surgeReason"] ?? latestPoint?.surgeReason ?? ""),
    timeRange: String(trend?.["timeRange"] ?? "24h"),
    trendStatus: String(trend?.["trendStatus"] ?? latestPoint?.trendStatus ?? (points.length ? "" : "unknown")),
  };
}

/**
 * 归一化热点详情。
 * @param detail 后端热点详情原始数据。
 * @returns 前端热点详情数据，不改变后端业务状态。
 */
export function normalizeHotspotDetail(detail: HotspotApiRecord | null | undefined): HotspotDetail {
  return {
    item: normalizeHotspotItem(detail?.["item"] as HotspotApiRecord | null | undefined),
    industries: Array.isArray(detail?.["industries"])
      ? detail["industries"].map((industry) => normalizeHotspotDetailIndustry(industry as HotspotApiRecord))
      : [],
    channelOccurrences: Array.isArray(detail?.["channelOccurrences"])
      ? detail["channelOccurrences"].map((channel) => normalizeHotspotDetailChannelOccurrence(channel as HotspotApiRecord))
      : [],
  };
}

/**
 * 归一化热点拓展选题引用参数。
 * @param payload 后端选题引用参数。
 * @returns 热点模块内保存的选题引用上下文。
 */
export function normalizeHotspotExpansionCreatePayload(
  payload: HotspotApiRecord | null | undefined
): HotspotExpansionCreatePayload {
  return {
    sourceType: String(payload?.["sourceType"] ?? ""),
    hotspotItemId: idField(payload, "hotspotItemId"),
    title: String(payload?.["title"] ?? ""),
    contentForm: String(payload?.["contentForm"] ?? ""),
    outline: normalizeStringArray(payload?.["outline"]),
    coreViewpoint: String(payload?.["coreViewpoint"] ?? ""),
    referenceLinks: normalizeStringArray(payload?.["referenceLinks"]),
    riskTips: normalizeStringArray(payload?.["riskTips"]),
    targetAccountId: idField(payload, "targetAccountId"),
    targetPlatformKey: String(payload?.["targetPlatformKey"] ?? ""),
  };
}

/**
 * 归一化热点个性化拓展选题包。
 * @param item 后端选题包原始数据。
 * @returns 前端拓展弹层可展示的选题包。
 */
export function normalizeHotspotExpansionItem(item: HotspotApiRecord | null | undefined): HotspotExpansionItem {
  return {
    id: idField(item, "id"),
    sessionItemId: idField(item, "sessionItemId"),
    topicTitle: String(item?.["topicTitle"] ?? ""),
    angleType: String(item?.["angleType"] ?? ""),
    recommendedPlatformKey: String(item?.["recommendedPlatformKey"] ?? ""),
    contentForm: String(item?.["contentForm"] ?? ""),
    targetAudience: String(item?.["targetAudience"] ?? ""),
    coreViewpoint: String(item?.["coreViewpoint"] ?? ""),
    outline: normalizeStringArray(item?.["outline"]),
    reference: recordField(item?.["reference"]),
    riskTips: normalizeStringArray(item?.["riskTips"]),
    createPayload: normalizeHotspotExpansionCreatePayload(item?.["createPayload"] as HotspotApiRecord | null | undefined),
    sortWeight: Number(item?.["sortWeight"] ?? 0),
    selected: Boolean(item?.["selected"] ?? false),
  };
}

/**
 * 归一化一次热点个性化拓展结果。
 * @param expansion 后端拓展响应原始数据。
 * @returns 前端拓展结果。
 */
export function normalizeHotspotExpansion(expansion: HotspotApiRecord | null | undefined): HotspotExpansion {
  const status = String(expansion?.["status"] ?? expansion?.["generationStatus"] ?? "");
  return {
    sessionId: String(expansion?.["sessionId"] ?? ""),
    expiresAt: String(expansion?.["expiresAt"] ?? ""),
    cacheStatus: String(expansion?.["cacheStatus"] ?? ""),
    generationStatus: String(expansion?.["generationStatus"] ?? status),
    status,
    commandId: idField(expansion, "commandId"),
    jobId: idField(expansion, "jobId"),
    hotspot: expansion?.["hotspot"] ? normalizeHotspotItem(expansion["hotspot"] as HotspotApiRecord) : undefined,
    context: recordField(expansion?.["context"]),
    items: Array.isArray(expansion?.["items"])
      ? expansion["items"].map((item) => normalizeHotspotExpansionItem(item as HotspotApiRecord))
      : [],
    errorCode: String(expansion?.["errorCode"] ?? ""),
    errorMessage: String(expansion?.["errorMessage"] ?? ""),
    rateLimited: Boolean(expansion?.["rateLimited"] ?? false),
    cooldownSeconds: Number(expansion?.["cooldownSeconds"] ?? 0),
    retryAfterAt: String(expansion?.["retryAfterAt"] ?? ""),
    quotaStatus: String(expansion?.["quotaStatus"] ?? ""),
  };
}

/**
 * 归一化热点原文按需预览结果。只保留引用摘要、摘录和质量字段，不承载完整正文。
 * @param preview 后端原文预览响应原始数据。
 * @returns 前端详情和拓展弹层可展示的引用预览。
 */
export function normalizeHotspotArticlePreview(preview: HotspotApiRecord | null | undefined): HotspotArticlePreview {
  return {
    author: String(preview?.["author"] ?? ""),
    cacheKey: String(preview?.["cacheKey"] ?? ""),
    cacheStatus: String(preview?.["cacheStatus"] ?? ""),
    canonicalUrl: String(preview?.["canonicalUrl"] ?? ""),
    contentHash: String(preview?.["contentHash"] ?? ""),
    cooldownSeconds: Number(preview?.["cooldownSeconds"] ?? 0),
    excerpts: normalizeStringArray(preview?.["excerpts"]),
    extractConfidence: Number(preview?.["extractConfidence"] ?? 0),
    extractStatus: String(preview?.["extractStatus"] ?? ""),
    fetchedAt: String(preview?.["fetchedAt"] ?? ""),
    finalUrl: String(preview?.["finalUrl"] ?? ""),
    hotspotKey: String(preview?.["hotspotKey"] ?? ""),
    itemId: idField(preview, "itemId"),
    platformKey: String(preview?.["platformKey"] ?? ""),
    publishedAt: String(preview?.["publishedAt"] ?? ""),
    rateLimited: Boolean(preview?.["rateLimited"] ?? false),
    retryAfterAt: String(preview?.["retryAfterAt"] ?? ""),
    riskTips: normalizeStringArray(preview?.["riskTips"]),
    channelKey: String(preview?.["channelKey"] ?? ""),
    summary: String(preview?.["summary"] ?? ""),
    title: String(preview?.["title"] ?? ""),
    url: String(preview?.["url"] ?? ""),
  };
}

/**
 * 归一化热点渠道状态。
 * @param source 后端渠道状态原始数据。
 * @returns 前端渠道状态数据，不改变后端业务状态。
 */
export function normalizeHotspotChannelStatus(source: HotspotApiRecord | null | undefined): HotspotChannelStatus {
  return {
    channelId: Number(source?.["channelId"] ?? 0),
    platformKey: String(source?.["platformKey"] ?? ""),
    platformName: String(source?.["platformName"] ?? ""),
    channelKey: String(source?.["channelKey"] ?? ""),
    channelName: String(source?.["channelName"] ?? ""),
    channelProjectRefs: normalizeStringArray(source?.["channelProjectRefs"]),
    region: String(source?.["region"] ?? ""),
    language: String(source?.["language"] ?? ""),
    contentType: String(source?.["contentType"] ?? ""),
    defaultIndustry: String(source?.["defaultIndustry"] ?? ""),
    collectMode: String(source?.["collectMode"] ?? ""),
    refreshIntervalSeconds: Number(source?.["refreshIntervalSeconds"] ?? 0),
    authRequired: Boolean(source?.["authRequired"] ?? false),
    antiBotLevel: String(source?.["antiBotLevel"] ?? ""),
    status: String(source?.["status"] ?? ""),
    licenseRisk: String(source?.["licenseRisk"] ?? ""),
    healthStatus: String(source?.["healthStatus"] ?? ""),
    collectable: Boolean(source?.["collectable"] ?? false),
    collectBlockReason: String(source?.["collectBlockReason"] ?? ""),
    consecutiveSuccessCount: Number(source?.["consecutiveSuccessCount"] ?? 0),
    consecutiveFailureCount: Number(source?.["consecutiveFailureCount"] ?? 0),
    lastSuccessTime: String(source?.["lastSuccessTime"] ?? ""),
    lastFailureTime: String(source?.["lastFailureTime"] ?? ""),
    lastErrorCode: String(source?.["lastErrorCode"] ?? ""),
    lastErrorMessage: String(source?.["lastErrorMessage"] ?? ""),
    avgLatencyMillis: Number(source?.["avgLatencyMillis"] ?? 0),
    lastRunTriggerType: String(source?.["lastRunTriggerType"] ?? ""),
    lastRunStatus: String(source?.["lastRunStatus"] ?? ""),
    lastRunStartedTime: String(source?.["lastRunStartedTime"] ?? ""),
    lastRunFinishedTime: String(source?.["lastRunFinishedTime"] ?? ""),
    lastFetchedCount: Number(source?.["lastFetchedCount"] ?? 0),
    lastInsertedCount: Number(source?.["lastInsertedCount"] ?? 0),
    lastUpdatedCount: Number(source?.["lastUpdatedCount"] ?? 0),
    lastFailedCount: Number(source?.["lastFailedCount"] ?? 0),
    lastRunErrorCode: String(source?.["lastRunErrorCode"] ?? ""),
    lastRunErrorMessage: String(source?.["lastRunErrorMessage"] ?? ""),
    lastRunLatencyMillis: Number(source?.["lastRunLatencyMillis"] ?? 0),
    qualityScore: Number(source?.["qualityScore"] ?? 0),
    qualityLevel: String(source?.["qualityLevel"] ?? ""),
    qualityReason: String(source?.["qualityReason"] ?? ""),
  };
}

/**
 * 归一化热点渠道状态列表。
 * @param sources 后端渠道状态数组或未知输入。
 * @returns 前端渠道状态列表，不改变后端业务状态。
 */
export function normalizeHotspotChannelStatuses(sources: unknown): HotspotChannelStatus[] {
  return Array.isArray(sources) ? sources.map((source) => normalizeHotspotChannelStatus(source as HotspotApiRecord)) : [];
}

export interface HotspotListQuery {
  channelId?: HotspotId | undefined;
  channelKey?: string | undefined;
  contentType?: string | undefined;
  followScope?: "all" | "followed" | undefined;
  industryKey?: string | undefined;
  keyword?: string | undefined;
  language?: string | undefined;
  limit?: string | number | undefined;
  offset?: string | number | undefined;
  platformId?: HotspotId | undefined;
  platformKey?: string | undefined;
  publishedEnd?: string | undefined;
  publishedStart?: string | undefined;
  region?: string | undefined;
  sort?: string | undefined;
}

/**
 * 查询热点和灵感列表。
 * @param query 分页和来源筛选条件。
 * @returns 热点列表、渠道和分页信息，不改变后端业务状态。
 */
export function getHotspots(query: HotspotListQuery = {}) {
  return apiGet<HotspotListPayload>("/inspiration/hotspot/list", { query });
}

/**
 * 查询热点详情。
 * @param query 热点 ID。
 * @returns 热点详情，不改变后端业务状态。
 */
export function getHotspotDetail(query: HotspotDetailQuery) {
  return apiGet<HotspotDetail>("/inspiration/hotspot/detail", { query });
}

/**
 * 查询归一化热点下的单个来源阅读详情。
 */
export function getHotspotSourceDetail(query: HotspotSourceQuery) {
  return apiGet<InspirationSubscriptionDetail>("/inspiration/hotspot/source/detail", { query })
    .then((detail) => ({
      ...detail,
      contentStatus: normalizeInspirationContentStatus(detail.contentStatus),
    }));
}

/**
 * 提交热点来源原文补齐任务。
 */
export function fetchHotspotSourceContent(query: HotspotSourceQuery) {
  const formData = new FormData();
  formData.append("hotspotItemId", String(query.hotspotItemId));
  formData.append("channelItemId", String(query.channelItemId));
  return apiPostForm<InspirationContentFetchResult>("/inspiration/hotspot/source/content/fetch", formData)
    .then((result) => ({
      ...result,
      contentStatus: normalizeInspirationContentStatus(result.contentStatus),
    }));
}

/**
 * 查询热点来源原文补齐状态。
 */
export function getHotspotSourceContentStatus(query: HotspotSourceQuery) {
  return apiGet<InspirationContentStatusResult>("/inspiration/hotspot/source/content/status", { query })
    .then((result) => ({
      ...result,
      contentStatus: normalizeInspirationContentStatus(result.contentStatus),
    }));
}

/**
 * 查询热点短窗口趋势。
 * @param query 热点 ID 或稳定 key、时间范围。
 * @returns 热点趋势点，不改变后端业务状态。
 */
export function getHotspotTrend(query: HotspotTrendQuery) {
  return apiGet<HotspotTrendPayload>("/inspiration/hotspot/trend", { query });
}

/**
 * 查询一次热点拓展 Redis 临时 session。
 * @param query 发散 session ID。
 * @returns 临时发散结果，不固化未选择的 AI 输出。
 */
export function getHotspotExpansionSession(query: HotspotExpansionSessionQuery) {
  return apiGet<HotspotExpansion>("/inspiration/hotspot/expansion/session", { query });
}

/**
 * 提交热点个性化拓展生成任务。
 * @param payload 热点、账号、平台和生成数量参数。
 * @returns 拓展任务响应，会创建 Command 和 Job。
 */
export function generateHotspotExpansion(payload: HotspotExpansionGenerateRequest) {
  return apiPostJson<HotspotExpansion>("/inspiration/hotspot/expansion/generate", payload);
}

/**
 * 选择一个热点拓展选题包并取得选题引用参数。
 * @param payload 拓展记录和选题包 ID。
 * @returns 选题引用参数，会标记选题包已被选择；当前不创建正文。
 */
export function selectHotspotExpansion(payload: HotspotExpansionSelectRequest) {
  return apiPostJson<HotspotExpansionCreatePayload>("/inspiration/hotspot/expansion/select", payload);
}

/**
 * 按需预览热点原文摘要和摘录。
 * @param payload 热点条目、原文链接和缓存作用域。
 * @returns 原文引用预览，只写 Redis 短缓存，不保存完整正文。
 */
export function previewHotspotArticle(payload: HotspotArticlePreviewRequest) {
  return apiPostJson<HotspotArticlePreview>("/inspiration/hotspot/article/preview", payload);
}

/**
 * 查询热点渠道状态。
 * @param query 渠道状态、区域、采集模式和分页筛选条件。
 * @returns 热点渠道状态列表，不改变后端业务状态。
 */
export function getHotspotChannelStatuses(query: HotspotChannelStatusQuery = {}) {
  return apiGet<HotspotChannelStatus[]>("/inspiration/hotspot/channel/status", { query });
}

/**
 * 一次查询热榜页面需要的渠道和行业筛选项。
 * @returns 热榜筛选项，不改变后端业务状态。
 */
export function getHotspotFilters() {
  return apiGet<HotspotFilterPayload>("/inspiration/hotspot/filter");
}

/**
 * 请求热点列表刷新提示。
 * @returns 刷新提示结果；普通用户入口不会触发后端热点采集。
 */
export function refreshHotspots() {
  return apiPostJson<HotspotRefreshPayload>("/inspiration/hotspot/refresh", {});
}

/**
 * 请求单个热点渠道刷新提示。
 * @param query 渠道 key。
 * @returns 刷新提示结果；普通用户入口不会触发单渠道采集 Job。
 */
export function refreshHotspotChannel(query: HotspotChannelRefreshQuery) {
  return apiPostJson<HotspotRefreshPayload>("/inspiration/hotspot/channel/refresh", {}, { query });
}
