import { apiGet, apiPostJson } from "@/shared/api/request";

export type LegacyPublishRecordKind = "package" | "draft" | "receipt";

/** 旧状态只作为原样线索，草稿/回执不代表公开发布。 */
export interface LegacyPublishRecord {
  recordId: string;
  recordKind: LegacyPublishRecordKind;
  packageId: string | null;
  contentItemId: string | null;
  accountId: string | null;
  commandId: string | null;
  jobId: string | null;
  platformKey: string | null;
  title: string | null;
  originalStatus: string | null;
  deleted: boolean;
  updatedAt: string | null;
  dispatchStartedAt: string | null;
  externalRefId: string | null;
  attemptPresent: boolean;
  draftPresent: boolean;
  receiptPresent: boolean;
}

/** 无原始输入/输出的任务视图，停用资格不等于允许重发。 */
export interface LegacyPublishJob {
  jobId: string;
  accountId: string | null;
  operatorUserId: string | null;
  commandId: string | null;
  articleId: string | null;
  contentItemId: string | null;
  packageId: string | null;
  jobType: string;
  originalStatus: string;
  version: string;
  deleted: boolean;
  attempts: number;
  startedAt: string | null;
  leasePresent: boolean;
  resultPresent: boolean;
  linkageStatus: string;
  inspectionHash: string;
  retirementAvailable: boolean;
  retirementCommandId: string;
}

export interface LegacyPublishPage<T> {
  items: T[];
  hasMore: boolean;
  nextCursor: string | null;
}

export interface LegacyRetirementConfirmation {
  commandId: string;
  jobId: string;
  accountId: string;
  status: string;
  inspectionHash: string;
  note: string;
  expiresAt: string;
}

/** 分页读取明确空间旧包/草稿/回执，包含软删除，不查询第三方。 */
export function listLegacyPublishRecords(query: {
  workspaceId: string; recordKind: LegacyPublishRecordKind; afterId?: string; limit: number;
}, signal?: AbortSignal) {
  return apiGet<LegacyPublishPage<LegacyPublishRecord>>("/publish/legacy/records", { query, signal });
}

/** 分页读取旧任务及实际包关联质量，不创建任务或提供原始载荷。 */
export function listLegacyPublishJobs(query: {
  workspaceId: string; afterId?: string; limit: number;
}, signal?: AbortSignal) {
  return apiGet<LegacyPublishPage<LegacyPublishJob>>("/publish/legacy/jobs", { query, signal });
}

/** 原任务只读回查，不取消、恢复或重发。 */
export function getLegacyPublishJob(query: { workspaceId: string; jobId: string }, signal?: AbortSignal) {
  return apiGet<LegacyPublishJob>("/publish/legacy/job", { query, signal });
}

/** 冻结本人已查看的原任务事实并准备停用 Command，不释放历史分发限制。 */
export function prepareLegacyPublishRetirement(payload: {
  workspaceId: string; jobId: string; expectedInspectionHash: string; requestId: string; note: string;
}, signal?: AbortSignal) {
  return apiPostJson<LegacyRetirementConfirmation>("/publish/legacy/retirement/prepare", payload, { signal });
}

/** 原 UUID 只读恢复停用意图，不自动创建新请求。 */
export function recoverLegacyPublishRetirement(query: {
  workspaceId: string; requestId: string;
}, signal?: AbortSignal) {
  return apiGet<LegacyRetirementConfirmation | null>("/publish/legacy/retirement/recovery", { query, signal });
}

/** 执行经统一 Command 本人确认的停用，不证明平台无效果，也不解锁旧包。 */
export function executeLegacyPublishRetirement(payload: { workspaceId: string; commandId: string }, signal?: AbortSignal) {
  return apiPostJson<LegacyPublishJob>("/publish/legacy/retirement/execute", payload, { signal });
}

/** 人工核对结论；公开报告不等于供应商验证。 */
export type LegacyPublishOutcome = "unknownLegacy" | "draftSaved" | "publicationReported" | "noEffectConfirmed";
export type LegacyPublishEvidenceSource = "platformConsole" | "platformSupport" | "otherManual";

export interface LegacyPublishResolution {
  resolutionId: string;
  revisionNo: number;
  commandId: string;
  outcome: LegacyPublishOutcome;
  evidenceSource: LegacyPublishEvidenceSource;
  evidenceReference: string;
  note: string;
  sourceHash: string;
  providerVerified: boolean;
  distributionClaim: {
    claimId: string;
    status: string;
    accountId: string;
    legacyResolutionId: string | null;
    ownerTargetId: string | null;
  } | null;
}

export interface LegacyPublishSource {
  recordKind: LegacyPublishRecordKind;
  recordId: string;
  contentItemId: string | null;
  accountId: string | null;
  platformKey: string | null;
  originalStatus: string | null;
  deleted: boolean;
  sourceHash: string;
  noEffectAvailable: boolean;
  latestResolution: LegacyPublishResolution | null;
}

export interface LegacyPublishResolveConfirmation {
  commandId: string;
  recordKind: LegacyPublishRecordKind;
  recordId: string;
  accountId: string;
  platformKey: string;
  status: string;
  sourceHash: string;
  previousResolutionId: string | null;
  outcome: LegacyPublishOutcome;
  evidenceSource: LegacyPublishEvidenceSource;
  evidenceReference: string;
  note: string;
  expiresAt: string;
}

/** 精确读取原记录和最近核对代次；不更新原状态或调用平台。 */
export function getLegacyPublishResolutionSource(query: {
  workspaceId: string; recordKind: LegacyPublishRecordKind; recordId: string;
}, signal?: AbortSignal) {
  return apiGet<LegacyPublishSource>("/publish/legacy/resolution/source", { query, signal });
}

/** 根据实际审阅摘要准备核对意图；不封存或解除限制。 */
export function prepareLegacyPublishResolution(payload: {
  workspaceId: string; recordKind: LegacyPublishRecordKind; recordId: string; expectedSourceHash: string;
  expectedResolutionId: string | null; outcome: LegacyPublishOutcome; evidenceSource: LegacyPublishEvidenceSource;
  evidenceReference: string; note: string; requestId: string;
}, signal?: AbortSignal) {
  return apiPostJson<LegacyPublishResolveConfirmation>("/publish/legacy/resolution/prepare", payload, { signal });
}

/** 按永久 UUID 只读恢复本人原核对意图，不自动重新准备。 */
export function recoverLegacyPublishResolution(query: {
  workspaceId: string; requestId: string;
}, signal?: AbortSignal) {
  return apiGet<LegacyPublishResolveConfirmation | null>("/publish/legacy/resolution/recovery", { query, signal });
}

/** 执行用户明确确认的核对，追加审计结论，不执行平台或自动重新发送。 */
export function executeLegacyPublishResolution(payload: {
  workspaceId: string; commandId: string;
}, signal?: AbortSignal) {
  return apiPostJson<LegacyPublishResolution>("/publish/legacy/resolution/execute", payload, { signal });
}
