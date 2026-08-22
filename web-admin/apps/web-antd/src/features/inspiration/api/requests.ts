import { requestClient } from '#/api/request';

import { normalizeAdminOverview } from './overview-normalizer';
import type {
  AdminAudit,
  AdminBatchJob,
  AdminBatchPolicy,
  AdminBatchPreview,
  AdminBatchPreviewPayload,
  AdminBatchResultPage,
  AdminCatalogStatus,
  AdminChangePreview,
  AdminChannel,
  AdminChannelCollectJob,
  AdminChannelConfigSchema,
  AdminChannelCreatePayload,
  AdminChannelItem,
  AdminChannelUpdatePayload,
  AdminDependency,
  AdminExecutionTaskAction,
  AdminExecutionTaskDetail,
  AdminHotspot,
  AdminHotspotSource,
  AdminIssue,
  AdminOverviewPayload,
  AdminPage,
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
  AdminProfile,
  AdminRetention,
  AdminRun,
  AdminRunEvidence,
  AdminRunItem,
  AdminSubscriptionSummary,
  PageQuery,
} from './types';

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
    lifecycleStatus?: string;
    defaultRegion?: string;
    platformType?: string;
    collectMode?: string;
    capability?: string;
    sourceScope?: string;
    catalogVisibility?: string;
    issueStatus?: string;
    logoStatus?: string;
    collectionStatus?: string;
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

export async function listAdminProfiles() {
  return requestClient.get<AdminProfile[]>(
    '/admin/inspiration/news/settings/profile/list',
  );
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

export async function previewAdminPlatformChange(
  payload: AdminPlatformUpdatePayload,
) {
  return requestClient.post<AdminChangePreview>(
    '/admin/inspiration/news/platform/change/preview',
    payload,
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
  );
}

export async function submitAdminChannelTask(payload: {
  channelId: number | string;
  action: 'collect' | 'validate' | 'recover';
  idempotencyKey: string;
  reason?: string;
}) {
  return requestClient.post<AdminChannelCollectJob>(
    '/admin/inspiration/news/channel/collect/job',
    payload,
  );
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
  return requestClient.get<AdminExecutionTaskDetail>('/execution/job/detail', {
    params: { jobId },
  });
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
