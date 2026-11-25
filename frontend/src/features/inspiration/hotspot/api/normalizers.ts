import { resolvePlatformLogoUrl } from "@/entities/platform/config/platformLogoAssets";
import { normalizeInspirationContentStatus } from "../../api/types";
import type {
  HotspotApiRecord,
  HotspotId,
  HotspotCacheStatus,
  HotspotPlatformChannel,
  HotspotHeatEvidence,
  HotspotTimeEvidence,
  HotspotCoverEvidence,
  HotspotFieldCoverage,
  HotspotFailedChannel,
  HotspotChannelHealthSummary,
  HotspotItem,
  HotspotChannel,
  HotspotIndustry,
  HotspotFilterPayload,
  HotspotInventory,
  HotspotPagination,
  HotspotListPayload,
  HotspotRefreshPayload,
  HotspotDetailIndustry,
  HotspotDetailChannelOccurrence,
  HotspotTrendSnapshot,
  HotspotTrendPayload,
  HotspotDetail,
  HotspotExpansionCreatePayload,
  HotspotExpansionItem,
  HotspotExpansion,
  HotspotArticlePreview,
  HotspotChannelStatus,
} from "./types";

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
    heatScore: item?.["heatScore"] == null ? undefined : Number(item["heatScore"]),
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
    sourceLabels: Array.isArray(item?.["sourceLabels"])
      ? item["sourceLabels"].filter((name): name is string => typeof name === "string" && !!name.trim())
      : [],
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
    title: String(channel?.["title"] ?? ""),
    summary: String(channel?.["summary"] ?? ""),
    platformKey: String(channel?.["platformKey"] ?? ""),
    platformLogoUrl: resolvePlatformLogoUrl(channel?.["platformLogoUrl"]),
    platformName: String(channel?.["platformName"] ?? ""),
    channelItemKey: String(channel?.["channelItemKey"] ?? ""),
    externalId: String(channel?.["externalId"] ?? ""),
    channelUrl: String(channel?.["channelUrl"] ?? ""),
    contentAvailable: Boolean(channel?.["contentAvailable"] ?? false),
    contentStatus: normalizeInspirationContentStatus(channel?.["contentStatus"]),
    latestRank: Number(channel?.["latestRank"] ?? 0),
    latestRawHotText: String(channel?.["latestRawHotText"] ?? ""),
    latestRawHotValue: channel?.["latestRawHotValue"] == null ? undefined : Number(channel["latestRawHotValue"]),
    heatScore: channel?.["heatScore"] == null ? undefined : Number(channel["heatScore"]),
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
