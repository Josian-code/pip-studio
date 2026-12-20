import { apiGet, apiPostJson } from "@/shared/api/request";
import type { JobArtifactResponse, JobEventResponse } from "@/features/execution/types";

interface TaskApiRecord {
  [key: string]: unknown;
}

export type TaskId = string | number;

export type TaskJobEvent = JobEventResponse;

export type TaskJobArtifact = JobArtifactResponse;

export interface TaskJobFacts extends TaskApiRecord {
  artifactCount?: number | string | undefined;
  artifacts?: TaskJobArtifact[] | undefined;
  eventCount?: number | string | undefined;
  events?: TaskJobEvent[] | undefined;
  jobId?: TaskId | undefined;
  lastEventSeq?: number | string | null | undefined;
  latestEvent?: TaskJobEvent | null | undefined;
  workspaceId?: TaskId | undefined;
}

export interface TaskSummary extends TaskApiRecord {
  id: TaskId;
  accountName?: string | undefined;
  articleId?: TaskId | undefined;
  articleTitle?: string | undefined;
  compositeScore?: number | string | null | undefined;
  displayType?: string | undefined;
  job?: TaskJobFacts | null | undefined;
  jobId?: TaskId | undefined;
  message?: string | undefined;
  qualityHumanizerLabels?: string[] | undefined;
  qualityHumanizerSummary?: string | undefined;
  qualityLabel?: string | undefined;
  status: string;
  statusLabel?: string | undefined;
  type?: string | undefined;
  updatedAt?: string | undefined;
  workspaceId?: TaskId | undefined;
}

export interface TaskAgentTraceEvent extends TaskApiRecord {
  at?: string | undefined;
  detail?: string | undefined;
  nextAction?: string | undefined;
  outputKeys?: string[] | undefined;
  planner?: string | undefined;
  status?: string | undefined;
  tool?: string | undefined;
}

export interface TaskAgentRuntime extends TaskApiRecord {
  nextAction?: string | undefined;
  planner?: string | undefined;
}

export interface TaskQualityLoop extends TaskApiRecord {
  attempts?: number | string | undefined;
  exhausted?: boolean | undefined;
  enabled?: boolean | undefined;
  maxAttempts?: number | string | undefined;
  retryReason?: string | undefined;
}

export interface TaskDraftReview extends TaskApiRecord {
  summary?: string | undefined;
}

export interface TaskOutput extends TaskApiRecord {
  agentRuntime?: TaskAgentRuntime | null | undefined;
  agentTrace?: TaskAgentTraceEvent[] | undefined;
  draftReview?: TaskDraftReview | null | undefined;
  partialContent?: string | undefined;
  qualityLoop?: TaskQualityLoop | null | undefined;
  stage?: string | undefined;
}

export interface TaskDetail extends TaskApiRecord {
  id: TaskId;
  accountId?: TaskId | undefined;
  accountName?: string | undefined;
  articleId?: TaskId | undefined;
  attempts?: number | string | undefined;
  cancelRequested?: boolean | undefined;
  cancelRequestedAt?: string | undefined;
  commandId?: TaskId | undefined;
  createdAt?: string | undefined;
  displayType?: string | undefined;
  finishedAt?: string | undefined;
  inputJson?: string | undefined;
  jobId?: TaskId | undefined;
  maxAttempts?: number | string | undefined;
  message?: string | undefined;
  outputJson?: string | undefined;
  startedAt?: string | undefined;
  status: string;
  statusLabel?: string | undefined;
  timeoutSeconds?: number | string | undefined;
  type?: string | undefined;
  updatedAt?: string | undefined;
  userId?: TaskId | undefined;
  workerId?: string | undefined;
  workspaceId?: TaskId | undefined;
}

export interface TaskHumanizer extends TaskApiRecord {
  labels?: string[] | undefined;
  summary?: string | undefined;
}

export interface TaskArticleQuality extends TaskApiRecord {
  humanizer?: TaskHumanizer | null | undefined;
}

export interface TaskArticle extends TaskApiRecord {
  id: TaskId;
  compositeScore?: number | string | null | undefined;
  qualityHumanizerLabels?: string[] | undefined;
  qualityHumanizerSummary?: string | undefined;
  qualityLabel?: string | undefined;
  status?: string | undefined;
  statusLabel?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
}

export interface TaskAccount extends TaskApiRecord {
  id?: TaskId | undefined;
  name?: string | undefined;
}

export interface TaskData extends TaskApiRecord {
  inputJson?: string | undefined;
  outputJson?: string | undefined;
}

export interface TaskListPayload extends TaskApiRecord {
  tasks?: TaskSummary[] | undefined;
}

export interface TaskDetailPayload extends TaskApiRecord {
  article?: TaskArticle | null | undefined;
  canViewTaskData?: boolean | undefined;
  job?: TaskJobFacts | null | undefined;
  task?: TaskDetail | null | undefined;
  taskAccount?: TaskAccount | null | undefined;
  taskData?: TaskData | null | undefined;
}

export interface TaskActionResult extends TaskApiRecord {
  ok?: boolean | undefined;
  message?: string | undefined;
  task?: TaskDetail | null | undefined;
}

/**
 * 查询当前 Workspace 的任务列表。
 * @returns 任务摘要列表，不改变后端业务状态。
 */
export function getTasks() {
  return apiGet<TaskListPayload>("/execution/job/list");
}

/**
 * 查询单个任务详情。
 * @param taskId 任务 Job 标识。
 * @returns 任务、业务事实、事件和执行数据，不改变后端业务状态。
 */
export function getTask(taskId: TaskId, workspaceId?: string, signal?: AbortSignal) {
  return apiGet<TaskDetailPayload>("/execution/job/detail", { query: { jobId: taskId, workspaceId }, signal });
}

/**
 * 取消正在等待或执行中的任务。
 * @param taskId 任务 Job 标识。
 * @returns 取消结果，会改变后端 Job 状态。
 */
export function cancelTask(taskId: TaskId, workspaceId?: string) {
  return apiPostJson<TaskActionResult>("/execution/job/cancel", {}, { query: { jobId: taskId, workspaceId } });
}

/**
 * 重试失败或可重试的任务。
 * @param taskId 任务 Job 标识。
 * @returns 重试结果，会重新推进后端 Job 执行状态。
 */
export function retryTask(taskId: TaskId, workspaceId?: string) {
  return apiPostJson<TaskActionResult>("/execution/job/retry", {}, { query: { jobId: taskId, workspaceId } });
}
