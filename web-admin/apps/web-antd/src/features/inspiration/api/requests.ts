import { requestClient } from '#/api/request';

import { normalizeAdminOverview } from './overview-normalizer';
import type {
  AdminIndustry,
  AdminIndustrySavePayload,
  AdminIndustryPreview,
  AdminAudit,
  AdminBatchJob,
  AdminBatchPolicy,
  AdminBatchPreview,
  AdminBatchPreviewPayload,
  AdminBatchResultPage,
  AdminRecoveryProgress,
  AdminCatalogStatus,
  AdminChangePreview,
  AdminChannel,
  AdminChannelCollectJob,
  AdminChannelConfigSchema,
  AdminChannelCreatePayload,
  AdminChannelItem,
  AdminChannelRepair,
  AdminChannelUpdatePayload,
  AdminDependency,
  AdminExecutionTaskAction,
  AdminExecutionTaskDetail,
  AdminHotspot,
  AdminHotspotSource,
  AdminIssue,
  AdminMaterialAsset,
  AdminOverviewPayload,
  AdminPage,
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
  AdminProfile,
  AdminConfigSavePayload,
  AdminRetention,
  AdminRun,
  AdminRunEvidence,
  AdminRunItem,
  AdminSubscriptionSummary,
  AdminSourcePreview,
  AdminOpmlPreview,
  AdminHotspotTrend,
  PageQuery,
} from './types';

/** 按名称和启用状态物理分页查询内容行业目录。 */
export function listAdminIndustries(query: { keyword?: string; enabled?: boolean; page: number; pageSize: number }) {
  return requestClient.get<AdminPage<AdminIndustry>>('/admin/inspiration/news/settings/industry/list', { params: query });
}

/** 保存行业及词库，携带原并发标识，不填写修改原因。 */
export async function saveAdminIndustry(payload: AdminIndustrySavePayload) {
  try {
    return await requestClient.post<AdminIndustry>('/admin/inspiration/news/settings/industry/save', payload);
  } catch (error) {
    throw adminRequestError(error, '行业保存失败');
  }
}

/** 试分类标题与摘要；可使用未保存草稿，不会创建行业或改写内容。 */
export async function previewAdminIndustry(payload: { title: string; summary: string; draft?: AdminIndustrySavePayload }) {
  try {
    return await requestClient.post<AdminIndustryPreview>('/admin/inspiration/news/settings/industry/preview', payload);
  } catch (error) {
    throw adminRequestError(error, '试分类失败');
  }
}

export function previewAdminSource(payload: AdminChannelCreatePayload) {
  return requestClient.post<AdminSourcePreview>(
    '/admin/inspiration/news/channel/source/preview',
    payload,
    { timeout: 120_000 },
  );
}

export function previewAdminChannelDraft(payload: AdminChannelUpdatePayload) {
  return requestClient.post<AdminSourcePreview>(
    '/admin/inspiration/news/channel/draft/preview',
    payload,
    { timeout: 120_000 },
  );
}

export function previewAdminOpml(file: File) {
  const data = new FormData();
  data.append('file', file);
  return requestClient.post<AdminOpmlPreview>(
    '/admin/inspiration/news/channel/opml/preview',
    data,
  );
}

export function importAdminOpml(payload: {
  previewToken: string;
  selectedKeys: string[];
  defaults: AdminChannelCreatePayload;
  platformOverrides?: Record<string, number>;
}) {
  return requestClient.post<AdminBatchJob>(
    '/admin/inspiration/news/channel/opml/import',
    payload,
  );
}

export function getAdminHotspotTrend(
  itemId: number | string,
  timeRange = '24h',
  channelKey = '',
) {
  return requestClient.get<AdminHotspotTrend>(
    '/admin/inspiration/news/hotspot/trend',
    {
      params: {
        itemId,
        timeRange,
        channelKey,
        rankScope: channelKey ? 'channel' : 'global',
      },
    },
  );
}

export async function getAdminOverview(
  range: '24h' | '7d' = '24h',
  scope: 'all' | 'hotlist' | 'subscription' = 'all',
) {
  const overview = await requestClient.get<AdminOverviewPayload>(
    '/admin/inspiration/news/overview',
    { params: { range, scope } },
  );
  return normalizeAdminOverview(overview, range, scope);
}

export async function listAdminIssues(
  query: PageQuery & { issueType?: string; keyword?: string } = {},
) {
  return requestClient.get<AdminPage<AdminIssue>>(
    '/admin/inspiration/news/issue/list',
    { params: query },
  );
}

export async function listAdminPlatforms(
  query: PageQuery & {
    platformKey?: string;
    accessRegion?: string;
    platformType?: string;
    catalogVisibility?: string;
    healthStatus?: string;
    nsfw?: string;
    keyword?: string;
  } = {},
) {
  return requestClient.get<AdminPage<AdminPlatform>>(
    '/admin/inspiration/news/platform/list',
    { params: query },
  );
}

export async function getAdminPlatform(platformKey: string) {
  return requestClient.get<AdminPlatform>(
    '/admin/inspiration/news/platform/detail',
    { params: { platformKey } },
  );
}

export async function getAdminPlatformRunSummary(platformKey: string) {
  return requestClient.get<Record<string, unknown>>(
    '/admin/inspiration/news/platform/run/summary',
    { params: { platformKey } },
  );
}

export async function getAdminPlatformUserSummary(platformKey: string) {
  return requestClient.get<Record<string, unknown>>(
    '/admin/inspiration/news/platform/user/summary',
    { params: { platformKey } },
  );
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
  } = {},
) {
  return requestClient.get<AdminPage<AdminChannel>>(
    '/admin/inspiration/news/channel/list',
    { params: query },
  );
}

export async function getAdminChannel(channelId: number | string) {
  return requestClient.get<AdminChannel>(
    '/admin/inspiration/news/channel/detail',
    { params: { channelId } },
  );
}

export function listAdminChannelRepairs(
  channelId: number | string,
  query: PageQuery & { jobId?: number | null } = {},
) {
  return requestClient.get<AdminPage<AdminChannelRepair>>(
    '/admin/inspiration/news/channel/repair/list',
    { params: { ...query, channelId } },
  );
}

export function getAdminChannelRepair(channelId: number | string, repairId: number) {
  return requestClient.get<AdminChannelRepair>(
    '/admin/inspiration/news/channel/repair/detail',
    { params: { channelId, repairId } },
  );
}

export function listAdminChannelInstances(
  channelId: number | string,
  query: PageQuery = {},
) {
  return requestClient.get<AdminPage<AdminChannel>>(
    '/admin/inspiration/news/channel/instance/list',
    {
      params: { channelId, ...query },
    },
  );
}

export async function getAdminChannelConfigSchema(query: {
  channelId?: number | string;
  sourceKind?: string;
  collectMode?: string;
  entryType?: string;
}) {
  return requestClient.get<AdminChannelConfigSchema>(
    '/admin/inspiration/news/channel/config/schema',
    { params: query },
  );
}

export async function getAdminChannelItem(
  channelId: number | string,
  itemId: number | string,
) {
  return requestClient.get<AdminChannelItem>(
    '/admin/inspiration/news/channel/item/detail',
    {
      params: { channelId, itemId },
    },
  );
}

export async function getAdminSubscriptionSummary(channelId: number | string) {
  return requestClient.get<AdminSubscriptionSummary>(
    '/admin/inspiration/news/channel/subscription/summary',
    {
      params: { channelId },
    },
  );
}

export async function listAdminChannelItems(
  channelId: number | string,
  query: PageQuery & { keyword?: string; presenceStatus?: string } = {},
) {
  return requestClient.get<AdminPage<AdminChannelItem>>(
    '/admin/inspiration/news/channel/item/list',
    {
      params: { channelId, ...query },
    },
  );
}

export async function listAdminRuns(
  query: PageQuery & {
    platformKey?: string;
    channelId?: number | string;
    jobId?: number | string;
    status?: string;
    triggerType?: string;
    startedFrom?: string;
    startedTo?: string;
  } = {},
) {
  return requestClient.get<AdminPage<AdminRun>>(
    '/admin/inspiration/news/run/list',
    { params: query },
  );
}

export async function getAdminRun(recordId: number | string) {
  return requestClient.get<AdminRun>('/admin/inspiration/news/run/detail', {
    params: { recordId },
  });
}

export async function listAdminRunItems(
  recordId: number | string,
  query: PageQuery & { keyword?: string; hitInRecord?: boolean } = {},
) {
  return requestClient.get<AdminPage<AdminRunItem>>(
    '/admin/inspiration/news/run/item/list',
    {
      params: { recordId, ...query },
    },
  );
}

export async function getAdminRunEvidence(recordId: number | string) {
  return requestClient.get<AdminRunEvidence>(
    '/admin/inspiration/news/run/evidence/detail',
    { params: { recordId } },
  );
}

export async function getAdminHotspot(hotspotId: number | string) {
  return requestClient.get<AdminHotspot>(
    '/admin/inspiration/news/hotspot/detail',
    { params: { hotspotId } },
  );
}

export async function listAdminHotspotSources(
  hotspotId: number | string,
  query: PageQuery = {},
) {
  return requestClient.get<AdminPage<AdminHotspotSource>>(
    '/admin/inspiration/news/hotspot/source/list',
    {
      params: { hotspotId, ...query },
    },
  );
}

export async function listAdminAudit(
  query: PageQuery & {
    resourceType?: string;
    resourceId?: number | string;
    action?: string;
    result?: string;
    createdFrom?: string;
    createdTo?: string;
  } = {},
) {
  return requestClient.get<AdminPage<AdminAudit>>(
    '/admin/inspiration/news/audit/list',
    { params: query },
  );
}

export async function listAdminDependencies() {
  return requestClient.get<AdminDependency[]>(
    '/admin/inspiration/news/settings/dependency',
  );
}

export async function getAdminRetention() {
  return requestClient.get<AdminRetention[]>(
    '/admin/inspiration/news/settings/retention',
  );
}

export async function getAdminBatchPolicy() {
  return requestClient.get<AdminBatchPolicy>(
    '/admin/inspiration/news/settings/batch-policy',
  );
}

export function queueHeatBackfill() {
  return requestClient.post<number>('/admin/inspiration/news/settings/heat/backfill');
}

export async function listAdminProfiles() {
  return requestClient.get<AdminProfile[]>(
    '/admin/inspiration/news/settings/profile/list',
  );
}

/** 保存当前全局灵感策略，携带读取时的档案标识防止覆盖他人的修改。 */
export async function saveAdminConfig(payload: AdminConfigSavePayload) {
  try {
    return await requestClient.post<AdminProfile>(
      '/admin/inspiration/news/settings/profile/save',
      payload,
    );
  } catch (error) {
    throw adminRequestError(error, '配置保存失败');
  }
}

export async function getAdminCatalogStatus() {
  return requestClient.get<AdminCatalogStatus>(
    '/admin/inspiration/news/catalog/status',
  );
}

export async function createAdminPlatform(payload: AdminPlatformCreatePayload) {
  return requestClient.post<AdminPlatform>(
    '/admin/inspiration/news/platform/create',
    payload,
  );
}

export async function uploadAdminPlatformLogo(file: File) {
  const formData = new FormData();
  formData.append('file', file);
  return requestClient.post<AdminMaterialAsset>(
    '/material/asset/upload',
    formData,
  );
}

export async function updateAdminPlatform(payload: AdminPlatformUpdatePayload) {
  return requestClient.post<AdminPlatform>(
    '/admin/inspiration/news/platform/update',
    payload,
  );
}

export async function createAdminChannel(payload: AdminChannelCreatePayload) {
  return requestClient.post<AdminChannel>(
    '/admin/inspiration/news/channel/create',
    payload,
    { timeout: 120_000 },
  );
}

export async function previewAdminChannelChange(
  payload: AdminChannelUpdatePayload,
) {
  return requestClient.post<AdminChangePreview>(
    '/admin/inspiration/news/channel/change/preview',
    payload,
  );
}

export async function updateAdminChannel(payload: AdminChannelUpdatePayload) {
  return requestClient.post<AdminChannel>(
    '/admin/inspiration/news/channel/update',
    payload,
    { timeout: 120_000 },
  );
}

/** 提交渠道采集、检测或修复任务，并保留服务端拒绝原因供页面展示。 */
export async function submitAdminChannelTask(payload: {
  channelId: number | string;
  action: 'collect' | 'check' | 'validate' | 'validate_enable' | 'recover' | 'verify_recovery';
  idempotencyKey: string;
  reason?: string;
}) {
  try {
    return await requestClient.post<AdminChannelCollectJob>(
      '/admin/inspiration/news/channel/collect/job',
      payload,
    );
  } catch (error) {
    throw adminRequestError(error, '渠道操作未能开始');
  }
}

/** Vben 的业务拒绝是响应对象，转换后供表单保留服务端原因。 */
function adminRequestError(error: unknown, fallback: string) {
  const failure = error as { message?: unknown; response?: { data?: { message?: unknown } } } | null;
  const message = failure?.response?.data?.message ?? failure?.message;
  return new Error(
    typeof message === 'string' && message.trim()
      ? message : error instanceof Error ? error.message : fallback,
    { cause: error },
  );
}

export function getLatestAdminRecovery() {
  return requestClient.get<AdminRecoveryProgress>('/admin/inspiration/news/batch/recovery/latest');
}

export async function previewAdminBatch(payload: AdminBatchPreviewPayload) {
  return requestClient.post<AdminBatchPreview>(
    '/admin/inspiration/news/batch/preview',
    payload,
  );
}

export async function submitAdminBatch(payload: {
  previewToken: string;
  idempotencyKey: string;
  reason?: string;
}) {
  return requestClient.post<AdminBatchJob>(
    '/admin/inspiration/news/batch/job',
    payload,
  );
}

export async function listAdminBatchResults(
  jobId: number | string,
  query: PageQuery & {
    status?: string;
    reasonCode?: string;
    channelId?: number;
    channelKey?: string;
  } = {},
) {
  return requestClient.get<AdminBatchResultPage>(
    '/admin/inspiration/news/batch/result/list',
    {
      params: { jobId, ...query },
    },
  );
}

export async function getAdminExecutionTask(jobId: number | string) {
  try {
    return await requestClient.get<AdminExecutionTaskDetail>('/execution/job/detail', {
      params: { jobId },
    });
  } catch (error) {
    throw adminRequestError(error, '操作结果加载失败');
  }
}

export async function cancelAdminExecutionTask(jobId: number | string) {
  return requestClient.post<AdminExecutionTaskAction>(
    '/execution/job/cancel',
    {},
    { params: { jobId } },
  );
}

export async function retryAdminExecutionTask(jobId: number | string) {
  return requestClient.post<AdminExecutionTaskAction>(
    '/execution/job/retry',
    {},
    { params: { jobId } },
  );
}
