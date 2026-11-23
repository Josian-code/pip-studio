import { apiGet, apiPostJson } from "@/shared/api/request";
import type { CreationContentType, CreationMode, CreativeBriefInput, CreativeBriefPreview } from "@/features/content/creation";

/** 临时方向只保留在原会话，候选序号不是持久化 Topic ID。 */
export interface SubscriptionExpansionCandidate {
  candidateId: number;
  angleTitle: string;
  coreViewpoint: string;
  audienceHint: string;
  approach: string;
  outline: string[];
  evidenceRefs: string[];
  riskNotes: string[];
}

/** 额度报价和原任务投影，不返回完整来源、画像或模型 Prompt。 */
export interface SubscriptionExpansionSnapshot {
  sessionId: string;
  commandId: string;
  jobId: string | null;
  status: string;
  scopeHash: string;
  maximumQuotaUnits: string;
  expiresAt: string;
  sourceScope: string;
  sourceIncomplete: boolean;
  errorCode: string;
  channelItemId: string;
  hotspotItemId?: string | null;
  sourceTitle: string;
  creationMode: string;
  accountId: string | null;
  contentType: string;
  userRequirements: string | null;
  /** 本轮原始创作条件及当时有效值；历史独立发散可为空，不返回来源正文或模型 Prompt。 */
  creationContext?: {
    input: CreativeBriefInput;
    expectedIdentityVersion?: number | null;
    expectedProfileVersion?: number | null;
    requirements?: (Omit<CreativeBriefPreview["requirements"], "issues"> & { issues: string[] }) | null;
  } | null;
  candidates: SubscriptionExpansionCandidate[];
}

/** 原准备 UUID 在请求前保存到路由；重复请求不得修改本轮输入。 */
export interface SubscriptionExpansionPreparePayload {
  workspaceId: string;
  requestId: string;
  channelItemId: string;
  creationMode: CreationMode;
  accountId?: string;
  expectedIdentityVersion?: number;
  expectedProfileVersion?: number;
  contentType: CreationContentType;
  userRequirements: string;
  /** 本次输入由服务端重新合并，不提交原画像或有效条件证明。 */
  creationInput?: CreativeBriefInput;
}

/** 准备原材料和最高额度，不调用模型或扣费。 */
export function prepareSubscriptionExpansion(payload: SubscriptionExpansionPreparePayload, signal?: AbortSignal) {
  return apiPostJson<SubscriptionExpansionSnapshot>("/inspiration/subscription/expansion/prepare", payload, { signal });
}

/** 明确确认原预算后启动唯一任务；重复点击不重建收费任务。 */
export function startSubscriptionExpansion(
  payload: { workspaceId: string; commandId: string; expectedScopeHash: string },
  signal?: AbortSignal,
) {
  return apiPostJson<SubscriptionExpansionSnapshot>("/inspiration/subscription/expansion/start", payload, { signal });
}

/** 原 UUID 只读恢复；无结果与过期均不自动重发 POST。 */
export function recoverSubscriptionExpansion(query: { workspaceId: string; requestId: string }, signal?: AbortSignal) {
  return apiGet<SubscriptionExpansionSnapshot | null>("/inspiration/subscription/expansion/recovery", { query, signal });
}
