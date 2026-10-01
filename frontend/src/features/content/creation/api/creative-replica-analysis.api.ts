import { apiGet, apiPostJson } from "@/shared/api/request";
import type { CreativeBriefSnapshot } from "./creative-brief.api";
import type { CreativeGenerationQuota } from "./creative-generation.api";

/** 原文声称及其已读片段锚点；不等于现实事实核验。 */
export interface ReplicaSourceClaim {
  claim: string;
  evidenceExcerpt: string;
}

/** 与来源事实分离的 AI 方法推断，采用前允许用户修改。 */
export interface ReplicaAnalysisCandidate {
  sourceFacts: ReplicaSourceClaim[];
  sourceOpinions: ReplicaSourceClaim[];
  method: { angle: string; structure: string; rhythm: string; expression: string };
  originalBrief: string;
  uncertainties: string[];
}

/** 独立分析只投影定位、报价和状态，不返回内部 Command 或原文 Prompt。 */
export interface CreativeReplicaAnalysis {
  workspaceId: string;
  briefId: string;
  briefVersion: string;
  sourceSnapshotId: string;
  sourceSnapshotHash: string;
  commandId: string;
  commandStatus: string;
  confirmedTime: string | null;
  scopeHash: string;
  maximumQuotaUnits: string;
  job: {
    jobId: string;
    status: "queued" | "running" | "completed" | "failed" | "canceled";
    cancelRequested: boolean;
    attempts: number;
    maxAttempts: number;
    message: string;
  } | null;
  quota: CreativeGenerationQuota | null;
  candidateId: string | null;
  candidate: ReplicaAnalysisCandidate | null;
  errorCode: string;
  errorMessage: string;
}

/** 持久原键准备，不调用模型或预占额度。 */
export function prepareReplicaAnalysis(payload: {
  workspaceId: string; briefId: string; expectedVersion: string; requestId: string;
}) {
  return apiPostJson<CreativeReplicaAnalysis>("/content/replica-analysis/prepare", payload);
}

/** 用户接受独立报价后才启动一次模型分析。 */
export function startReplicaAnalysis(payload: {
  workspaceId: string; commandId: string; expectedScopeHash: string;
}) {
  return apiPostJson<CreativeReplicaAnalysis>("/content/replica-analysis/start", payload);
}

/** 只读恢复原 Command，不重建分析输入或费用。 */
export function getReplicaAnalysis(query: { workspaceId: string; commandId: string }, signal?: AbortSignal) {
  return apiGet<CreativeReplicaAnalysis>("/content/replica-analysis/detail", { query, signal });
}

/** 网络结果未知时按原请求键核对，未观察到不能自动换键。 */
export function recoverReplicaAnalysis(query: { workspaceId: string; requestId: string }, signal?: AbortSignal) {
  return apiGet<{ observed: boolean; analysis: CreativeReplicaAnalysis | null }>(
    "/content/replica-analysis/recovery", { query, signal }
  );
}

/** 用户审阅并修改方法后采用，服务端核对候选、来源和 Brief CAS。 */
export function adoptReplicaAnalysis(payload: {
  workspaceId: string; briefId: string; expectedVersion: string; commandId: string;
  candidateId: string; sourceSnapshotId: string; sourceSnapshotHash: string; method: string;
}) {
  return apiPostJson<CreativeBriefSnapshot>("/content/replica-analysis/adopt", payload);
}
