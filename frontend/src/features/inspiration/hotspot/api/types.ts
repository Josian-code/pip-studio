import type { InspirationContentStatus } from "../../api/types";

export interface HotspotApiRecord {
  [key: string]: unknown;
}
export type HotspotId = string | number;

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
  latestRawHotText?: string | undefined;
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
