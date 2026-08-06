import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import { normalizeInspirationContentStatus } from "../../api/types";
import type {
  InspirationContentFetchResult,
  InspirationContentStatus,
  InspirationContentStatusResult,
  InspirationSubscriptionDetail,
} from "../../api/types";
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
  HotspotChannelStatusQuery,
  HotspotChannelRefreshQuery,
  HotspotDetailQuery,
  HotspotSourceQuery,
  HotspotTrendQuery,
  HotspotExpansionSessionQuery,
  HotspotExpansionGenerateRequest,
  HotspotExpansionSelectRequest,
  HotspotArticlePreviewRequest,
} from "./types";
import {
  normalizeHotspotPagination,
  normalizeHotspotItem,
  normalizeHotspotItems,
  normalizeHotspotDetailIndustry,
  normalizeHotspotDetailChannelOccurrence,
  normalizeHotspotTrendSnapshot,
  normalizeHotspotTrend,
  normalizeHotspotDetail,
  normalizeHotspotExpansionCreatePayload,
  normalizeHotspotExpansionItem,
  normalizeHotspotExpansion,
  normalizeHotspotArticlePreview,
  normalizeHotspotChannelStatus,
  normalizeHotspotChannelStatuses,
} from "./normalizers";

export {
  normalizeHotspotArticlePreview,
  normalizeHotspotChannelStatus,
  normalizeHotspotChannelStatuses,
  normalizeHotspotDetail,
  normalizeHotspotDetailChannelOccurrence,
  normalizeHotspotDetailIndustry,
  normalizeHotspotExpansion,
  normalizeHotspotExpansionCreatePayload,
  normalizeHotspotExpansionItem,
  normalizeHotspotItem,
  normalizeHotspotItems,
  normalizeHotspotPagination,
  normalizeHotspotTrend,
  normalizeHotspotTrendSnapshot,
} from "./normalizers";
export type {
  HotspotApiRecord,
  HotspotArticlePreview,
  HotspotArticlePreviewRequest,
  HotspotCacheStatus,
  HotspotChannel,
  HotspotChannelHealthSummary,
  HotspotChannelRefreshQuery,
  HotspotChannelStatus,
  HotspotChannelStatusQuery,
  HotspotCoverEvidence,
  HotspotDetail,
  HotspotDetailChannelOccurrence,
  HotspotDetailIndustry,
  HotspotDetailQuery,
  HotspotExpansion,
  HotspotExpansionCreatePayload,
  HotspotExpansionGenerateRequest,
  HotspotExpansionItem,
  HotspotExpansionSelectRequest,
  HotspotExpansionSessionQuery,
  HotspotFailedChannel,
  HotspotFieldCoverage,
  HotspotFilterPayload,
  HotspotHeatEvidence,
  HotspotId,
  HotspotIndustry,
  HotspotInventory,
  HotspotItem,
  HotspotListPayload,
  HotspotPagination,
  HotspotPlatformChannel,
  HotspotRefreshPayload,
  HotspotSourceQuery,
  HotspotTimeEvidence,
  HotspotTrendPayload,
  HotspotTrendQuery,
  HotspotTrendSnapshot,
} from "./types";
export type {
  InspirationContentFetchResult,
  InspirationContentStatus,
  InspirationContentStatusResult,
  InspirationSubscriptionDetail,
} from "../../api/types";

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
