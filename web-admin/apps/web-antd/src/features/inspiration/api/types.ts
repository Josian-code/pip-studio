export interface AdminPage<T> {
  records: T[];
  totalCount: number;
}

export interface AdminIndustry {
  industryId: number | string;
  version: number;
  name: string;
  description: string;
  enabled: boolean;
  visible: boolean;
  fallback: boolean;
  sortOrder: number;
  matchPriority: number;
  keywords: string[];
  excludedKeywords: string[];
  ambiguousKeywords: string[];
}

export type AdminIndustrySavePayload = Omit<AdminIndustry, 'industryId' | 'version' | 'fallback'> & {
  industryId?: number | string;
  expectedVersion?: number;
};

export interface AdminIndustryPreview {
  automaticEnabled: boolean;
  minimumScore: number;
  selectedIndustry: string;
  message: string;
  matches: { name: string; score: number; keywords: string[] }[];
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
  expectedSupplyChannelCount: number;
  currentSupplyChannelCount: number;
  staleSupplyChannelCount: number;
  supplyAvailabilityRate?: number | null;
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
  longestOverdueSeconds: number;
  affectedSubscriptionCount: number;
  affectedWorkspaceCount: number;
  activeChannelItemCount: number;
  activeHotspotCount: number;
  multiChannelHotspotCount: number;
  crossPlatformHotspotCount: number;
  range: '24h' | '7d';
  collectionScope: 'all' | 'hotlist' | 'subscription';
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
  accessRegion?: string | null;
  nsfw?: boolean | null;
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
  abnormalHotlistChannelCount?: number | null;
  abnormalSubscriptionChannelCount?: number | null;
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
  favoriteUserIncrement?: number | null;
  favoriteWorkspaceCount?: number | null;
  subscriptionCount?: number | null;
  subscriptionUserCount?: number | null;
  subscriptionUserIncrement?: number | null;
  subscriptionWorkspaceCount?: number | null;
}

export interface AdminChannel {
  channelId: number;
  channelKey: string;
  channelName: string;
  channelDescription?: string | null;
  sourceScope?: string | null;
  workspaceId?: number | null;
  templateChannelId?: number | null;
  templateVersion?: string | null;
  platformId?: number | null;
  platformKey?: string | null;
  platformName?: string | null;
  platformLogoUrl?: string | null;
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
  recoveryStatus?: string | null;
  recoveryIncidentId?: string | null;
  recoveryStartedTime?: string | null;
  recoveryFailureCount?: number | null;
  recoveryRepairJobId?: number | null;
  recoveryRepairJobStatus?: string | null;
  heatWeight?: number | null;
  sortWeight?: number | null;
  version?: number | null;
  updateTime?: string | null;
  lastAttemptTime?: string | null;
  lastSnapshotTime?: string | null;
  lastSuccessTime?: string | null;
  lastFailureTime?: string | null;
  lastRunStatus?: string | null;
  lastErrorCode?: string | null;
  lastErrorMessage?: string | null;
  nextCollectTime?: string | null;
  lastCollectRecordId?: number | null;
  lastSnapshotCollectRecordId?: number | null;
  subscriptionCount?: number | null;
  subscriptionWorkspaceCount?: number | null;
  asOfTime?: string | null;
}

export interface AdminChannelConfigField {
  fieldKey: string;
  label: string;
  inputType: 'text' | 'number' | 'boolean' | 'select' | 'json';
  description?: string | null;
  placeholder?: string | null;
  required?: boolean;
  value?:
    | string
    | number
    | boolean
    | Record<string, unknown>
    | unknown[]
    | null;
  configured?: boolean;
  writeOnly?: boolean;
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
  sourceUrlSummary?: string;
  credentialStatus?: string | null;
  templateChannelId?: number | null;
  templateVersion?: string | null;
  creatorUserId?: number | null;
  htmlToRss?: boolean;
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
  contentText?: string | null;
  contentPreviewStatus?: string;
  media?: {
    mediaKey: string;
    type: string;
    sourceUrl?: string;
    posterUrl?: string;
    pageUrl?: string;
    title?: string;
    playbackMode?: string;
    playbackUrl?: string;
    playbackAvailable?: boolean;
    playbackReason?: string;
  }[];
  publishedTime?: string | null;
  feedTime?: string | null;
  currentRankNo?: number | null;
  heatAvailable?: boolean;
  currentRawHeatText?: string | null;
  currentRawHeatValue?: number | null;
  heatScore?: number | null;
  hotspotId?: number | null;
  globalHeatScore?: number | null;
  heatChange?: number | null;
  trendStatus?: string | null;
  channelCoverageCount?: number | null;
  platformCoverageCount?: number | null;
  metricJson?: string | null;
  mediaJson?: string | null;
  complianceStatus?: string | null;
  rightsStatus?: string | null;
  firstSeenTime?: string | null;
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
  profileId: number | string;
  configType: string;
  title?: string | null;
  summary?: string | null;
  updateTime?: string | null;
  fields: AdminConfigField[];
  values: Record<string, unknown>;
  operatorUserId?: number | string | null;
}

export interface AdminConfigField {
  path: string;
  group: string;
  label: string;
  description?: string;
  type: 'boolean' | 'integer' | 'integerList';
  defaultValue: boolean | number | number[];
  min: number;
  max: number;
}

export interface AdminConfigSavePayload {
  configType: string;
  expectedProfileId: number | string;
  values: Record<string, unknown>;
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
  channelCoverageCount?: number | null;
  platformCoverageCount?: number | null;
  observationId: number;
  collectRecordId: number;
  channelItemId?: number | null;
  heatConfidence?: number | null;
  heatReason?: string | null;
  metricJson?: string | null;
  trendStatus?: string | null;
  missCount?: number | null;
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
  objectType: 'platform' | 'channel' | string;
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
  serviceChanges?: AdminFieldChange[];
  cursorReset?: boolean;
  reschedule?: boolean;
  historyPreserved?: boolean;
  affectedInstanceCount?: number;
  asOfTime?: string | null;
  expiresTime?: string | null;
}

export interface AdminChannelRepair {
  repairId: number;
  channelId: number;
  jobId: number | null;
  action: string;
  status: string;
  message?: string | null;
  errorCode?: string | null;
  statusCode?: number | null;
  reason?: string | null;
  operatorUserId?: number | null;
  submittedTime?: string | null;
  startedTime?: string | null;
  finishedTime?: string | null;
  cancelRequested?: boolean;
  reused?: boolean;
  enabled?: boolean | null;
  validationItemCount?: number | null;
}

export interface AdminChannelCollectJob {
  channelId: number;
  channelKey: string;
  action: 'collect' | 'validate' | 'recover' | string;
  accepted?: boolean | null;
  alreadyActive?: boolean | null;
  commandId?: number | null;
  commandStatus?: string | null;
  jobId?: number | null;
  jobStatus?: string | null;
  traceId?: string | null;
  message?: string | null;
}

export interface AdminRecoveryProgress {
  jobId: string;
  active: boolean;
  total: number;
  queued: number;
  running: number;
  recovered: number;
  failed: number;
  skipped: number;
}

export interface AdminBatchPreview {
  pendingItCount?: number | null;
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
  recoveryStatus?: string | null;
  channelId?: number | null;
  channelKey?: string | null;
  status?: string | null;
  reasonCode?: string | null;
  message?: string | null;
}

export interface AdminBatchResultPage {
  recoveryProgress?: AdminRecoveryProgress | null;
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
  accessRegion: string;
  nsfw: boolean;
  homeUrl: string;
  logoSourceUrl: string;
  aliases: string[];
  catalogVisible: boolean;
  heatWeight: number;
  sortWeight: number;
}

export interface AdminMaterialAsset {
  publicUrl?: string | null;
  fileName?: string | null;
}

export interface AdminPlatformUpdatePayload extends Omit<
  AdminPlatformCreatePayload,
  'logoSourceUrl'
> {
  catalogVisible: boolean;
  version: number;
  logoSourceUrl?: string;
  logoStorageKey?: string;
}

export interface AdminChannelCreatePayload {
  platformId: number | null;
  sourceMode?: 'rss' | 'html';
  subscriptionCatalogVisible?: boolean;
  followable?: boolean;
  lifecycleStatus?: string;
  complianceStatus?: string;
  channelKey: string;
  channelName: string;
  channelDescription: string;
  sourceKind: string;
  hotlistEnabled: boolean;
  subscriptionEnabled: boolean;
  recommendedInspirationType: string;
  entryType: string;
  primaryHotlist: boolean;
  collectPolicy: string;
  collectMode: string;
  adapterCode: string;
  sourceUrl: string;
  homeUrl: string;
  templateSchemaJson: string;
  configJson: string;
  refreshIntervalSeconds: number;
  priority: number;
  heatWeight: number;
  sortWeight: number;
}

export interface AdminSourcePreview {
  status: string;
  normalizedUrl: string;
  suggestedName: string;
  configJson: string;
  samples: {
    title: string;
    url: string;
    publishedAt?: string;
    summary?: string;
    imageUrl?: string;
    author?: string;
    media?: { type: string; sourceUrl: string }[];
  }[];
}

export interface AdminOpmlPreview {
  previewToken: string;
  totalCount: number;
  importableCount: number;
  duplicateCount: number;
  existingCount: number;
  invalidCount?: number;
  items: {
    itemKey: string;
    title: string;
    folderPath: string;
    feedUrl: string;
    homeUrl: string;
    status: string;
    reason?: string;
    existingChannelId?: number | null;
  }[];
}

export interface AdminHotspotTrend {
  empty: boolean;
  timeRange: string;
  rankScope: string;
  points: {
    capturedAt: string;
    heatScore?: number | null;
    heatDelta?: number | null;
    heatRankNo?: number | null;
    rawHeatValue?: number | null;
    rawHeatText?: string | null;
    observationStatus?: string;
  }[];
}

export interface AdminChannelUpdatePayload extends Omit<
  AdminChannelCreatePayload,
  'channelKey' | 'sourceUrl' | 'templateSchemaJson' | 'configJson'
> {
  channelId: number;
  version: number;
  sourceUrl?: string;
  templateSchemaJson?: string;
  configJson?: string;
  configPatchJson?: string;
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

export type AdminOverviewPayload = Omit<Partial<AdminOverview>, 'trend'> & {
  trend?: Array<Partial<AdminOverviewTrendPoint>>;
};

export type AdminBatchAction =
  | 'set_catalog_visible'
  | 'set_followable'
  | 'pause_collect'
  | 'resume_collect'
  | 'recover_channels'
  | 'change_platform'
  | 'change_capability';

export interface AdminBatchPreviewPayload {
  verifyIt?: boolean;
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
  catalog?: 'hotlist' | 'subscription' | 'both';
  visible?: boolean;
  followable?: boolean;
  platformId?: number | null;
  hotlistEnabled?: boolean;
  subscriptionEnabled?: boolean;
  reason?: string;
}
