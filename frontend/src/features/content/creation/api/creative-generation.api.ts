import type { CreativeBriefVersion } from "./creative-brief-version.api";
import { apiGet, apiPostJson } from "@/shared/api/request";

/** 全部 Long ID/CAS 保持字符串；引用的是生成时基线，不是当前工作稿。 */
export interface CreativeGenerationRequest {
  schemaVersion: 1 | 2 | 3;
  briefVersionId: string;
  inputHash: string;
  contentItemId: string;
  baseItemVersion: string;
  baseBodyId: string;
  baseBodyVersion: string;
  baseBodyHash: string;
  retryOfCommandId?: string;
  retryStepKey?: string;
}

/** 仅原候选持有；模型分析和说明仍是不可信文字，不可直接用 v-html。 */
export interface CreativeCandidateProvenance {
  schemaVersion: 1;
  jobId: string;
  commandId: string;
  scopeHash: string;
  request: CreativeGenerationRequest;
  sourceThinking: { sourceOrdinal: number; structure: string }[];
  verificationNotes: string[];
  /** 来源 ID 与引文位置由服务端绑定，只证明文字曾出现在已读资料。 */
  factSourceSnapshotId?: string | null;
  factReferences?: { sourceOrdinal: number; start: number; end: number; excerpt: string; claim: string }[] | null;
}

/** 额度不是供应商货币账单，禁止用 JS 浮点数计算。 */
export interface CreativeGenerationQuota {
  reservationId: string;
  status: "reserved" | "closed" | "reconciliationRequired";
  maximumUnits: string;
  /** 剩余预占，含尚未结算的分配，不是钱包可用余额。 */
  remainingUnits: string;
  allocatedUnits: string;
  consumedUnits: string;
}

export interface CreativeGeneration {
  workspaceId: string;
  commandId: string;
  /** 与 Job 状态分开；原确认可被拒绝，不表示发送许可。 */
  commandStatus: string;
  confirmedTime: string | null;
  scopeHash: string;
  modelSource?: "managed" | "workspace";
  maximumQuotaUnits: string | null;
  request: CreativeGenerationRequest;
  inputVersion: CreativeBriefVersion;
  job: {
    jobId: string;
    status: "queued" | "running" | "completed" | "failed" | "canceled";
    cancelRequested: boolean;
    /** 领取次数，不是模型调用次数。 */
    attempts: number;
    maxAttempts: number;
    message: string;
  } | null;
  quota: CreativeGenerationQuota | null;
  outcome: {
    candidateBodyId: string;
    bodyHash: string;
    /** 历史观测，核账后不改此字段；当前预算见 quota。 */
    meteringStatusAtCompletion:
      | "prepared"
      | "dispatched"
      | "unknown"
      | "settled"
      | "released"
      | "reconciliationRequired"
      | null;
  } | null;
  /** 图片任务按冻结顺序返回；未开始的步骤不等于免费或失败。图文任务可省略。 */
  imageSteps?: {
    stepKey: string;
    status: "pending" | "prepared" | "dispatched" | "unknown" | "settled" | "released" | "reconciliationRequired";
    assetId: string | null;
  }[];
  errorCode: string;
  errorMessage: string;
}

export interface CreativeGenerationPreparePayload {
  workspaceId: string;
  briefVersionId: string;
  expectedInputHash: string;
  contentItemId: string;
  expectedVersion: string;
  contentBodyId: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
  /** 永久 Command 幂等键；重试保留原键和完整基线。 */
  requestId: string;
}

export interface CreativeGenerationStartPayload {
  workspaceId: string;
  commandId: string;
  /** 用户查看并接受的原生成条件；冲突后不能换新摘要自动提交。 */
  expectedScopeHash: string;
}

export interface CreativeImageRetryPreparePayload {
  workspaceId: string;
  parentCommandId: string;
  expectedParentScopeHash: string;
  stepKey: string;
  expectedVersion: string;
  contentBodyId: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
  requestId: string;
}

/** 为终态任务中明确未发送的下一张图片准备新的单张预算确认。 */
export function prepareCreativeImageRetry(payload: CreativeImageRetryPreparePayload) {
  return apiPostJson<CreativeGeneration>("/content/generation/image/retry/prepare", payload);
}

/**
 * 为原冻结输入和现有工作稿准备生成确认。
 * @param payload 精确输入、工作基线和永久请求键，不能提交价格或 Prompt。
 * @returns 原或新待确认意图及最高额度；不预占、不调用模型。
 */
export function prepareCreativeGeneration(payload: CreativeGenerationPreparePayload) {
  return apiPostJson<CreativeGeneration>("/content/generation/prepare", payload);
}

/**
 * 用户接受原生成条件后预占并启动唯一任务。
 * @param payload 已查看的原 Command 与 scopeHash，不是平台发送确认。
 * @returns 当前任务；网络重试返回原 Job，不重启终态或重发已 dispatch 的模型步骤。
 */
export function startCreativeGeneration(payload: CreativeGenerationStartPayload) {
  return apiPostJson<CreativeGeneration>("/content/generation/start", payload);
}

/**
 * 读取原条件、独立候选索引与当前预算。
 * @param query 明确空间及原 Command，后端复核原操作者与当前读取权限。
 * @param signal 可取消查询；空间切换后调用方仍须丢弃晚到结果。
 * @returns 原生成事实；取消使用 execution 的任务取消接口，不用通用任务重试复制收费意图。
 */
export function getCreativeGeneration(query: { workspaceId: string; commandId: string }, signal?: AbortSignal) {
  return apiGet<CreativeGeneration>("/content/generation/detail", { query, signal });
}
