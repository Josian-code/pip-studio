import { apiGet, apiPostJson } from "@/shared/api/request";

export interface AdminPage<T> {
  records: T[];
  totalCount: number;
}

export interface AdminOverview {
  platformCount: number;
  hotlistPlatformCount: number;
  availableHotlistPlatformCount: number;
  noChannelPlatformCount: number;
  platformNewCount: number;
  channelCount: number;
  availableChannelCount: number;
  hotlistChannelCount: number;
  availableHotlistChannelCount: number;
  channelNewCount: number;
  hotlistRecentContentChannelCount: number;
  availableSubscriptionChannelCount: number;
  directlySubscribableChannelCount: number;
  parameterTemplateCount: number;
  manualRequiredChannelCount: number;
  abnormalChannelCount: number;
  activeSubscriptionCount: number;
  activeSubscriptionWorkspaceCount: number;
  activeSubscribedChannelCount: number;
  activeSubscribedRecentContentChannelCount: number;
  completedRunCount: number;
  successfulRunCount: number;
  failedRunCount: number;
  emptyRunCount: number;
  successRate?: number | null;
  averageLatencyMillis?: number | null;
  latestCollectFinishedTime?: string | null;
  validItemCount: number;
  runtimeIncidentCount: number;
  governanceBacklogCount: number;
  newIssueCount: number;
  collectionFailedIssueCount: number;
  collectionOverdueIssueCount: number;
  noSnapshotIssueCount: number;
  activeChannelItemCount: number;
  activeHotspotCount: number;
  multiChannelHotspotCount: number;
  crossPlatformHotspotCount: number;
  range: "24h" | "7d";
  collectionScope: "all" | "hotlist" | "subscription";
  scheduledRunCount: number;
  scheduledSuccessCount: number;
  scheduledPartialCount: number;
  scheduledFailedCount: number;
  scheduledRunningCount: number;
  scheduleCompletionRate?: number | null;
  currentBacklogCount: number;
  overdueBacklogCount: number;
  trend: AdminOverviewTrendPoint[];
  triggerBreakdown: AdminOverviewTrigger[];
  channelBreakdown: AdminOverviewBreakdown[];
  windowStart?: string | null;
  windowEnd?: string | null;
  asOfTime?: string | null;
}

export interface AdminOverviewTrendPoint {
  bucketTime?: string | null;
  runCount: number;
  scheduledRunCount: number;
  scheduledSuccessfulRunCount: number;
  scheduledPartialRunCount: number;
  scheduledFailedRunCount: number;
  scheduledRunningRunCount: number;
  completedRunCount: number;
  successfulRunCount: number;
  partialRunCount: number;
  failedRunCount: number;
  runningRunCount: number;
  authoritativeSnapshotCount: number;
  contentUpdatedCount: number;
  successRate?: number | null;
  completionRate?: number | null;
  validItemCount: number;
  averageLatencyMillis?: number | null;
}

export interface AdminOverviewTrigger {
  triggerType: string;
  runCount: number;
  successfulRunCount: number;
  failedRunCount: number;
  validItemCount: number;
  successRate?: number | null;
}

export interface AdminOverviewBreakdown {
  dimension: string;
  segment: string;
  channelCount: number;
}

export interface AdminIssue {
  issueType: string;
  severity: string;
  objectType: string;
  objectId?: number | null;
  objectKey?: string | null;
  objectName?: string | null;
  platformId?: number | null;
  platformKey?: string | null;
  platformName?: string | null;
  reasonCode?: string | null;
  reasonSummary?: string | null;
  affectedUserCount?: number | null;
  affectedWorkspaceCount?: number | null;
  firstDetectedTime?: string | null;
  lastDetectedTime?: string | null;
  asOfTime?: string | null;
}

export interface AdminPlatform {
  platformId: number;
  platformKey: string;
  platformName: string;
  platformType?: string | null;
  region?: string | null;
  language?: string | null;
  timezone?: string | null;
  homeUrl?: string | null;
  logoUrl?: string | null;
  logoStatus?: string | null;
  logoSourceKind?: string | null;
  logoQualityTier?: string | null;
  logoWidth?: number | null;
  logoHeight?: number | null;
  logoHotspotReady?: boolean | null;
  aliases?: string[];
  catalogVisible?: boolean;
  lifecycleStatus?: string | null;
  heatWeight?: number | null;
  sortWeight?: number | null;
  version?: number | null;
  updateTime?: string | null;
  asOfTime?: string | null;
  channelKeys?: string[];
  collectModes?: string[];
  channelCount?: number | null;
  executableChannelCount?: number | null;
  templateChannelCount?: number | null;
  configuredHotlistChannelCount?: number | null;
  availableHotlistChannelCount?: number | null;
  configuredSubscriptionChannelCount?: number | null;
  availableSubscriptionChannelCount?: number | null;
  abnormalChannelCount?: number | null;
  collectableChannelCount?: number | null;
  healthStatus?: string | null;
  collectionStatus?: string | null;
  qualityLevel?: string | null;
  qualityScore?: number | null;
  qualityReason?: string | null;
  lastRunStatus?: string | null;
  lastRunFinishedTime?: string | null;
  lastSuccessTime?: string | null;
  nextCollectTime?: string | null;
  activeHotspotCount?: number | null;
  coverCoverageRate?: number | null;
  publishedAtCoverageRate?: number | null;
  heatEvidenceCoverageRate?: number | null;
  openRiskCount?: number | null;
  highestRiskLevel?: string | null;
  latestErrorCode?: string | null;
  latestErrorMessage?: string | null;
  favoriteUserCount?: number | null;
  favoriteWorkspaceCount?: number | null;
  subscriptionCount?: number | null;
  subscriptionWorkspaceCount?: number | null;
}

export interface AdminChannel {
  channelId: number;
  channelKey: string;
  channelName: string;
  channelDescription?: string | null;
  sourceScope?: string | null;
  workspaceId?: number | null;
  platformId?: number | null;
  platformKey?: string | null;
  platformName?: string | null;
  iconUrl?: string | null;
  sourceKind?: string | null;
  collectMode?: string | null;
  adapterCode?: string | null;
  authMode?: string | null;
  credentialStatus?: string | null;
  sourceUrlSummary?: string | null;
  homeUrl?: string | null;
  regionOverride?: string | null;
  languageOverride?: string | null;
  timezoneOverride?: string | null;
  entryType?: string | null;
  hotlistEnabled?: boolean;
  subscriptionEnabled?: boolean;
  primaryHotlist?: boolean;
  recommendedInspirationType?: string | null;
  hotlistCatalogVisible?: boolean;
  subscriptionCatalogVisible?: boolean;
  followable?: boolean;
  collectable?: boolean;
  collectBlockReasonCode?: string | null;
  hotlistDiscoverable?: boolean;
  hotlistDiscoverBlockReasonCode?: string | null;
  subscriptionDiscoverable?: boolean;
  subscriptionDiscoverBlockReasonCode?: string | null;
  followBlockReasonCode?: string | null;
  existingUserReadable?: boolean;
  readBlockReasonCode?: string | null;
  collectPolicy?: string | null;
  configSchemaVersion?: string | null;
  refreshIntervalSeconds?: number | null;
  priority?: number | null;
  lifecycleStatus?: string | null;
  configStatus?: string | null;
  complianceStatus?: string | null;
  manualRequired?: boolean;
  manualRequiredReason?: string | null;
  heatWeight?: number | null;
  sortWeight?: number | null;
  version?: number | null;
  updateTime?: string | null;
  lastAttemptTime?: string | null;
  lastSnapshotTime?: string | null;
  lastSuccessTime?: string | null;
  lastRunStatus?: string | null;
  lastErrorCode?: string | null;
  lastErrorMessage?: string | null;
  nextCollectTime?: string | null;
  subscriptionCount?: number | null;
  subscriptionWorkspaceCount?: number | null;
}

export interface AdminChannelConfigField {
  fieldKey: string;
  label: string;
  inputType: "text" | "number" | "boolean" | "select";
  description?: string | null;
  placeholder?: string | null;
  required?: boolean;
  value?: string | number | boolean | null;
  options?: string[];
}

export interface AdminChannelConfigSchema {
  channelId?: number | null;
  schemaVersion: string;
  sourceKind: string;
  collectMode: string;
  entryType: string;
  fields: AdminChannelConfigField[];
  configuredFieldCount?: number | null;
  advancedFieldKeys?: string[];
  templateSchema?: Record<string, unknown>;
  sourceUrlConfigured?: boolean;
  credentialStatus?: string | null;
  asOfTime?: string | null;
}

export interface AdminRun {
  recordId: number;
  channelId?: number | null;
  channelKey?: string | null;
  channelName?: string | null;
  platformId?: number | null;
  platformKey?: string | null;
  platformName?: string | null;
  jobId?: number | null;
  triggerType?: string | null;
  recordType?: string | null;
  collectMode?: string | null;
  stage?: string | null;
  status?: string | null;
  statusReason?: string | null;
  snapshotAuthoritative?: boolean;
  startedTime?: string | null;
  finishedTime?: string | null;
  latencyMillis?: number | null;
  fetchedCount?: number | null;
  validCount?: number | null;
  invalidCount?: number | null;
  insertedCount?: number | null;
  updatedCount?: number | null;
  unchangedCount?: number | null;
  failedCount?: number | null;
  skippedCount?: number | null;
  observationCount?: number | null;
  normalizedCount?: number | null;
  qualityScore?: number | null;
  qualityLevel?: string | null;
  qualityReason?: string | null;
  riskType?: string | null;
  riskLevel?: string | null;
  nextAction?: string | null;
  errorCode?: string | null;
  errorMessage?: string | null;
  executionSnapshotSummary?: string | null;
  diagnosticSummary?: string | null;
}

export interface AdminChannelItem {
  itemId: number;
  channelId: number;
  title: string;
  summary?: string | null;
  author?: string | null;
  sourceUrl?: string | null;
  canonicalUrl?: string | null;
  coverUrl?: string | null;
  contentFormat?: string | null;
  publishedTime?: string | null;
  feedTime?: string | null;
  currentRankNo?: number | null;
  heatAvailable?: boolean;
  currentRawHeatText?: string | null;
  currentRawHeatValue?: number | null;
  heatScore?: number | null;
  presenceStatus?: string | null;
  lastSeenTime?: string | null;
  updateTime?: string | null;
}

export interface AdminDependency {
  dependencyKey: string;
  dependencyName: string;
  enabled?: boolean;
  status?: string | null;
  affectedCapability?: string | null;
  fallbackCapability?: string | null;
  reasonCode?: string | null;
  responseTimeMillis?: number | null;
  probeType?: string | null;
  checkedTime?: string | null;
  expiresTime?: string | null;
}

export interface AdminRetention {
  dataType: string;
  retentionDays?: number | null;
  source?: string | null;
  protectedReferenceCount?: number | null;
  lastCleanupTime?: string | null;
  lastCleanupStatus?: string | null;
  lastCleanupReason?: string | null;
  lastCleanupDeletedCount?: number | null;
  nextCleanupTime?: string | null;
  asOfTime?: string | null;
}

export interface AdminBatchPolicy {
  configVersion: string;
  maxTargets: number;
  previewTtlSeconds: number;
  chunkSize: number;
  maxConcurrency: number;
  objectTimeoutSeconds: number;
  jobTimeoutSeconds: number;
  maxRetries: number;
  source?: string | null;
  asOfTime?: string | null;
}

export interface AdminProfile {
  profileId: number;
  configType: string;
  configVersion: string;
  status: string;
  runtimeStatus?: string | null;
  runtimeStatusReason?: string | null;
  title?: string | null;
  summary?: string | null;
  publishedTime?: string | null;
  updateTime?: string | null;
}

export interface AdminCatalogStatus {
  platformCount: number;
  channelCount: number;
  hotlistChannelCount: number;
  subscriptionChannelCount: number;
  dualCapabilityChannelCount: number;
  executableChannelCount: number;
  templateChannelCount: number;
  workspaceChannelCount: number;
  latestPlatformUpdateTime?: string | null;
  latestChannelUpdateTime?: string | null;
  asOfTime?: string | null;
}

export interface AdminSubscriptionSummary {
  channelId: number;
  subscriptionCount: number;
  workspaceCount: number;
  inspirationTypeCounts?: Record<string, number>;
  webSubStatus?: string | null;
  webSubVerificationStatus?: string | null;
  webSubFailureCount?: number | null;
  webSubLastErrorCode?: string | null;
  webSubLastErrorMessage?: string | null;
  asOfTime?: string | null;
}

export interface AdminRunItem {
  observationId: number;
  collectRecordId: number;
  itemTitle?: string | null;
  capturedTime?: string | null;
  hitInRecord?: boolean;
  rankNo?: number | null;
  heatRankNo?: number | null;
  heatSource?: string | null;
  rawHeatText?: string | null;
  rawHeatValue?: number | null;
  heatScore?: number | null;
  hotspotItemId?: number | null;
  observationStatus?: string | null;
  observationReason?: string | null;
}

export interface AdminRunEvidence {
  recordId: number;
  available?: boolean;
  contentType?: string | null;
  sizeBytes?: number | null;
  payloadHash?: string | null;
  expiresTime?: string | null;
  unavailableReasonCode?: string | null;
  diagnosticSummary?: string | null;
}

export interface AdminHotspot {
  hotspotId: number;
  hotspotKey?: string | null;
  title: string;
  summary?: string | null;
  primaryChannelItemId?: number | null;
  sourceCount?: number | null;
  heatScore?: number | null;
  heatChange?: number | null;
  heatScoreTime?: string | null;
  channelCoverageCount?: number | null;
  platformCoverageCount?: number | null;
  trendStatus?: string | null;
  firstSeenTime?: string | null;
  lastSeenTime?: string | null;
  displayStatus?: string | null;
  suppressionReason?: string | null;
  mergeEvidenceSummary?: string | null;
  updateTime?: string | null;
  asOfTime?: string | null;
}

export interface AdminHotspotSource {
  itemId: number;
  channelId?: number | null;
  channelKey?: string | null;
  channelName?: string | null;
  platformId?: number | null;
  platformKey?: string | null;
  platformName?: string | null;
  title?: string | null;
  sourceUrl?: string | null;
  canonicalUrl?: string | null;
  currentRankNo?: number | null;
  currentRawHeatText?: string | null;
  currentRawHeatValue?: number | null;
  heatScore?: number | null;
  metricJson?: string | null;
  publishedTime?: string | null;
  lastSeenTime?: string | null;
  presenceStatus?: string | null;
}

export interface AdminAudit {
  auditId: number;
  operatorUserId?: number | null;
  resourceType?: string | null;
  resourceId?: number | null;
  action?: string | null;
  beforeStatus?: string | null;
  afterStatus?: string | null;
  result?: string | null;
  code?: string | null;
  commandId?: number | null;
  jobId?: number | null;
  summaryJson?: string | null;
  createTime?: string | null;
}

export interface AdminFieldChange {
  fieldCode: string;
  fieldName: string;
  beforeValue?: string | null;
  afterValue?: string | null;
  highRisk?: boolean | null;
}

export interface AdminChangePreview {
  previewToken: string;
  objectType: "platform" | "channel" | string;
  objectId: number;
  objectVersion: number;
  riskLevel: string;
  affectedChannelCount?: number | null;
  affectedSubscriptionCount?: number | null;
  affectedWorkspaceCount?: number | null;
  rebuildRequired?: boolean | null;
  reasonRequired?: boolean | null;
  blockingReasonCodes?: string[];
  changes?: AdminFieldChange[];
  asOfTime?: string | null;
  expiresTime?: string | null;
}

export interface AdminChannelCollectJob {
  channelId: number;
  channelKey: string;
  action: "collect" | "validate" | "recover" | string;
  accepted?: boolean | null;
  alreadyActive?: boolean | null;
  commandId?: number | null;
  commandStatus?: string | null;
  jobId?: number | null;
  jobStatus?: string | null;
  traceId?: string | null;
  message?: string | null;
}

export interface AdminBatchPreview {
  previewToken: string;
  action: string;
  snapshotHash?: string | null;
  matchedCount?: number | null;
  eligibleCount?: number | null;
  blockedCount?: number | null;
  affectedSubscriptionCount?: number | null;
  affectedWorkspaceCount?: number | null;
  riskLevel?: string | null;
  reasonRequired?: boolean | null;
  blockingReasonCodes?: string[];
  impactSummary?: string | null;
  asOfTime?: string | null;
  expiresTime?: string | null;
}

export interface AdminBatchJob {
  action: string;
  accepted?: boolean | null;
  alreadyActive?: boolean | null;
  matchedCount?: number | null;
  blockedCount?: number | null;
  commandId?: number | null;
  commandStatus?: string | null;
  jobId?: number | null;
  jobStatus?: string | null;
  traceId?: string | null;
  message?: string | null;
}

export interface AdminBatchResultItem {
  channelId?: number | null;
  channelKey?: string | null;
  status?: string | null;
  reasonCode?: string | null;
  message?: string | null;
}

export interface AdminBatchResultPage {
  jobId: number;
  commandId?: number | null;
  commandStatus?: string | null;
  jobStatus?: string | null;
  jobMessage?: string | null;
  traceId?: string | null;
  action?: string | null;
  artifactStatus?: string | null;
  paginationMode?: string | null;
  total?: number | null;
  succeeded?: number | null;
  failed?: number | null;
  skipped?: number | null;
  conflicted?: number | null;
  cancelled?: number | null;
  records: AdminBatchResultItem[];
  totalCount: number;
  artifactTime?: string | null;
}

export interface AdminExecutionTask {
  id?: number | null;
  jobId?: number | null;
  commandId?: number | null;
  type?: string | null;
  status?: string | null;
  statusLabel?: string | null;
  message?: string | null;
  outputJson?: string | null;
  cancelRequested?: boolean | null;
  startedAt?: string | null;
  finishedAt?: string | null;
  updatedAt?: string | null;
}

export interface AdminExecutionTaskDetail {
  task?: AdminExecutionTask | null;
}

export interface AdminExecutionTaskAction {
  ok?: boolean | null;
  message?: string | null;
  task?: AdminExecutionTask | null;
}

export interface AdminPlatformCreatePayload {
  platformKey: string;
  platformName: string;
  platformType: string;
  region: string;
  language: string;
  timezone: string;
  homeUrl: string;
  logoSourceUrl: string;
  logoStorageKey: string;
  aliases: string[];
  catalogVisible: boolean;
  lifecycleStatus: string;
  heatWeight: number;
  sortWeight: number;
}

export interface AdminPlatformUpdatePayload extends Omit<
  AdminPlatformCreatePayload,
  "logoSourceUrl" | "logoStorageKey"
> {
  version: number;
  logoSourceUrl?: string;
  logoStorageKey?: string;
  reason?: string;
  previewToken?: string;
}

export interface AdminChannelCreatePayload {
  platformId: number;
  channelKey: string;
  channelName: string;
  channelDescription: string;
  iconSourceUrl: string;
  iconStorageKey: string;
  sourceKind: string;
  hotlistEnabled: boolean;
  subscriptionEnabled: boolean;
  recommendedInspirationType: string;
  entryType: string;
  primaryHotlist: boolean;
  regionOverride: string;
  languageOverride: string;
  timezoneOverride: string;
  collectPolicy: string;
  collectMode: string;
  adapterCode: string;
  authMode: string;
  sourceUrl: string;
  homeUrl: string;
  templateSchemaJson: string;
  configSchemaVersion: string;
  configJson: string;
  credentialProfileKey: string;
  refreshIntervalSeconds: number;
  priority: number;
  heatWeight: number;
  sortWeight: number;
}

export interface AdminChannelUpdatePayload extends Omit<
  AdminChannelCreatePayload,
  | "channelKey"
  | "iconSourceUrl"
  | "iconStorageKey"
  | "sourceUrl"
  | "templateSchemaJson"
  | "configJson"
  | "credentialProfileKey"
> {
  channelId: number;
  version: number;
  iconSourceUrl?: string;
  iconStorageKey?: string;
  sourceUrl?: string;
  templateSchemaJson?: string;
  configJson?: string;
  configPatchJson?: string;
  credentialProfileKey?: string;
  hotlistCatalogVisible: boolean;
  subscriptionCatalogVisible: boolean;
  followable: boolean;
  lifecycleStatus: string;
  complianceStatus: string;
  manualRequired: boolean;
  manualRequiredReason: string;
  reason?: string;
  previewToken?: string;
}

export type PageQuery = {
  limit?: number;
  offset?: number;
};

type AdminOverviewPayload = Omit<Partial<AdminOverview>, "trend"> & {
  trend?: Array<Partial<AdminOverviewTrendPoint>>;
};

function overviewCount(value: number | null | undefined, fallback = 0) {
  const parsed = Number(value);
  return Number.isFinite(parsed) ? Math.max(0, parsed) : fallback;
}

function overviewRate(value: number | null | undefined, numerator: number, denominator: number) {
  if (value === null || value === undefined) {
    return denominator > 0 ? Math.min(100, Math.max(0, (numerator * 100) / denominator)) : null;
  }
  const parsed = Number(value);
  if (Number.isFinite(parsed)) return Math.min(100, Math.max(0, parsed));
  return denominator > 0 ? Math.min(100, Math.max(0, (numerator * 100) / denominator)) : null;
}

function normalizeOverviewTrendPoint(item: Partial<AdminOverviewTrendPoint>): AdminOverviewTrendPoint {
  const completedRunCount = overviewCount(item.completedRunCount);
  const runningRunCount = overviewCount(item.runningRunCount);
  const scheduledRunCount = overviewCount(item.scheduledRunCount, completedRunCount + runningRunCount);
  const successfulRunCount = overviewCount(item.successfulRunCount);
  const legacyScheduledTrend = item.runCount === null || item.runCount === undefined;
  const runCount = overviewCount(item.runCount, completedRunCount + runningRunCount || scheduledRunCount);

  return {
    bucketTime: item.bucketTime ?? null,
    runCount,
    scheduledRunCount,
    scheduledSuccessfulRunCount: overviewCount(
      item.scheduledSuccessfulRunCount,
      legacyScheduledTrend ? successfulRunCount : 0
    ),
    scheduledPartialRunCount: overviewCount(
      item.scheduledPartialRunCount,
      legacyScheduledTrend ? overviewCount(item.partialRunCount) : 0
    ),
    scheduledFailedRunCount: overviewCount(
      item.scheduledFailedRunCount,
      legacyScheduledTrend ? overviewCount(item.failedRunCount) : 0
    ),
    scheduledRunningRunCount: overviewCount(item.scheduledRunningRunCount, legacyScheduledTrend ? runningRunCount : 0),
    completedRunCount,
    successfulRunCount,
    partialRunCount: overviewCount(item.partialRunCount),
    failedRunCount: overviewCount(item.failedRunCount),
    runningRunCount,
    authoritativeSnapshotCount: overviewCount(item.authoritativeSnapshotCount),
    contentUpdatedCount: overviewCount(item.contentUpdatedCount),
    successRate: overviewRate(item.successRate, successfulRunCount, completedRunCount),
    completionRate: overviewRate(item.completionRate, successfulRunCount, scheduledRunCount),
    validItemCount: overviewCount(item.validItemCount),
    averageLatencyMillis: item.averageLatencyMillis ?? null,
  };
}

/**
 * 归一化运行总览响应，并兼容尚未重启的旧后端进程缺少调度字段的情况。
 */
export function normalizeAdminOverview(
  payload: AdminOverviewPayload,
  range: "24h" | "7d",
  scope: "all" | "hotlist" | "subscription"
): AdminOverview {
  const trend = (payload.trend || []).map(normalizeOverviewTrendPoint);
  const trendScheduled = trend.reduce((sum, item) => sum + item.scheduledRunCount, 0);
  const trendScheduledSuccessful = trend.reduce((sum, item) => sum + item.scheduledSuccessfulRunCount, 0);
  const trendScheduledPartial = trend.reduce((sum, item) => sum + item.scheduledPartialRunCount, 0);
  const trendScheduledFailed = trend.reduce((sum, item) => sum + item.scheduledFailedRunCount, 0);
  const trendScheduledRunning = trend.reduce((sum, item) => sum + item.scheduledRunningRunCount, 0);
  const scheduledRunCount = overviewCount(
    payload.scheduledRunCount,
    trendScheduled || overviewCount(payload.completedRunCount)
  );
  const scheduledSuccessCount = overviewCount(
    payload.scheduledSuccessCount,
    trendScheduledSuccessful || overviewCount(payload.successfulRunCount)
  );

  return {
    ...(payload as AdminOverview),
    availableChannelCount: overviewCount(
      payload.availableChannelCount,
      Math.max(0, overviewCount(payload.channelCount) - overviewCount(payload.abnormalChannelCount))
    ),
    range: payload.range === "24h" || payload.range === "7d" ? payload.range : range,
    collectionScope: payload.collectionScope || scope,
    scheduledRunCount,
    scheduledSuccessCount,
    scheduledPartialCount: overviewCount(payload.scheduledPartialCount, trendScheduledPartial),
    scheduledFailedCount: overviewCount(
      payload.scheduledFailedCount,
      trendScheduledFailed || overviewCount(payload.failedRunCount)
    ),
    scheduledRunningCount: overviewCount(payload.scheduledRunningCount, trendScheduledRunning),
    scheduleCompletionRate: overviewRate(payload.scheduleCompletionRate, scheduledSuccessCount, scheduledRunCount),
    currentBacklogCount: overviewCount(payload.currentBacklogCount),
    overdueBacklogCount: overviewCount(payload.overdueBacklogCount),
    trend,
    triggerBreakdown: payload.triggerBreakdown || [],
    channelBreakdown: payload.channelBreakdown || [],
  };
}

export async function getAdminOverview(range: "24h" | "7d" = "24h", scope: "all" | "hotlist" | "subscription" = "all") {
  const overview = await apiGet<AdminOverviewPayload>("/admin/inspiration/news/overview", { query: { range, scope } });
  return normalizeAdminOverview(overview, range, scope);
}

export async function listAdminIssues(query: PageQuery & { issueType?: string; keyword?: string } = {}) {
  return apiGet<AdminPage<AdminIssue>>("/admin/inspiration/news/issue/list", { query });
}

export async function listAdminPlatforms(
  query: PageQuery & {
    platformKey?: string;
    status?: string;
    region?: string;
    platformType?: string;
    collectMode?: string;
    capability?: string;
    sourceScope?: string;
    catalogVisibility?: string;
    issueStatus?: string;
    logoStatus?: string;
    collectionStatus?: string;
    keyword?: string;
  } = {}
) {
  return apiGet<AdminPage<AdminPlatform>>("/admin/inspiration/news/platform/list", { query });
}

export async function getAdminPlatform(platformKey: string) {
  return apiGet<AdminPlatform>("/admin/inspiration/news/platform/detail", { query: { platformKey } });
}

export async function getAdminPlatformRunSummary(platformKey: string) {
  return apiGet<Record<string, unknown>>("/admin/inspiration/news/platform/run/summary", { query: { platformKey } });
}

export async function getAdminPlatformUserSummary(platformKey: string) {
  return apiGet<Record<string, unknown>>("/admin/inspiration/news/platform/user/summary", { query: { platformKey } });
}

export async function listAdminChannels(
  query: PageQuery & {
    platformKey?: string;
    status?: string;
    region?: string;
    collectMode?: string;
    capability?: string;
    sourceScope?: string;
    entryType?: string;
    inspirationType?: string;
    catalogVisibility?: string;
    followable?: string;
    configStatus?: string;
    complianceStatus?: string;
    manualRequired?: string;
    issueStatus?: string;
    keyword?: string;
  } = {}
) {
  return apiGet<AdminPage<AdminChannel>>("/admin/inspiration/news/channel/list", { query });
}

export async function getAdminChannel(channelId: number | string) {
  return apiGet<AdminChannel>("/admin/inspiration/news/channel/detail", { query: { channelId } });
}

export async function getAdminChannelConfigSchema(query: {
  channelId?: number | string;
  sourceKind?: string;
  collectMode?: string;
  entryType?: string;
}) {
  return apiGet<AdminChannelConfigSchema>("/admin/inspiration/news/channel/config/schema", { query });
}

export async function getAdminChannelItem(channelId: number | string, itemId: number | string) {
  return apiGet<AdminChannelItem>("/admin/inspiration/news/channel/item/detail", {
    query: { channelId, itemId },
  });
}

export async function getAdminSubscriptionSummary(channelId: number | string) {
  return apiGet<AdminSubscriptionSummary>("/admin/inspiration/news/channel/subscription/summary", {
    query: { channelId },
  });
}

export async function listAdminChannelItems(
  channelId: number | string,
  query: PageQuery & { keyword?: string; presenceStatus?: string } = {}
) {
  return apiGet<AdminPage<AdminChannelItem>>("/admin/inspiration/news/channel/item/list", {
    query: { channelId, ...query },
  });
}

export async function listAdminRuns(
  query: PageQuery & {
    platformKey?: string;
    channelId?: number | string;
    status?: string;
    triggerType?: string;
    startedFrom?: string;
    startedTo?: string;
  } = {}
) {
  return apiGet<AdminPage<AdminRun>>("/admin/inspiration/news/run/list", { query });
}

export async function getAdminRun(recordId: number | string) {
  return apiGet<AdminRun>("/admin/inspiration/news/run/detail", { query: { recordId } });
}

export async function listAdminRunItems(
  recordId: number | string,
  query: PageQuery & { keyword?: string; hitInRecord?: boolean } = {}
) {
  return apiGet<AdminPage<AdminRunItem>>("/admin/inspiration/news/run/item/list", {
    query: { recordId, ...query },
  });
}

export async function getAdminRunEvidence(recordId: number | string) {
  return apiGet<AdminRunEvidence>("/admin/inspiration/news/run/evidence/detail", { query: { recordId } });
}

export async function getAdminHotspot(hotspotId: number | string) {
  return apiGet<AdminHotspot>("/admin/inspiration/news/hotspot/detail", { query: { hotspotId } });
}

export async function listAdminHotspotSources(hotspotId: number | string, query: PageQuery = {}) {
  return apiGet<AdminPage<AdminHotspotSource>>("/admin/inspiration/news/hotspot/source/list", {
    query: { hotspotId, ...query },
  });
}

export async function listAdminAudit(
  query: PageQuery & {
    resourceType?: string;
    resourceId?: number | string;
    action?: string;
    result?: string;
    createdFrom?: string;
    createdTo?: string;
  } = {}
) {
  return apiGet<AdminPage<AdminAudit>>("/admin/inspiration/news/audit/list", { query });
}

export async function listAdminDependencies() {
  return apiGet<AdminDependency[]>("/admin/inspiration/news/settings/dependency");
}

export async function getAdminRetention() {
  return apiGet<AdminRetention[]>("/admin/inspiration/news/settings/retention");
}

export async function getAdminBatchPolicy() {
  return apiGet<AdminBatchPolicy>("/admin/inspiration/news/settings/batch-policy");
}

export async function listAdminProfiles() {
  return apiGet<AdminProfile[]>("/admin/inspiration/news/settings/profile/list");
}

export async function getAdminCatalogStatus() {
  return apiGet<AdminCatalogStatus>("/admin/inspiration/news/catalog/status");
}

export async function createAdminPlatform(payload: AdminPlatformCreatePayload) {
  return apiPostJson<AdminPlatform>("/admin/inspiration/news/platform/create", payload);
}

export async function previewAdminPlatformChange(payload: AdminPlatformUpdatePayload) {
  return apiPostJson<AdminChangePreview>("/admin/inspiration/news/platform/change/preview", payload);
}

export async function updateAdminPlatform(payload: AdminPlatformUpdatePayload) {
  return apiPostJson<AdminPlatform>("/admin/inspiration/news/platform/update", payload);
}

export async function createAdminChannel(payload: AdminChannelCreatePayload) {
  return apiPostJson<AdminChannel>("/admin/inspiration/news/channel/create", payload);
}

export async function previewAdminChannelChange(payload: AdminChannelUpdatePayload) {
  return apiPostJson<AdminChangePreview>("/admin/inspiration/news/channel/change/preview", payload);
}

export async function updateAdminChannel(payload: AdminChannelUpdatePayload) {
  return apiPostJson<AdminChannel>("/admin/inspiration/news/channel/update", payload);
}

export async function submitAdminChannelTask(payload: {
  channelId: number | string;
  action: "collect" | "validate" | "recover";
  idempotencyKey: string;
  reason?: string;
}) {
  return apiPostJson<AdminChannelCollectJob>("/admin/inspiration/news/channel/collect/job", payload);
}

export type AdminBatchAction =
  | "set_catalog_visible"
  | "set_followable"
  | "pause_collect"
  | "resume_collect"
  | "change_platform"
  | "change_capability";

export interface AdminBatchPreviewPayload {
  action: AdminBatchAction;
  filter?: {
    platformKey?: string;
    status?: string;
    region?: string;
    collectMode?: string;
    capability?: string;
    sourceScope?: string;
    entryType?: string;
    inspirationType?: string;
    catalogVisibility?: string;
    followable?: string;
    configStatus?: string;
    complianceStatus?: string;
    manualRequired?: string;
    issueStatus?: string;
    keyword?: string;
  };
  catalog?: "hotlist" | "subscription" | "both";
  visible?: boolean;
  followable?: boolean;
  platformId?: number | null;
  hotlistEnabled?: boolean;
  subscriptionEnabled?: boolean;
  reason?: string;
}

export async function previewAdminBatch(payload: AdminBatchPreviewPayload) {
  return apiPostJson<AdminBatchPreview>("/admin/inspiration/news/batch/preview", payload);
}

export async function submitAdminBatch(payload: { previewToken: string; idempotencyKey: string; reason?: string }) {
  return apiPostJson<AdminBatchJob>("/admin/inspiration/news/batch/job", payload);
}

export async function listAdminBatchResults(
  jobId: number | string,
  query: PageQuery & {
    status?: string;
    reasonCode?: string;
    channelId?: number;
    channelKey?: string;
  } = {}
) {
  return apiGet<AdminBatchResultPage>("/admin/inspiration/news/batch/result/list", {
    query: { jobId, ...query },
  });
}

export async function getAdminExecutionTask(jobId: number | string) {
  return apiGet<AdminExecutionTaskDetail>("/execution/job/detail", { query: { jobId } });
}

export async function cancelAdminExecutionTask(jobId: number | string) {
  return apiPostJson<AdminExecutionTaskAction>("/execution/job/cancel", {}, { query: { jobId } });
}

export async function retryAdminExecutionTask(jobId: number | string) {
  return apiPostJson<AdminExecutionTaskAction>("/execution/job/retry", {}, { query: { jobId } });
}
