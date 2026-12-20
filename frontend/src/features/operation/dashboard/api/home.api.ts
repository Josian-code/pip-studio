import { apiGet, apiPostJson } from "@/shared/api/request";
import type { DraftWorkItem, HomeChannel, HomeIdea, HomePagination } from "../model/state";

interface HomeApiRecord {
  [key: string]: unknown;
}

type PageQuery = {
  limit: string | number;
  offset: string | number;
};

type IdeasQuery = PageQuery & {
  source?: string | undefined;
};

export interface DashboardPayload extends HomeApiRecord {
  ok?: boolean | undefined;
  account?: HomeApiRecord | null | undefined;
  accounts?: HomeApiRecord[] | undefined;
  alerts?: HomeApiRecord[] | undefined;
  draftQuota?: HomeApiRecord | undefined;
  drafts?: DraftWorkItem[] | undefined;
  hotspotInventory?: HomeApiRecord | undefined;
  hotspotSettings?: HomeApiRecord | undefined;
  hotspotStatus?: HomeApiRecord | undefined;
  hotspots?: HomeIdea[] | undefined;
  ideas?: HomeIdea[] | undefined;
  pagination?: {
    ideas?: HomePagination | undefined;
    works?: HomePagination | undefined;
  } & HomeApiRecord;
  personas?: HomeApiRecord[] | undefined;
  readiness?: HomeApiRecord | undefined;
  recentTasks?: HomeApiRecord[] | undefined;
  session?: HomeApiRecord | undefined;
  styles?: HomeApiRecord[] | undefined;
  themes?: HomeApiRecord[] | undefined;
  works?: DraftWorkItem[] | undefined;
  recentWorks?: DraftWorkItem[] | undefined;
}

export interface DashboardAlertsPayload extends HomeApiRecord {
  ok?: boolean | undefined;
  account?: HomeApiRecord | null | undefined;
  count?: number | undefined;
  items?: HomeApiRecord[] | undefined;
  user?: HomeApiRecord | undefined;
}

export interface DashboardContentPayload extends HomeApiRecord {
  ok?: boolean | undefined;
  items?: DraftWorkItem[] | undefined;
  pagination?: HomePagination | undefined;
}

export interface DashboardIdeasPayload extends HomeApiRecord {
  channels?: HomeChannel[] | undefined;
  hotspotInventory?: HomeApiRecord | undefined;
  hotspots?: HomeIdea[] | undefined;
  ideas?: HomeIdea[] | undefined;
  items?: HomeIdea[] | undefined;
  ok?: boolean | undefined;
  pagination?: HomePagination | undefined;
}

/**
 * 查询工作台总览数据。
 * @returns 当前 Workspace 的账号、内容、任务和运营概览，不改变后端业务状态。
 */
export function getDashboard() {
  return apiGet<DashboardPayload>("/operation/dashboard");
}

/**
 * 查询工作台提醒列表。
 * @returns 工作台提醒数据，不改变后端业务状态。
 */
export function getDashboardAlerts() {
  return apiGet<DashboardAlertsPayload>("/operation/dashboard/alerts");
}

/**
 * 忽略指定工作台提醒。
 * @param alertId 提醒标识。
 * @returns 最新提醒列表，会更新后端提醒状态。
 */
export function dismissDashboardAlert(alertId: string | number) {
  return apiPostJson<DashboardAlertsPayload>("/operation/dashboard/alerts/dismiss", {}, { query: { alertId } });
}

/**
 * 查询工作台灵感和热点摘要。
 * @param query 分页和来源筛选条件。
 * @returns 灵感热点列表和分页信息，不改变后端业务状态。
 */
export function getDashboardIdeas({ limit, offset, source = "" }: IdeasQuery) {
  return apiGet<DashboardIdeasPayload>("/operation/dashboard/ideas", {
    query: { limit, offset, source: source && source !== "all" ? source : undefined },
  });
}

/**
 * 查询工作台最近作品列表。
 * @param query 分页条件。
 * @returns 最近内容作品列表，不改变后端业务状态。
 */
export function getDashboardWorks({ limit, offset }: PageQuery) {
  return apiGet<DashboardContentPayload>("/operation/dashboard/works", { query: { limit, offset } });
}
