import { apiGet, apiPostJson } from "@/shared/api/request";

export type TaskBucket = "active" | "attention" | "ended";
export type TaskCategory =
  | "article"
  | "image"
  | "publish"
  | "source"
  | "inspiration"
  | "account"
  | "assistant"
  | "operation";
export interface TaskLocator {
  commandId: string | null;
  itemId: string | null;
  candidateBodyId: string | null;
  planId: string | null;
  targetId: string | null;
  retryOfCommandId: string | null;
}

export interface TaskTarget {
  targetId: string;
  jobId: string;
  platformName: string;
  accountId: string;
  accountName: string | null;
  action: string;
  actionLabel: string;
  resultStatus: string;
  stageLabel: string;
  changedAt: string;
  canPrepareAgain: boolean;
}

export interface TaskChange {
  groupKey: string;
  version: string;
  bucket: TaskBucket;
  category: TaskCategory;
  jobId: string;
  jobIds?: string[];
  locator: TaskLocator;
}

export interface WorkspaceTask extends TaskChange {
  workspaceId: string;
  title: string;
  type: string;
  displayType: string;
  accountName: string | null;
  status: string;
  resultStatus: string;
  stageLabel: string;
  createdAt: string;
  changedAt: string;
  inFlight: boolean;
  progress: { done: number; total: number; positions: number[] } | null;
  targets: TaskTarget[];
  actions: ("cancel" | "creation" | "plan" | "dismiss" | "retry")[];
}

export interface TaskCounts {
  all: number;
  attention: number;
  active: number;
  ended: number;
  recent: number;
}

export interface TaskReference {
  itemId: string | null;
  commandId: string | null;
  jobId: string;
  bucket: TaskBucket;
  stageLabel: string;
}

export interface TaskOverview {
  workspaceId: string;
  revision: string;
  asOf: string;
  counts: TaskCounts;
  inFlight: boolean;
  attention: WorkspaceTask[];
  active: WorkspaceTask[];
  recent: WorkspaceTask[];
  changes: TaskChange[];
  related: TaskReference[];
}

export interface WorkspaceTaskPage {
  workspaceId: string;
  tasks: WorkspaceTask[];
  counts: TaskCounts;
  nextCursor: string | null;
}

export interface TaskFilters {
  bucket: TaskBucket | "";
  category: TaskCategory | "";
  keyword: string;
  cursor: string;
}

/** 读取个人速览。since 只传当前前台会话上次收到的服务端时间，首次和重连省略。 */
export function getTaskOverview(workspaceId: string, since: string | undefined, signal: AbortSignal) {
  return apiGet<TaskOverview>("/execution/job/overview", { query: { workspaceId, since }, signal });
}

/** 按空间、类型、状态、关键词和游标查阅历史组，保留无参旧列表的独立契约。 */
export function getTaskPage(workspaceId: string, filters: TaskFilters, signal: AbortSignal) {
  return apiGet<WorkspaceTaskPage>("/execution/job/list", { query: { workspaceId, ...filters }, signal });
}

/** 按任一 Job 读取本组所有目标与最新业务回执，无对外调用。 */
export function getTaskGroup(workspaceId: string, jobId: string, signal: AbortSignal) {
  return apiGet<WorkspaceTask>("/execution/job/group", { query: { workspaceId, jobId }, signal });
}

/** 仅修改当前成员对本次失败的提醒偏好，版本变化时服务端拒绝操作。 */
export function dismissTaskFailure({ workspaceId, jobId, version }: WorkspaceTask) {
  return apiPostJson<boolean>("/execution/job/dismiss", {}, { query: { workspaceId, jobId, version } });
}
