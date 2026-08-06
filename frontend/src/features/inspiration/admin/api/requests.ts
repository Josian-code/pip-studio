import { apiGet, apiPostJson } from "@/shared/api/request";

import { normalizeAdminOverview } from "./overview-normalizer";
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
} from "./types";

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
