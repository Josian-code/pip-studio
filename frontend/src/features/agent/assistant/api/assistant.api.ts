import { apiGet, apiPostJson, apiStreamJson } from "@/shared/api/request";
import type { StreamRequestOptions } from "@/shared/api/request";

interface AssistantApiRecord {
  [key: string]: unknown;
}
type AssistantId = string | number;

export interface AssistantCard extends AssistantApiRecord {
  actions?: unknown[] | undefined;
  columns?: unknown[] | undefined;
  desc?: string | undefined;
  items?: AssistantApiRecord[] | undefined;
  kind?: string | undefined;
  rows?: Array<AssistantApiRecord & { actions?: unknown[] }> | undefined;
  title?: string | undefined;
  tone?: string | undefined;
}

export interface AssistantHistoryItem extends AssistantApiRecord {
  id: AssistantId;
  userId?: AssistantId | undefined;
  userMessage?: string | undefined;
  assistantText?: string | undefined;
  status?: string | undefined;
  createdAt?: string | undefined;
  updatedAt?: string | undefined;
  cards?: AssistantCard[] | undefined;
}

export interface AssistantHistoryPayload extends AssistantApiRecord {
  ok?: boolean | undefined;
  items?: AssistantHistoryItem[] | undefined;
}

export interface AssistantClearResult extends AssistantApiRecord {
  ok?: boolean | undefined;
  deleted?: number | undefined;
  commandId?: AssistantId | null | undefined;
  commandStatus?: string | undefined;
  traceId?: string | undefined;
}

export interface AssistantHistoryEntry {
  role: "user" | "assistant";
  content: string;
}

export interface AssistantStreamPayload {
  message: string;
  history?: AssistantHistoryEntry[] | undefined;
}

/**
 * 查询智能助手最近对话历史。
 * @param limit 返回条数上限。
 * @returns 助手历史消息和卡片数据，不改变后端业务状态。
 */
export function getAssistantHistory(limit: string | number = 20) {
  return apiGet<AssistantHistoryPayload>("/agent/assistant/history", { query: { limit } });
}

/**
 * 清空当前 Workspace 下的助手历史。
 * @returns 清理结果，会改变后端助手会话记录。
 */
export function clearAssistantHistory() {
  return apiPostJson<AssistantClearResult>("/agent/assistant/clear", {});
}

/**
 * 发起助手流式对话请求。
 * @param payload 用户消息和前端上下文历史。
 * @param options 流式请求选项和事件回调。
 * @returns 流式读取控制结果，会在后端产生助手执行记录。
 */
export function streamAssistant(payload: AssistantStreamPayload, options: StreamRequestOptions = {}) {
  return apiStreamJson("/agent/assistant/stream", payload, options);
}
