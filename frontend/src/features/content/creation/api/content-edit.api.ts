import { apiGet, apiPostJson } from "@/shared/api/request";
import type { CreativeGenerationQuota } from "./creative-generation.api";
import type { ContentDocument, ContentRevisionWorkspace } from "./content-revision.api";
import type { NeutralTextSelection } from "@/features/content/rich-editor";

/** 编辑任务独立于生成任务和平台发送。 */
export interface ContentEdit {
  workspaceId: string;
  contentItemId: string;
  baseBodyId: string;
  baseItemVersion: string;
  baseBodyVersion: string;
  baseBodyHash: string;
  commandId: string;
  commandStatus: string;
  confirmedTime: string | null;
  scopeHash: string;
  modelSource?: "managed" | "workspace";
  maximumQuotaUnits: string | null;
  job: {
    jobId: string;
    status: "queued" | "running" | "completed" | "failed" | "canceled";
    cancelRequested: boolean;
    attempts: number;
    maxAttempts: number;
    message: string;
  } | null;
  quota: CreativeGenerationQuota | null;
  candidate: {
    candidateId: string;
    documentHash: string;
    document: ContentDocument;
    adoptedBodyId: string | null;
  } | null;
  errorCode: string;
  errorMessage: string;
}

export type ContentEditSelection = NeutralTextSelection;

/** 只读查询当前部署是否具备选区编辑所需的事实结构。 */
export function getContentEditAvailability(query: { workspaceId: string }, signal?: AbortSignal) {
  return apiGet<{ available: boolean }>("/content/edit/availability", { query, signal });
}

/** 冻结原选区及模型费用，无外部调用。 */
export function prepareContentEdit(payload: ContentEditSelection & {
  workspaceId: string;
  contentItemId: string;
  contentBodyId: string;
  expectedItemVersion: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
  instruction: string;
  operation?: "replace" | "insertAfter";
  previousCandidateId?: string;
  requestId: string;
}) {
  return apiPostJson<ContentEdit>("/content/edit/prepare", payload);
}

/** 用户确认原报价后创建唯一编辑 Job。 */
export function startContentEdit(payload: { workspaceId: string; commandId: string; expectedScopeHash: string }) {
  return apiPostJson<ContentEdit>("/content/edit/start", payload);
}

/** 只读查看原任务及成功候选。 */
export function getContentEdit(query: { workspaceId: string; commandId: string }, signal?: AbortSignal) {
  return apiGet<ContentEdit>("/content/edit/detail", { query, signal });
}

/** 结果未知时按原请求键核对，不自动重发或换键。 */
export function recoverContentEdit(query: { workspaceId: string; requestId: string }, signal?: AbortSignal) {
  return apiGet<{ observed: boolean; edit: ContentEdit | null }>("/content/edit/recovery", { query, signal });
}

/** 审阅后采用，服务端校验冻结选区的双 CAS。 */
export function adoptContentEdit(payload: {
  workspaceId: string;
  candidateId: string;
  expectedDocumentHash: string;
  expectedItemVersion: string;
}) {
  return apiPostJson<ContentRevisionWorkspace>("/content/edit/adopt", payload);
}
