import { apiGet, apiPostJson } from "@/shared/api/request";

interface AdminApiRecord {
  [key: string]: unknown;
}
type AdminId = string | number;

export interface AdminMetrics extends AdminApiRecord {
  accounts?: number | undefined;
  tasks?: number | undefined;
  users?: number | undefined;
}

export interface AdminQueueStats extends AdminApiRecord {
  canceled?: number | undefined;
  completed?: number | undefined;
  failed?: number | undefined;
  queued?: number | undefined;
  running?: number | undefined;
}

export interface AdminQueueSettings extends AdminApiRecord {
  defaultTimeoutSeconds?: number | undefined;
  dispatchEnabled?: boolean | undefined;
  graceTimeoutSeconds?: number | undefined;
  generalReservedPercent?: number | undefined;
  hotspotReservedPercent?: number | undefined;
  maxConcurrency?: number | undefined;
  pollIntervalSeconds?: number | undefined;
}

export interface AdminHotspotSettings extends AdminApiRecord {
  batchSize?: number | undefined;
  domesticLimit?: number | undefined;
  internationalLimit?: number | undefined;
}

export interface AdminChannel extends AdminApiRecord {
  id: AdminId;
  description?: string | undefined;
  enabled?: boolean | undefined;
  name?: string | undefined;
  sourceKey?: string | undefined;
  weight?: number | undefined;
}

export interface AdminUser extends AdminApiRecord {
  id: AdminId;
  createdAt?: string | undefined;
  name?: string | undefined;
  role?: string | undefined;
}

export interface AdminTask extends AdminApiRecord {
  id: AdminId;
  displayType?: string | undefined;
  message?: string | undefined;
  status: string;
  statusLabel?: string | undefined;
  type?: string | undefined;
  updatedAt?: string | undefined;
}

export interface AdminPayload extends AdminApiRecord {
  ok?: boolean | undefined;
  channels?: AdminChannel[] | undefined;
  hotspotSettings?: AdminHotspotSettings | undefined;
  message?: string | undefined;
  metrics?: AdminMetrics | undefined;
  queueSettings?: AdminQueueSettings | undefined;
  queueStats?: AdminQueueStats | undefined;
  session?: AdminApiRecord | undefined;
  tasks?: AdminTask[] | undefined;
  users?: AdminUser[] | undefined;
}

export interface AdminEventPayload extends AdminApiRecord {
  queueSettings?: AdminQueueSettings | undefined;
  queueStats?: AdminQueueStats | undefined;
  tasks?: AdminTask[] | undefined;
}

export interface AdminChannelSavePayload extends AdminApiRecord {
  description?: unknown | undefined;
  enabled?: unknown | undefined;
  weight?: unknown | undefined;
}

export interface AdminQueueSettingsPayload extends AdminApiRecord {
  defaultTimeoutSeconds?: number | undefined;
  dispatchEnabled?: boolean | undefined;
  graceTimeoutSeconds?: number | undefined;
  generalReservedPercent?: number | undefined;
  hotspotReservedPercent?: number | undefined;
  maxConcurrency?: number | undefined;
  pollIntervalSeconds?: number | undefined;
}

export interface AdminRequeuePayload extends AdminApiRecord {
  mode: string;
}

export interface AdminHotspotChannelQuery extends AdminApiRecord {
  collectMode?: string | undefined;
  keyword?: string | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  platformKey?: string | undefined;
  region?: string | undefined;
  status?: string | undefined;
}

export interface AdminInspirationNewsPlatformQuery extends AdminApiRecord {
  collectMode?: string | undefined;
  collectionStatus?: string | undefined;
  contentType?: string | undefined;
  keyword?: string | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  platformKey?: string | undefined;
  region?: string | undefined;
  status?: string | undefined;
}

export interface AdminInspirationNewsPlatform extends AdminApiRecord {
  activeHotspotCount?: number | undefined;
  activeChannelCount?: number | undefined;
  authRequiredChannelCount?: number | undefined;
  channelCount?: number | undefined;
  channelKeys?: string[] | undefined;
  channelTypes?: string[] | undefined;
  collectableChannelCount?: number | undefined;
  collectModes?: string[] | undefined;
  collectionStatus?: string | undefined;
  contentType?: string | undefined;
  coverCoverageRate?: number | undefined;
  defaultIndustries?: string[] | undefined;
  defaultIndustry?: string | undefined;
  disabledChannelCount?: number | undefined;
  failedCount24h?: number | undefined;
  fetchedCount24h?: number | undefined;
  hasMetricEvidence?: boolean | undefined;
  hasRankEvidence?: boolean | undefined;
  heatEvidenceCoverageRate?: number | undefined;
  heatVersion?: string | undefined;
  healthStatus?: string | undefined;
  highestRiskLevel?: string | undefined;
  insertedCount24h?: number | undefined;
  language?: string | undefined;
  lastRunFinishedTime?: string | undefined;
  lastRunStartedTime?: string | undefined;
  lastRunStatus?: string | undefined;
  lastRunTriggerType?: string | undefined;
  latestErrorCode?: string | undefined;
  latestErrorMessage?: string | undefined;
  nextCollectTime?: string | undefined;
  openRiskCount?: number | undefined;
  platformKey?: string | undefined;
  platformName?: string | undefined;
  publishedAtCoverageRate?: number | undefined;
  qualityLevel?: string | undefined;
  qualityReason?: string | undefined;
  qualityScore?: number | undefined;
  region?: string | undefined;
  pausedChannelCount?: number | undefined;
  restrictedChannelCount?: number | undefined;
  updatedCount24h?: number | undefined;
}

export interface AdminInspirationNewsPlatformListPayload extends AdminApiRecord {
  items?: AdminInspirationNewsPlatform[] | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  total?: number | undefined;
}

export interface AdminInspirationNewsPlatformItem extends AdminApiRecord {
  author?: string | undefined;
  channelItemId?: AdminId | undefined;
  channelKey?: string | undefined;
  coverUrl?: string | undefined;
  firstSeenTime?: string | undefined;
  heatReason?: string | undefined;
  heatVersion?: string | undefined;
  itemId?: AdminId | undefined;
  heatScore?: number | string | undefined;
  latestRank?: number | undefined;
  latestRawHotText?: string | undefined;
  latestRawHotValue?: number | string | undefined;
  lastSeenTime?: string | undefined;
  metricType?: string | undefined;
  metricUnit?: string | undefined;
  platformKey?: string | undefined;
  publishedAt?: string | undefined;
  publishedTime?: string | undefined;
  sourceUrl?: string | undefined;
  title?: string | undefined;
}

export interface AdminInspirationNewsPlatformItemListPayload extends AdminApiRecord {
  items?: AdminInspirationNewsPlatformItem[] | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  total?: number | undefined;
}

export interface AdminInspirationNewsPlatformRun extends AdminApiRecord {
  batchId?: string | undefined;
  channelId?: AdminId | undefined;
  channelKey?: string | undefined;
  errorCode?: string | undefined;
  errorMessage?: string | undefined;
  failedCount?: number | undefined;
  fetchedCount?: number | undefined;
  finishedTime?: string | undefined;
  insertedCount?: number | undefined;
  latencyMillis?: number | undefined;
  operatorUserId?: AdminId | undefined;
  runId?: AdminId | undefined;
  startedTime?: string | undefined;
  status?: string | undefined;
  triggerType?: string | undefined;
  updatedCount?: number | undefined;
}

export interface AdminInspirationNewsPlatformRunListPayload extends AdminApiRecord {
  items?: AdminInspirationNewsPlatformRun[] | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  total?: number | undefined;
}

export interface AdminInspirationNewsSettingsEntry extends AdminApiRecord {
  description?: string | undefined;
  key?: string | undefined;
  label?: string | undefined;
  value?: string | undefined;
}

export interface AdminInspirationNewsSettingsLifecycleAction extends AdminApiRecord {
  description?: string | undefined;
  enabled?: boolean | undefined;
  key?: string | undefined;
  label?: string | undefined;
}

export interface AdminInspirationNewsSettingsSection extends AdminApiRecord {
  entries?: AdminInspirationNewsSettingsEntry[] | undefined;
  key?: string | undefined;
  principles?: string[] | undefined;
  status?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
  version?: string | undefined;
}

export interface AdminInspirationNewsSettings extends AdminApiRecord {
  activeVersion?: string | undefined;
  heatVersion?: string | undefined;
  lifecycleActions?: AdminInspirationNewsSettingsLifecycleAction[] | undefined;
  publicHotspotRetentionDays?: number | undefined;
  sections?: AdminInspirationNewsSettingsSection[] | undefined;
  sourceTopNDefault?: number | undefined;
  status?: string | undefined;
}

export interface AdminInspirationNewsConfigProfile extends AdminApiRecord {
  archivedTime?: string | undefined;
  changeReason?: string | undefined;
  configJson?: string | undefined;
  configType?: string | undefined;
  configVersion?: string | undefined;
  createTime?: string | undefined;
  impactPreviewJson?: string | undefined;
  operatorUserId?: AdminId | undefined;
  profileId?: AdminId | undefined;
  publishedTime?: string | undefined;
  status?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
  updateTime?: string | undefined;
}

export interface AdminInspirationNewsConfigProfileListPayload extends AdminApiRecord {
  archivedCount?: number | undefined;
  draftCount?: number | undefined;
  items?: AdminInspirationNewsConfigProfile[] | undefined;
  publishedCount?: number | undefined;
  total?: number | undefined;
}

export interface AdminInspirationNewsConfigProfilePayload extends AdminApiRecord {
  changeReason?: string | undefined;
  configJson?: string | undefined;
  configType?: string | undefined;
  configVersion?: string | undefined;
  profileId?: AdminId | undefined;
  summary?: string | undefined;
  title?: string | undefined;
}

export interface AdminInspirationNewsConfigRollbackPayload extends AdminApiRecord {
  reason?: string | undefined;
  targetProfileId?: AdminId | undefined;
}

export interface AdminInspirationNewsConfigActionPayload extends AdminApiRecord {
  commandId?: AdminId | undefined;
  commandStatus?: string | undefined;
  message?: string | undefined;
  profile?: AdminInspirationNewsConfigProfile | undefined;
  traceId?: string | undefined;
}

export interface AdminInspirationNewsConfigImpactPreviewPayload extends AdminApiRecord {
  commandId?: AdminId | undefined;
  commandStatus?: string | undefined;
  configType?: string | undefined;
  impactPreviewJson?: string | undefined;
  riskLevel?: string | undefined;
  traceId?: string | undefined;
}

export interface AdminHotspotChannel extends AdminApiRecord {
  activationStatus?: string | undefined;
  adaptiveRefreshAlgorithmVersion?: string | undefined;
  channelId?: AdminId | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  sourceKind?: string | undefined;
  channelProjectRefs?: string[] | undefined;
  channelProjectRefsJson?: string | undefined;
  changeIntervalEwmaSeconds?: number | undefined;
  collectMode?: string | undefined;
  hotlistEnabled?: boolean | undefined;
  subscriptionEnabled?: boolean | undefined;
  authMode?: string | undefined;
  priority?: number | undefined;
  antiBotLevel?: string | undefined;
  authRequired?: boolean | undefined;
  collectBlockReason?: string | undefined;
  collectable?: boolean | undefined;
  consecutiveFailureCount?: number | undefined;
  consecutiveSuccessCount?: number | undefined;
  contentType?: string | undefined;
  dataFreshnessTime?: string | undefined;
  dataStalenessSeconds?: number | undefined;
  dataStalenessStatus?: string | undefined;
  defaultIndustry?: string | undefined;
  effectiveRefreshIntervalSeconds?: number | undefined;
  failureEvidenceAvailable?: boolean | undefined;
  failureEvidenceContentType?: string | undefined;
  failureEvidenceExpiresTime?: string | undefined;
  failureEvidenceSizeBytes?: number | undefined;
  avgLatencyMillis?: number | undefined;
  healthStatus?: string | undefined;
  homeUrl?: string | undefined;
  language?: string | undefined;
  lastErrorCode?: string | undefined;
  lastErrorMessage?: string | undefined;
  lastFailureTime?: string | undefined;
  lastCollectRecordId?: AdminId | undefined;
  lastFetchedCount?: number | undefined;
  lastFailedCount?: number | undefined;
  lastInsertedCount?: number | undefined;
  lastRunErrorCode?: string | undefined;
  lastRunErrorMessage?: string | undefined;
  lastRunFinishedTime?: string | undefined;
  lastRunLatencyMillis?: number | undefined;
  lastRunStartedTime?: string | undefined;
  lastRunStatus?: string | undefined;
  lastRunTriggerType?: string | undefined;
  lastSuccessTime?: string | undefined;
  lastUpdatedCount?: number | undefined;
  licenseRisk?: string | undefined;
  manualWeight?: number | undefined;
  manualRequired?: boolean | undefined;
  manualRequiredReason?: string | undefined;
  manualRequiredTime?: string | undefined;
  maxStalenessSeconds?: number | undefined;
  nextCollectTime?: string | undefined;
  platformKey?: string | undefined;
  platformName?: string | undefined;
  allowedCollectionModesJson?: string | undefined;
  boardKey?: string | undefined;
  catalogStatus?: string | undefined;
  collectionAllowed?: boolean | undefined;
  collectionMode?: string | undefined;
  commercialUseAllowed?: boolean | undefined;
  legalBlocked?: boolean | undefined;
  mediaType?: string | undefined;
  profileJson?: string | undefined;
  profileVersion?: string | undefined;
  parserCandidateReady?: boolean | undefined;
  parserDiagnosticJson?: string | undefined;
  parserFallbackAttempted?: boolean | undefined;
  parserFallbackEngine?: string | undefined;
  parserFallbackSucceeded?: boolean | undefined;
  parserPrimaryEngine?: string | undefined;
  parserRollbackRecommended?: boolean | undefined;
  parserSelectedEngine?: string | undefined;
  parserSelectedEngineVersion?: string | undefined;
  parserShadowAttempted?: boolean | undefined;
  parserShadowDifferenceCount?: number | undefined;
  parserShadowEngine?: string | undefined;
  parserShadowSevereDifferenceCount?: number | undefined;
  parserShadowSucceeded?: boolean | undefined;
  qualityLevel?: string | undefined;
  qualityReason?: string | undefined;
  qualityScore?: number | undefined;
  rawConfigJson?: string | undefined;
  recoveryAvailable?: boolean | undefined;
  refreshIntervalSeconds?: number | undefined;
  refreshDecisionTime?: string | undefined;
  refreshReasonCode?: string | undefined;
  region?: string | undefined;
  robotsPolicy?: string | undefined;
  runtimeBudgetJson?: string | undefined;
  runtimeStatus?: string | undefined;
  sourceTimezone?: string | undefined;
  sourceHintSeconds?: number | undefined;
  sourceTopN?: number | undefined;
  status?: string | undefined;
  timeWindow?: string | undefined;
  termsRisk?: string | undefined;
  unchangedStreak?: number | undefined;
  previousRefreshIntervalSeconds?: number | undefined;
}

export interface AdminHotspotChannelListPayload extends AdminApiRecord {
  items?: AdminHotspotChannel[] | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  total?: number | undefined;
}

export interface AdminHotspotChannelRecoveryPayload extends AdminApiRecord {
  channelKey: string;
}

export interface AdminHotspotChannelRecoveryResult extends AdminApiRecord {
  channelKey?: string | undefined;
  commandId?: AdminId | undefined;
  commandStatus?: string | undefined;
  jobId?: AdminId | undefined;
  jobStatus?: string | undefined;
  message?: string | undefined;
  traceId?: string | undefined;
}

export interface AdminHotspotFailureReplayPayload extends AdminApiRecord {
  collectRecordId: AdminId;
  parserVersion?: string | undefined;
}

export interface AdminHotspotFailureReplayResult extends AdminApiRecord {
  channelKey?: string | undefined;
  collectMode?: string | undefined;
  collectRecordId?: AdminId | undefined;
  diagnosticJson?: string | undefined;
  errorCode?: number | undefined;
  errorMessage?: string | undefined;
  itemCount?: number | undefined;
  networkAccessed?: boolean | undefined;
  parserVersion?: string | undefined;
  sampleTitles?: string[] | undefined;
  success?: boolean | undefined;
}

export interface AdminHotspotParserPolicyPayload extends AdminApiRecord {
  channelId: AdminId;
  fallbackEngine: string;
  primaryEngine: string;
  shadowEngine: string;
}

export interface AdminHotspotParserRollbackPayload extends AdminApiRecord {
  channelId: AdminId;
}

export interface AdminHotspotParserPolicyResult extends AdminApiRecord {
  channelId?: AdminId | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  collectMode?: string | undefined;
  commandId?: AdminId | undefined;
  commandStatus?: string | undefined;
  configJson?: string | undefined;
  fallbackEngine?: string | undefined;
  message?: string | undefined;
  operatorUserId?: AdminId | undefined;
  primaryEngine?: string | undefined;
  shadowEngine?: string | undefined;
  traceId?: string | undefined;
  updateTime?: string | undefined;
}

export interface AdminHotspotParserRuntime extends AdminApiRecord {
  acquireTimeoutMillis?: number | undefined;
  available?: boolean | undefined;
  baseUrlConfigured?: boolean | undefined;
  configurationStatus?: string | undefined;
  dailyRequestBudget?: number | undefined;
  enabled?: boolean | undefined;
  legacyEmergencyFallbackEnabled?: boolean | undefined;
  maxConcurrentRequests?: number | undefined;
  responseTimeoutMillis?: number | undefined;
}

export interface AdminHotspotAuditQuery extends AdminApiRecord {
  commandType?: string | undefined;
  keyword?: string | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  status?: string | undefined;
}

export interface AdminHotspotAudit extends AdminApiRecord {
  actionLabel?: string | undefined;
  activePlatformAccountId?: AdminId | undefined;
  commandEntry?: string | undefined;
  commandId?: AdminId | undefined;
  commandSource?: string | undefined;
  commandType?: string | undefined;
  confirmedTime?: string | undefined;
  createTime?: string | undefined;
  errorCode?: string | undefined;
  errorMessage?: string | undefined;
  idempotencyKey?: string | undefined;
  metaJson?: string | undefined;
  operatorUserId?: AdminId | undefined;
  operatingBriefSnapshotId?: AdminId | undefined;
  policySnapshotJson?: string | undefined;
  quotaReservationId?: AdminId | undefined;
  requestJson?: string | undefined;
  requestSummary?: string | undefined;
  requiresConfirmation?: boolean | undefined;
  resultJson?: string | undefined;
  riskLevel?: string | undefined;
  status?: string | undefined;
  target?: string | undefined;
  targetValue?: string | undefined;
  traceId?: string | undefined;
  updateTime?: string | undefined;
  workspaceId?: AdminId | undefined;
}

export interface AdminHotspotAuditListPayload extends AdminApiRecord {
  items?: AdminHotspotAudit[] | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  total?: number | undefined;
}

export interface AdminHotspotIndustryCorrectionPayload extends AdminApiRecord {
  industryKeys: string[];
}

export interface AdminHotspotIndustryCorrectionItem extends AdminApiRecord {
  classifiedBy?: string | undefined;
  classifierVersion?: string | undefined;
  confidence?: number | undefined;
  evidence?: string | undefined;
  key?: string | undefined;
  label?: string | undefined;
  manualCorrected?: boolean | undefined;
}

export interface AdminHotspotIndustryCorrectionResult extends AdminApiRecord {
  commandId?: AdminId | undefined;
  commandStatus?: string | undefined;
  industries?: AdminHotspotIndustryCorrectionItem[] | undefined;
  itemId?: AdminId | undefined;
  message?: string | undefined;
  traceId?: string | undefined;
}

/**
 * 查询后台管理首页所需的用户、任务、队列和渠道快照。
 * @returns 后台聚合数据，不改变后端业务状态。
 */
export function getAdminPayload() {
  return apiGet<AdminPayload>("/admin/dashboard");
}

/**
 * 保存后台热点渠道配置。
 * @param channelId 被修改的渠道标识。
 * @param payload 渠道启用状态、权重和说明。
 * @returns 最新后台聚合数据，会更新后端渠道配置。
 */
export function saveAdminChannel(channelId: string | number, payload: AdminChannelSavePayload) {
  return apiPostJson<AdminPayload>("/admin/channels/save", payload, { query: { channelId } });
}

/**
 * 保存任务队列运行参数。
 * @param payload 队列并发、轮询和超时配置。
 * @returns 最新后台聚合数据，会更新后端队列配置。
 */
export function saveQueueSettings(payload: AdminQueueSettingsPayload) {
  return apiPostJson<AdminPayload>("/admin/queue-settings", payload);
}

/**
 * 重新入队后台筛选出的任务。
 * @param payload 重入队模式。
 * @returns 最新后台聚合数据，会改变任务排队状态。
 */
export function requeueAdminTasks(payload: AdminRequeuePayload) {
  return apiPostJson<AdminPayload>("/admin/tasks/requeue", payload);
}

/**
 * 查询后台热点渠道管理列表。
 * @param query 平台、渠道状态、区域、采集模式和关键词筛选。
 * @returns 热点渠道管理分页数据。
 */
export function listAdminHotspotChannels(query: AdminHotspotChannelQuery = {}) {
  return apiGet<AdminHotspotChannelListPayload>("/admin/inspiration/news/platform-channels", { query });
}

/**
 * 恢复需要人工介入的热点渠道，并通过标准 retry Job 重新采集。
 * @param payload 渠道 key。
 * @returns Command、Job 和追踪信息。
 */
export function recoverAdminHotspotChannel(payload: AdminHotspotChannelRecoveryPayload) {
  return apiPostJson<AdminHotspotChannelRecoveryResult>("/admin/inspiration/news/channel/recover", payload);
}

/**
 * 使用短期失败证据执行完全离线回放。
 * @param payload 采集记录 ID 和解析器版本。
 * @returns 离线解析结果和结构化诊断。
 */
export function replayAdminHotspotFailure(payload: AdminHotspotFailureReplayPayload) {
  return apiPostJson<AdminHotspotFailureReplayResult>(
    "/admin/inspiration/news/channel/failure-replay",
    payload,
  );
}

/**
 * 更新一个 RSS 渠道的 Feed 解析策略。
 * @param payload 渠道 ID、主解析器、失败回退和影子解析器。
 * @returns 更新后的策略和 Command 审计信息。
 */
export function updateAdminHotspotParserPolicy(payload: AdminHotspotParserPolicyPayload) {
  return apiPostJson<AdminHotspotParserPolicyResult>(
    "/admin/inspiration/news/channel/parser-policy",
    payload,
  );
}

/**
 * 把一个 RSS 渠道回退到 ROME 单引擎解析策略。
 * @param payload 渠道 ID。
 * @returns 回退后的策略和 Command 审计信息。
 */
export function rollbackAdminHotspotParserPolicy(payload: AdminHotspotParserRollbackPayload) {
  return apiPostJson<AdminHotspotParserPolicyResult>(
    "/admin/inspiration/news/channel/parser-rollback",
    payload,
  );
}

/**
 * 查询当前应用实例的 Feedparser Worker 脱敏运行配置。
 * @returns Worker 启用、配置可用性、并发和超时预算。
 */
export function getAdminHotspotParserRuntime() {
  return apiGet<AdminHotspotParserRuntime>("/admin/inspiration/news/parser-runtime");
}

/**
 * 查询灵感管理资讯选题平台聚合列表。
 * @param query 渠道状态、区域、资讯来源类型、采集模式和关键词筛选。
 * @returns 按平台聚合后的渠道、采集、数据质量和风险摘要。
 */
export function listAdminInspirationNewsPlatforms(query: AdminInspirationNewsPlatformQuery = {}) {
  return apiGet<AdminInspirationNewsPlatformListPayload>("/admin/inspiration/news/platforms", { query });
}

/**
 * 查询灵感管理资讯选题平台热点数据。
 * @param query 平台 key、分页参数。
 * @returns 平台下当前入库的热点渠道命中数据。
 */
export function listAdminInspirationNewsPlatformItems(query: { limit?: number; offset?: number; platformKey: string }) {
  return apiGet<AdminInspirationNewsPlatformItemListPayload>("/admin/inspiration/news/platform-items", { query });
}

/**
 * 查询灵感管理资讯选题平台采集记录。
 * @param query 平台 key、分页参数。
 * @returns 平台下各渠道的采集运行记录。
 */
export function listAdminInspirationNewsPlatformRuns(query: { limit?: number; offset?: number; platformKey: string }) {
  return apiGet<AdminInspirationNewsPlatformRunListPayload>("/admin/inspiration/news/platform-runs", { query });
}

/**
 * 查询灵感管理资讯选题基础配置快照。
 * @returns 当前生效的热度算法、聚合去重、行业分类、采集保留和引用拓展策略。
 */
export function getAdminInspirationNewsSettings() {
  return apiGet<AdminInspirationNewsSettings>("/admin/inspiration/news/settings");
}

/**
 * 查询灵感管理资讯选题基础配置版本列表。
 * @returns 草稿、已发布和已归档配置版本。
 */
export function listAdminInspirationNewsConfigProfiles() {
  return apiGet<AdminInspirationNewsConfigProfileListPayload>("/admin/inspiration/news/config-profiles");
}

/**
 * 保存灵感管理资讯选题基础配置草稿。
 * @param payload 草稿配置 JSON 和摘要。
 * @returns 保存后的配置版本和 Command 元数据。
 */
export function saveAdminInspirationNewsConfigDraft(payload: AdminInspirationNewsConfigProfilePayload) {
  return apiPostJson<AdminInspirationNewsConfigActionPayload>("/admin/inspiration/news/config/draft", payload);
}

/**
 * 预览灵感管理资讯选题基础配置影响。
 * @param payload 待预览的配置 JSON。
 * @returns 配置影响范围、风险等级和 Command 元数据。
 */
export function previewAdminInspirationNewsConfigImpact(payload: AdminInspirationNewsConfigProfilePayload) {
  return apiPostJson<AdminInspirationNewsConfigImpactPreviewPayload>("/admin/inspiration/news/config/impact-preview", payload);
}

/**
 * 发布灵感管理资讯选题基础配置草稿。
 * @param profileId 草稿配置版本 ID。
 * @returns 发布后的配置版本和 Command 元数据。
 */
export function publishAdminInspirationNewsConfigProfile(profileId: AdminId) {
  return apiPostJson<AdminInspirationNewsConfigActionPayload>(
    "/admin/inspiration/news/config/publish",
    {},
    { query: { profileId } },
  );
}

/**
 * 回滚灵感管理资讯选题基础配置。
 * @param payload 回滚目标配置版本和原因。
 * @returns 新发布的回滚配置版本和 Command 元数据。
 */
export function rollbackAdminInspirationNewsConfigProfile(payload: AdminInspirationNewsConfigRollbackPayload) {
  return apiPostJson<AdminInspirationNewsConfigActionPayload>("/admin/inspiration/news/config/rollback", payload);
}

/**
 * 查询后台热点审计明细。
 * @param query Command 类型、状态、关键词和分页筛选。
 * @returns 热点管理相关 Command 审计明细分页数据。
 */
export function listAdminHotspotAudits(query: AdminHotspotAuditQuery = {}) {
  return apiGet<AdminHotspotAuditListPayload>("/admin/inspiration/news/audits", { query });
}

/**
 * 查询后台热点审计详情。
 * @param commandId 被钻取的 Command ID。
 * @returns 热点管理相关 Command 完整请求、结果、策略和元数据快照。
 */
export function getAdminHotspotAuditDetail(commandId: AdminId) {
  return apiGet<AdminHotspotAudit>("/admin/inspiration/news/audit/detail", { query: { commandId } });
}

/**
 * 保存热点行业人工修正。
 * @param itemId 热点条目 ID。
 * @param payload 修正后的行业 key 列表。
 * @returns 修正后的行业分类结果。
 */
export function correctAdminHotspotItemIndustries(itemId: AdminId, payload: AdminHotspotIndustryCorrectionPayload) {
  return apiPostJson<AdminHotspotIndustryCorrectionResult>(
    "/admin/inspiration/news/items/industry-correction",
    payload,
    {
      query: { itemId },
    },
  );
}
