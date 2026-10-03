import type {
  CreationContentType,
  PlatformDeliveryAction,
  PlatformDeliveryMode,
} from '#/features/account';

import { requestClient } from '#/api/request';

/** 管理端聚合仅包含当前非移出目标计数；不能据此审批或发送。 */
export interface PublishRuleImpact {
  sceneKey: string;
  sceneVersion: string;
  ruleBundleId: string;
  ruleVersion: string;
  ruleHash: string;
  targetCount: string;
  unconfirmedTargetCount: string;
  missingCurrentPackageCount: string;
  currentPackageCount: string;
  selectedRulePackageCount: string;
  otherRulePackageCount: string;
  reservedClaimCount: string;
  unknownClaimCount: string;
  runningAttemptCount: string;
}

/** 读取当前实例数据库的场景发布影响；不查询租户载荷或改变状态。 */
export function getPublishRuleImpact(query: {
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
}) {
  return requestClient.get<PublishRuleImpact>('/publish/admin/rule/impact', {
    params: query,
  });
}

/** 仅本空间正式草稿回执的核对摘要，不包含第三方远端标识或正文。 */
export interface PublishDeliveryEvidence {
  workspaceId: string;
  operatorUserId: string;
  platformAccountId: string;
  platformKey: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  packageVersionId: string;
  payloadHash: string;
  commandId: string;
  jobId: string;
  attemptId: string;
  claimId: string;
  claimVersion: string;
  receiptId: string;
  adapterKey: string;
  /** 原 Worker 执行器版本；旧 Attempt 没有快照时为空。 */
  adapterVersion: null | number;
  deliveryAction: 'saveDraft';
  receiptType: 'draftSaved';
  receivedTime: string;
}

/**
 * 核对已有确认/Job/Attempt/Claim/回执链；必须同时有平台读取和空间发布读取权限。
 * @param query 明确空间、Attempt 与当前查看的规则 ID/摘要。
 * @returns 只读观察候选，不产生新平台动作或验证通过结论。
 */
export function inspectPublishDeliveryEvidence(query: {
  workspaceId: string;
  attemptId: string;
  ruleBundleId: string;
  expectedRuleHash: string;
}) {
  return requestClient.get<PublishDeliveryEvidence>(
    '/publish/admin/rule/deliveryEvidence',
    { params: query },
  );
}

/** 受控失败或未知 Attempt 的内部观察；不证明平台最终结果。 */
export interface PublishControlledAttemptOutcome {
  workspaceId: string;
  operatorUserId: string;
  platformAccountId: string;
  platformKey: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  packageVersionId: string;
  payloadHash: string;
  commandId: string;
  jobId: string;
  attemptId: string;
  observationReceiptId: string;
  claimId: string;
  claimVersion: string;
  testGrantId: string;
  adapterKey: string;
  adapterVersion: null | number;
  deliveryAction: 'saveDraft';
  attemptStatus: 'failed' | 'unknown';
  step: string;
  testGrantEffectCheckedAtUtc: null | string;
  startedTime: string;
  finishedTime: string;
}

/**
 * 核对已有受控异常 Attempt 的冻结包、确认链及内部观察。
 * @param query 明确空间、Attempt 与规则版本摘要。
 * @returns 只读内部事实，不登记验证、重试或查询供应商最终状态。
 */
export function inspectPublishControlledAttemptOutcome(query: {
  workspaceId: string;
  attemptId: string;
  ruleBundleId: string;
  expectedRuleHash: string;
}) {
  return requestClient.get<PublishControlledAttemptOutcome>(
    '/publish/admin/rule/controlledAttemptOutcome',
    { params: query },
  );
}

/** 当前 API 实例代码声明的有限摘要，不是已接入平台清单。 */
export interface PublishAdapterCatalog {
  records: {
    adapterKey: string;
    version: number;
    combinationCount: number;
  }[];
  nextCursor: null | string;
}

export interface PublishAdapterRuntimeStatus {
  adapterKey: string;
  instanceId: null | string;
  deployVersion: null | string;
  status: 'degraded' | 'fault' | 'healthy' | 'unknown';
  ready: boolean;
  healthStatus: null | string;
  circuitState: null | string;
  heartbeatTime: null | string;
  failureRate: null | string;
  averageLatencyMs: null | number;
}

export function listPublishAdapterRuntimeStatuses(signal?: AbortSignal) {
  return requestClient.get<PublishAdapterRuntimeStatus[]>(
    '/publish/admin/adapter/runtime',
    { signal },
  );
}

/** 只投影明确平台的组合，不枚举共用连接器绑定的所有平台身份。 */
export interface PublishAdapterPlatform {
  adapterKey: string;
  version: number;
  platformKey: string;
  platformIdentitySupported: boolean;
  combinations: {
    contentType: CreationContentType;
    presentationSubtype: null | string;
    deliveryMode: PlatformDeliveryMode;
    deliveryAction: PlatformDeliveryAction;
    successMeaning: 'accepted' | 'draftSaved' | 'exported' | 'handedOff';
    connectionStrategyKeys: string[];
    fields: Record<string, string>;
    mediaRoles: Record<string, string[]>;
    stylePolicies: Record<string, number[]>;
    versionedPreparationSupported: boolean;
    frozenSubmissionSupported: boolean;
    identityMode: 'configured' | 'fixed';
    protocolKey: null | string;
    minProtocolContractVersion: number;
    maxProtocolContractVersion: number;
  }[];
  resultQuerySupported: boolean;
  providerIdempotencySupported: boolean;
  revokeSupported: boolean;
}

/** 后台场景接入依赖诊断；只读代码、资源和应用状态，不代表真实平台已验收。 */
export interface PublishSceneDependency {
  sceneKey: string;
  platformKey: string;
  ruleBundleId: null | string;
  ruleVersionNo: null | number;
  ruleHash: null | string;
  adapterKey: null | string;
  adapterVersion: null | number;
  platformIdentitySupported: boolean;
  workerReady: boolean;
  preparationIntegrated: boolean;
  submissionIntegrated: boolean;
  applicationRequired: boolean;
  applicationAvailable: boolean;
  resourcesAvailable: boolean;
  blockers: { code: string; message: string }[];
}

/** 查询指定场景的适配器、准备/提交流水线、应用和资源依赖。 */
export function getPublishSceneDependency(
  sceneKey: string,
  signal?: AbortSignal,
) {
  return requestClient.get<PublishSceneDependency>(
    '/publish/capability/scene-dependency',
    { params: { sceneKey }, signal },
  );
}

/** 发布 Attempt 的后台脱敏监控行，不包含请求/响应原文。 */
export interface PublishAttemptMonitor {
  workspaceId: string;
  attemptId: string;
  publishPackageId: string;
  packageVersionId: null | string;
  platformAccountId: string;
  platformKey: null | string;
  sceneKey: null | string;
  ruleBundleId: null | string;
  ruleVersionNo: null | number;
  ruleHash: null | string;
  adapterKey: null | string;
  adapterVersion: null | number;
  actionType: null | string;
  step: null | string;
  status: null | string;
  failureCategory: null | string;
  errorCode: null | string;
  errorMessage: null | string;
  externalRefPresent: boolean;
  planId: null | string;
  planTargetId: null | string;
  claimVersion: null | string;
  startedTime: null | string;
  finishedTime: null | string;
}

/** 后台运行监控分页条件；workspaceId 是必填租户边界。 */
export interface PublishAttemptMonitorQuery {
  workspaceId: string;
  platformKey?: string;
  sceneKey?: string;
  adapterKey?: string;
  status?: string;
  failureCategory?: string;
  fromTime?: string;
  toTime?: string;
  page: number;
  pageSize: number;
}

/**
 * 按稳定键游标读取当前 API 实例的连接器代码摘要。
 * @param afterKey 上页 nextCursor，首屏省略。
 * @param limit 每次 1 至 100 条。
 * @param signal 只读取消信号。
 * @returns 有限摘要，不读租户数据、不联网、不安装或激活连接器。
 */
export function listPublishAdapterDeclarations(
  afterKey?: string,
  limit = 20,
  signal?: AbortSignal,
) {
  return requestClient.get<PublishAdapterCatalog>(
    '/publish/admin/adapter/catalog',
    { params: { afterKey, limit }, signal },
  );
}

/**
 * 读取连接器对明确真实平台的代码组合。
 * @param adapterKey 已部署代码键，不使用显示名。
 * @param platformKey 一个真实平台键，未知身份会明确返回不支持。
 * @param signal 只读取消信号。
 * @returns 单平台只读声明，不证明 Worker 一致、平台在线、规则生效或账号授权。
 */
export function getPublishAdapterPlatformDeclaration(
  adapterKey: string,
  platformKey: string,
  signal?: AbortSignal,
) {
  return requestClient.get<PublishAdapterPlatform>(
    '/publish/admin/adapter/platform',
    { params: { adapterKey, platformKey }, signal },
  );
}

/**
 * 分页读取指定 Workspace 的脱敏发布运行记录。
 * @param query 平台、场景、适配器、状态和时间范围。
 * @param signal 取消信号。
 * @returns 不含正文、请求响应原文、Token 或凭据的运行摘要。
 */
export function listPublishAttemptMonitor(
  query: PublishAttemptMonitorQuery,
  signal?: AbortSignal,
) {
  return requestClient.get<{
    records: PublishAttemptMonitor[];
    totalCount: number;
  }>('/publish/admin/monitor/attempts', { params: query, signal });
}
