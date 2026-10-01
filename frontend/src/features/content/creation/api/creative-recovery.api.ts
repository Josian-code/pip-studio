import { apiGet } from "@/shared/api/request";

/** 原操作者永久键；不是授权凭证，不包含输入原文。 */
export interface CreativeRecoveryQuery {
  workspaceId: string;
  briefRequestId?: string;
  itemRequestId?: string;
  inputRequestId?: string;
  sourceRequestId?: string;
  generationRequestId?: string;
  copyRequestId?: string;
  legacySourceRequestId?: string;
}
export interface CreativeRecovery {
  briefId: string | null;
  itemId: string | null;
  inputVersionId: string | null;
  sourceJobId: string | null;
  commandId: string | null;
  copiedItemId: string | null;
  legacySourceBriefId: string | null;
  legacySourceJobId: string | null;
}

/**
 * 找回刷新前原写请求已经提交的轻量定位，不重放保存或模型调用。
 * @param query 明确空间、当前操作者的原请求键。
 * @param signal 请求取消；调用方仍需隔离空间变化后的晚到结果。
 * @returns 可空 ID；空值只表示当前未找到，不能据此自动新建或重收费。
 */
export function recoverCreativeRequests(query: CreativeRecoveryQuery, signal?: AbortSignal) {
  return apiGet<CreativeRecovery>("/content/creation/recovery", { query: { ...query }, signal });
}
