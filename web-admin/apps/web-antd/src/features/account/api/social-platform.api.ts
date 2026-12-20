import type { AccountContentDefaults } from './account-content-defaults.types';

import { requestClient } from '#/api/request';
export type PublishCapabilityStatus = 'blocked' | 'conditional' | 'ready';
export interface PublishCapabilityReason {
  code: string;
  message: string;
}
export interface PublishCapabilityCheck {
  status: PublishCapabilityStatus;
  blockedReasons: PublishCapabilityReason[];
  conditions: PublishCapabilityReason[];
}
export interface PublishCapabilityDetail {
  workspaceId: string;
  accountId: string;
  platformKey: string;
  platformVersion: null | string;
  accountVersion: null | string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: null | string;
  evaluatedAt: string;
  directoryBlockers: PublishCapabilityReason[];
  content: null | {
    contentItemId: string;
    contentBodyId: string;
    contentType: string;
    itemVersion: null | string;
    bodyVersion: null | string;
    versionNo: null | number;
  };
  creationForms: Array<{
    contentType: CreationContentType;
    productionImplemented: boolean;
    canCreate: boolean;
    blockedReasons: PublishCapabilityReason[];
  }>;
  records: PublishSceneCapability[];
  totalCount: number;
}
export interface PublishSceneCapability {
  sceneKey: string;
  name: string;
  contentType: string;
  presentationSubtype: null | string;
  deliveryMode: PlatformDeliveryMode;
  deliveryAction: PlatformDeliveryAction;
  successMeaning: string;
  disabled: boolean;
  sceneVersion: null | string;
  ruleBundleId: null | string;
  ruleVersionNo: null | number;
  ruleHash: null | string;
  ruleAdapterKey: null | string;
  adapter: null | {
    adapterKey: string;
    version: number;
    preparationIntegrated: boolean;
    submissionIntegrated: boolean;
    articleHtmlPreviewSupported: boolean;
    resultQuerySupported: boolean;
    providerIdempotencySupported: boolean;
    revokeSupported: boolean;
  };
  canCreate: boolean;
  canPrepare: boolean;
  canSubmit: boolean;
  create: PublishCapabilityCheck;
  prepare: PublishCapabilityCheck;
  submit: PublishCapabilityCheck;
}
import type {
  PublishControlledAttemptOutcome,
  PublishDeliveryEvidence,
  PublishStatistics,
} from '#/features/publish';

/** 内容形式枚举不表示已接入生产链路，来源类型与之独立。 */
export type CreationContentType = 'article' | 'audio' | 'image' | 'video';
/** 真实交付通道，不把导出或客户端接力显示成平台公开。 */
export type PlatformDeliveryMode = 'clientHandoff' | 'export' | 'serverApi';
export type PlatformDeliveryAction =
  | 'export'
  | 'handoff'
  | 'saveDraft'
  | 'submit';
export type PlatformEvidenceType = 'officialDocument' | 'sourceCode';
/** 仅为无执行能力的 JSON 值；fieldsSchema 的受限语言仍由后端校验。 */
export type PlatformConfigJsonValue =
  | boolean
  | null
  | number
  | string
  | PlatformConfigJsonValue[]
  | { [key: string]: PlatformConfigJsonValue };

/** 平台连接所需参数的描述；不存储用户凭据值或默认秘密。 */
export interface PlatformConnectionField {
  placeholder?: string | null;
  helpText?: string | null;
  key: string;
  label: string;
  inputType: 'password' | 'select' | 'text';
  required: boolean;
  secret: boolean;
  maxLength: number;
  options?: { value: string; label: string }[];
  valueOwner?: 'account' | 'systemApplication' | null;
}

/** 配置声明不代表连接器已部署；真实动作由代码能力另行判定。 */
export interface PlatformConnectionMethod {
  guide?: { steps: string[]; helpUrl?: string | null } | null;
  key: string;
  type: 'appCredentials' | 'localSession' | 'none' | 'oauth' | 'qrcode' | 'token';
  displayName: string;
  description?: null | string;
  strategyKey?: null | string;
  fields: PlatformConnectionField[];
  authProtocol?: 'apiKey' | 'appCredentials' | 'browserSession' | 'none' | 'oauth1' | 'oauth2' | null;
  interaction?: 'form' | 'interactiveLogin' | 'none' | 'qrcode' | 'redirect' | null;
  executionModes?: ('appHandoff' | 'localWorker' | 'relay' | 'serverApi')[] | null;
}

/** 系统管理员维护的有类型连接方式元数据。 */
export interface PlatformConnectionConfig {
  schemaVersion: 1 | 2;
  methods: PlatformConnectionMethod[];
}

/** 全局发布目录，不是当前租户可发送平台列表。 */
export interface SocialPlatform {
  id: string;
  platformKey: string;
  name: string;
  status: 'active' | 'disabled';
  sortOrder?: number;
  /** 平台独立登记范围，与场景聚合和当前发送能力分别表达。 */
  declaredContentTypes?: CreationContentType[];
  contentDefaults?: AccountContentDefaults | null;
  connectionConfigVersion?: string;
  allowAddAccount: boolean;
  allowPrepare: boolean;
  allowSubmit: boolean;
  officialSite: null | string;
  documentationUrl: null | string;
  serviceRegion: null | string;
  description: null | string;
  logoUrl: null | string;
  connectionConfig: null | PlatformConnectionConfig;
  disabledReason: null | string;
  disabledImpactJson: null | string;
  catalogStage: 'connectable' | 'deliverable' | 'preparing' | 'recordable';
  /** ID 和 CAS 必须保持十进制字符串。 */
  version: string;
  openSceneCount: number;
  deliveryModeCount: number;
  affectedAccountCount: number;
  /** 真实已登记场景的形式，不表示已启用或可以发送。 */
  supportedContentTypes: string[];
  /** 当前页批量汇总的真实发布事实；单个平台查询可未加载。 */
  publishStatistics: PublishStatistics | null;
  activeRuleVersion: null | number;
  lastVerificationTime: null | string;
  alertCount: number;
  verificationStatus: 'unverified' | 'verified';
  lastOfficialEvidenceTime: null | string;
  lastIntegrationVerificationTime: null | string;
  runtimeStatus: 'degraded' | 'fault' | 'healthy' | 'unknown';
  effectiveCapabilityStatus: 'blocked' | 'deliverable' | 'preparable' | 'unknown';
  effectiveCapabilityReason: null | string;
}

export interface SocialPlatformAlert {
  type: string;
  level: 'error' | 'info' | 'warning';
  count: number;
  latestAt: null | string;
  action: string;
}

export function getSocialPlatformAlertSummary(
  platformKey: string,
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformAlert[]>(
    '/account/admin/socialPlatform/alertSummary',
    { params: { platformKey }, signal },
  );
}

/** 查询明确 Workspace/账号的实际平台能力；只读，不创建任务或执行外部动作。 */
export function getPlatformCapabilityDetail(
  query: {
    workspaceId: string;
    accountId: string;
    sceneKey?: string;
    contentBodyId?: string;
    contentType?: CreationContentType;
    page?: number;
    size?: number;
  },
  signal?: AbortSignal,
) {
  return requestClient.get<PublishCapabilityDetail>(
    '/publish/capability/detail',
    { params: query, signal },
  );
}

/** 平台版本和治理变更摘要，不包含规则正文和租户数据。 */
export interface PlatformChangeLog {
  occurredAt: null | string;
  changeType: string;
  resourceKey: string;
  beforeStatus: null | string;
  afterStatus: null | string;
  result: string;
  requestId: null | string;
  ruleHash: null | string;
  operatorUserId: null | string;
}

export interface PlatformDisableImpact {
  recordedAccountCount: number;
  activeConnectionCount: number;
  pendingPackageCount: number;
  pendingExecutionCount: number;
  runningAttemptCount: number;
  unknownAttemptCount: number;
}

/** 查询平台当前停用影响快照；只返回脱敏聚合。 */
export function getPlatformDisableImpact(
  platformKey: string,
  signal?: AbortSignal,
) {
  return requestClient.get<PlatformDisableImpact>(
    '/publish/admin/platform/disable-impact',
    { params: { platformKey }, signal },
  );
}

/** 分页读取平台已有规则版本与治理转移记录。 */
export function listPlatformChangeLogs(
  query: SocialPlatformPageQuery & { platformKey: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformChangeLog>>(
    '/account/admin/socialPlatform/changeLogPage',
    { params: query, signal },
  );
}

/** 平台级接入应用；只返回受控引用和策略，不返回 Secret/Token。 */
export interface PlatformApplication {
  id: string;
  platformKey: string;
  applicationKey: string;
  applicationName: string;
  credentialRef: null | string;
  authType: string;
  scopesJson: string;
  callbackPolicy: null | string;
  tokenRefreshPolicy: null | string;
  revokePolicy: null | string;
  externalIdentityMappingJson: null | string;
  appVersion: null | string;
  status: 'active' | 'disabled';
  disabledReason: null | string;
  version: string;
}

/** 平台应用分层诊断；unavailable/notEvaluated 是真实状态，不等于健康。 */
export interface PlatformApplicationHealth {
  id: string;
  platformKey: string;
  applicationKey: string;
  applicationName: string;
  authType: string;
  configurationStatus: 'ready' | 'disabled' | 'missingCredential';
  credentialRefPresent: boolean;
  adapterKeys: string[];
  configuredAdapterKeys: string[];
  adapterStatus: 'healthy' | 'degraded' | 'fault' | 'unknown';
  adapterHeartbeatAt: null | string;
  accountAuthorizationStatus: 'notEvaluated' | 'healthy' | 'degraded' | 'expired';
  providerProbeStatus:
    | 'unknown'
    | 'unavailable'
    | 'healthy'
    | 'degraded'
    | 'fault'
    | 'notEvaluated';
  providerProbeReasonCode: string;
  providerProbeAt: null | string;
  overallStatus: 'ready' | 'degraded' | 'blocked';
  blockedReason: string;
  version: string;
}

/** 平台级应用健康列表使用的只读诊断，保留平台过滤上下文。 */
export interface PlatformApplicationHealthPage {
  records: PlatformApplicationHealth[];
  totalCount: number;
}

export interface PlatformApplicationSavePayload {
  applicationId: null | string;
  platformKey: string;
  applicationKey: string;
  applicationName: string;
  credentialRef: null | string;
  authType: string;
  scopesJson: string;
  callbackPolicy: null | string;
  tokenRefreshPolicy: null | string;
  revokePolicy: null | string;
  externalIdentityMappingJson: null | string;
  appVersion: null | string;
  status: 'active' | 'disabled';
  disabledReason: null | string;
  expectedVersion: null | string;
  reason: string;
}

/** 平台动态字典的不可变快照；新值通过追加版本维护。 */
export interface PlatformDictionarySnapshot {
  id: string;
  platformKey: string;
  sceneKey: null | string;
  dictionaryKey: string;
  externalVersion: string;
  source: string;
  valuesJson: string;
  status: string;
  fetchedAt: null | string;
  expiresAt: null | string;
  version: null | string;
}

/** 动态字典刷新尝试；Provider 不可用和失败必须显式呈现。 */
export interface PlatformDictionaryRefreshRun {
  id: string;
  requestId: string;
  platformKey: string;
  sceneKey: null | string;
  dictionaryKey: string;
  source: string;
  previousSnapshotId: null | string;
  newSnapshotId: null | string;
  status: 'running' | 'succeeded' | 'failed' | 'unavailable';
  errorCode: null | string;
  errorMessage: null | string;
  startedAt: string;
  finishedAt: null | string;
  version: null | string;
}

export interface PlatformDictionarySavePayload {
  platformKey: string;
  sceneKey: null | string;
  dictionaryKey: string;
  externalVersion: string;
  source: string;
  valuesJson: string;
  status: string;
  snapshotId: null;
  expectedVersion: null;
  expiresAt: string;
  reason: string;
}

/** 场景媒体角色的规格、获取方式和处理边界。 */
export interface PlatformMediaPolicy {
  id: string;
  sceneKey: string;
  ruleBundleId: null | string;
  role: string;
  mimeTypesJson: string;
  containerTypesJson: string;
  codecsJson: string;
  minCount: number;
  maxCount: number;
  maxBytes: null | number;
  minWidthPx: null | number;
  maxWidthPx: null | number;
  minHeightPx: null | number;
  maxHeightPx: null | number;
  minDurationMs: null | number;
  maxDurationMs: null | number;
  minBitrateKbps: null | number;
  maxBitrateKbps: null | number;
  acquisitionMode: string;
  processingPolicyJson: string;
  rightsPolicyJson: string;
  status: string;
  version: null | string;
}

export type PlatformMediaPolicySavePayload = Omit<
  PlatformMediaPolicy,
  'id' | 'version'
> & {
  policyId: null | string;
  expectedVersion: null | string;
  reason: string;
};

/** 场景样式模板的版本快照。 */
export interface PlatformStyleTemplate {
  id: string;
  platformKey: string;
  sceneKey: string;
  contentType: CreationContentType;
  templateKey: string;
  templateVersion: number;
  schemaJson: string;
  previewJson: string;
  adapterKey: string;
  minAdapterVersion: number;
  maxAdapterVersion: number;
  status: string;
  version: null | string;
}

export type PlatformStyleTemplateSavePayload = Omit<
  PlatformStyleTemplate,
  'id' | 'version'
> & {
  templateId: null | string;
  expectedVersion: null | string;
  reason: string;
};

/** 平台场景固定身份；生效指针不能由配置包覆盖。 */
export interface SocialPlatformScene {
  id: string;
  platformKey: string;
  sceneKey: string;
  name: string;
  contentType: CreationContentType;
  presentationSubtype: null | string;
  deliveryMode: PlatformDeliveryMode;
  deliveryAction: PlatformDeliveryAction;
  successMeaning: 'accepted' | 'draftSaved' | 'exported' | 'handedOff';
  currentRuleBundleId: null | string;
  canaryRuleBundleId: null | string;
  disabled: boolean;
  emergencyDisabled: boolean;
  version: string;
}

export interface PlatformRuleTestGrant {
  id: string;
  workspaceId: string;
  platformAccountId: string;
  operatorUserId: string;
  platformKey: string;
  sceneKey: string;
  sceneVersion: string;
  ruleBundleId: string;
  ruleVersion: string;
  ruleHash: string;
  adapterKey: string;
  deliveryAction: string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: null | string;
  connectionStrategyKey: string;
  authExpiresAt: null | string;
  validUntil: string;
  status: string;
  requestId: string;
  createUserId: string;
  version: string;
  createTime: string;
}

export interface PlatformRuleTestGrantIssuePayload {
  requestId: string;
  workspaceId: string;
  platformAccountId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  validUntil: string;
  reason: string;
}

export interface PlatformRuleTestGrantRevokePayload {
  workspaceId: string;
  grantId: string;
  expectedVersion: string;
  reason: string;
}

/** 规则仅引用已部署协议与受控端点键，不允许脚本、远程 Schema 或请求地址。 */
export interface PlatformRuleSpec {
  schemaVersion: 1 | 2;
  protocolBinding?: {
    schemaVersion: 1;
    protocolKey: string;
    protocolContractVersion: number;
    endpointProfileKey: string;
    applicationKey?: string;
  };
  adapterKey: string;
  minAdapterVersion: number;
  maxAdapterVersion: number;
  connectionStrategyKey: string;
  requiredScopes: string[];
  fieldsSchema: { [key: string]: PlatformConfigJsonValue };
  fields: {
    key: string;
    label: string;
    source: 'account' | 'content' | 'material' | 'user';
    userConfirmationRequired: boolean;
  }[];
  mediaRules: {
    role: string;
    mimeTypes: string[];
    minCount: number;
    maxCount: number;
    /** 配置包要求可空字段显式为 null，不用省略字段表达默认值。 */
    maxBytes: null | number;
    minWidthPx: null | number;
    maxWidthPx: null | number;
    minHeightPx: null | number;
    maxHeightPx: null | number;
  }[];
  stylePolicyKey: string;
  stylePolicyVersion: number;
}

export interface PlatformRule {
  ruleBundleId: string;
  sceneKey: string;
  versionNo: number;
  version: string;
  status: 'active' | 'canary' | 'draft' | 'inReview' | 'retired' | 'validated';
  ruleHash: string;
  spec: PlatformRuleSpec;
}

/** 合成字段样例只读检查；不得提交真实账号字段、秘密或私人正文。 */
export interface PlatformRuleOfflineCheckPayload {
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  samples: {
    name: string;
    fields: Record<string, PlatformConfigJsonValue>;
    expectedAccepted: boolean;
    /** 可选无引用的图片元数据；必须与 expectedMediaAccepted 一同提交。 */
    mediaManifest?: Record<string, PlatformConfigJsonValue>;
    expectedMediaAccepted?: boolean;
  }[];
}

/** 仅为当前 API 实例的离线字段/代码声明结果，不改变规则状态。 */
export interface PlatformRuleOfflineCheck {
  ruleBundleId: string;
  sceneVersion: string;
  ruleVersion: string;
  ruleHash: string;
  passed: boolean;
  platformIdentitySupported: boolean;
  adapterVersion: null | number;
  missingCapabilities: string[];
  /** false 时只检查字段与静态代码声明。 */
  mediaChecked: boolean;
  /** 是否调用当前实例的真实平台投影器执行合成冻结作品检查。 */
  projectionChecked: boolean;
  samples: {
    name: string;
    expectedAccepted: boolean;
    accepted: boolean;
    expectedMediaAccepted: boolean | null;
    mediaAccepted: boolean | null;
  }[];
}

/** 追加式脱敏离线检查事实；不是规则验证通过或真实平台回执。 */
export interface PlatformRuleOfflineRun {
  id: string;
  requestId: string;
  sceneKey: string;
  adapterKey: string;
  result: PlatformRuleOfflineCheck;
  createTime: string;
}

/** 绑定已有草稿回执的观察；不证明受控联调、执行 Worker 版本或规则上线资格。 */
export interface PlatformDeliveryObservation {
  id: string;
  requestId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  adapterKey: string;
  evidence: PublishDeliveryEvidence;
  createTime: string;
}

export interface PlatformDeliveryObservationPayload {
  requestId: string;
  workspaceId: string;
  attemptId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
}

/** 受控草稿回执是内部关联记录，不等于真实联调验收或规则生效。 */
export interface PlatformControlledDraftReceipt {
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  testGrantId: string;
  evidence: PublishDeliveryEvidence;
  createTime: string;
}

/** 投稿受理的内部关联，不代表平台审核通过。 */
export type PlatformControlledSubmissionReceipt = Omit<
  PlatformControlledDraftReceipt,
  'evidence'
> & {
  evidence: Omit<PublishDeliveryEvidence, 'deliveryAction' | 'receiptType'> & {
    deliveryAction: 'submit';
    receiptType: 'accepted';
  };
};

/** 评审页只消费受控回执的公共字段，不推断受理后的审核结果。 */
export type PlatformControlledReviewReceipt = Omit<
  PlatformControlledDraftReceipt,
  'evidence'
> & {
  evidence: Omit<PublishDeliveryEvidence, 'deliveryAction' | 'receiptType'> & {
    deliveryAction: 'saveDraft' | 'submit' | 'handoff';
    receiptType: 'draftSaved' | 'accepted' | 'handedOff';
    handoffCheckedAtUtc?: null | string;
  };
};

export type ControlledAction = 'saveDraft' | 'submit' | 'handoff';

export interface ControlledReceiptInput {
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  requestId: string;
  attemptId: string;
  testGrantId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  reason: string;
}

const controlledRoutes = {
  saveDraft: ['recordControlledDraftReceipt', 'controlledDraftReceiptByRequest'],
  submit: ['recordControlledSubmissionReceipt', 'controlledSubmissionReceiptByRequest'],
  handoff: ['recordControlledHandoffReceipt', 'controlledHandoffReceiptByRequest'],
} as const;

export function registerControlledReceipt(action: ControlledAction, input: ControlledReceiptInput) {
  return requestClient.post<PlatformControlledReviewReceipt>(
    `/account/admin/socialPlatform/${controlledRoutes[action][0]}`, input,
  );
}

export function readControlledReceipt(action: ControlledAction, workspaceId: string, requestId: string) {
  return requestClient.get<PlatformControlledReviewReceipt>(
    `/account/admin/socialPlatform/${controlledRoutes[action][1]}`, { params: { workspaceId, requestId } },
  );
}

/** 已保存的受控失败/未知内部观察；不证明供应商拒绝或规则可激活。 */
export interface PlatformControlledAttemptOutcomeRecord {
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  outcome: PublishControlledAttemptOutcome;
  createTime: string;
}

export interface PlatformControlledAttemptOutcomePayload {
  requestId: string;
  workspaceId: string;
  attemptId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
}

/** 有界私有原件元数据；不含对象 Key 或公开地址。 */
export interface PlatformEvidenceArtifact {
  id: string;
  workspaceId: string;
  sha256: string;
  sizeBytes: number;
  contentType: string;
  uploaderUserId: string;
  createTime: string;
}

/** 联调材料的人工声明；不能代表平台事实或规则通过。 */
export interface PlatformIntegrationSubmission {
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  observationRunId: string;
  observationType: 'controlledAttemptOutcome' | 'controlledDraftReceipt' | 'controlledSubmissionReceipt' | 'controlledHandoffReceipt';
  attemptId: string;
  platformAccountId: string;
  testGrantId: string;
  adapterKey: string;
  adapterVersion: null | number;
  sourceKind: 'accountInspection' | 'providerConsole' | 'providerSupport';
  reportedOutcome: 'draftVisible' | 'submissionVisible' | 'handoffReported' | 'rejected' | 'unresolved';
  artifactSha256: string;
  artifactReference: string;
  applicationHash: string;
  deviceScope: 'mobileClient' | 'serverWorker' | 'webClient';
  observedAtUtc: string;
  scopeNote: string;
  submitterUserId: string;
  createTime: string;
}

/** 独立评审人的单范围意见，不改变规则状态。 */
export interface PlatformIntegrationAssessment {
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  submissionId: string;
  observationRunId: string;
  attemptId: string;
  artifactId: string;
  artifactSha256: string;
  scope:
    | 'accountIdentity'
    | 'applicationAuthorization'
    | 'failureOrUnknown'
    | 'fieldsAndMedia'
    | 'workerDeployment';
  decision: 'contradicted' | 'corroborated' | 'inconclusive';
  reason: string;
  reviewerUserId: string;
  createTime: string;
}

/** 提交时只允许引用已上传的同空间同上传人原件。 */
export type PlatformIntegrationSubmissionPayload = Pick<
  PlatformIntegrationSubmission,
  | 'applicationHash'
  | 'artifactReference'
  | 'artifactSha256'
  | 'deviceScope'
  | 'observationRunId'
  | 'reportedOutcome'
  | 'scopeNote'
  | 'sourceKind'
  | 'workspaceId'
> & {
  requestId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  observedAtUtc: string;
};

/** 核对意见需要原规则 CAS 和明确材料 ID。 */
export type PlatformIntegrationAssessmentPayload = Pick<
  PlatformIntegrationAssessment,
  'decision' | 'reason' | 'scope' | 'submissionId' | 'workspaceId'
> & {
  requestId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
};

/** 人工核验文字只表示评审人的声明，不是系统验证事实。 */
export interface PlatformRuleReviewAssessment {
  applicationScope: null | string;
  mediaBoundary: null | string;
  failureCases: null | string;
  deploymentCoverage: null | string;
  openGaps: null | string;
}

export interface PlatformRuleReview {
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  decision: 'needsEvidence' | 'recommendApproval';
  offlineRunId: null | string;
  controlledReceiptRunId: null | string;
  evidenceIds: string[];
  assessment: null | PlatformRuleReviewAssessment;
  reason: string;
  reviewerUserId: string;
  createTime: string;
}

/** 当前规则和最近评审的只读复核；任何字段都不是激活许可。 */
export interface PlatformIntegrationOpinionCount {
  scope: PlatformIntegrationAssessment['scope'];
  decision: PlatformIntegrationAssessment['decision'];
  /** 同一范围/决定下不同材料数；同一材料可能出现相反意见。 */
  submissionCount: string;
}

/** 当前规则和最近评审的只读复核；任何字段都不是激活许可。 */
export interface PlatformRuleGateSnapshot {
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  sceneVersion: string;
  ruleVersion: string;
  ruleHash: string;
  ruleStatus: string;
  currentRuleBundleId: null | string;
  sceneDisabled: boolean;
  emergencyDisabled: boolean;
  latestReviewId: null | string;
  latestDecision: null | PlatformRuleReview['decision'];
  reviewCurrent: boolean;
  officialReferenceLinked: boolean;
  offlineRunLinked: boolean;
  controlledDraftReceiptLinked: boolean;
  controlledSubmissionReceiptLinked: boolean;
  controlledHandoffReceiptLinked: boolean;
  localAdapterDeclared: boolean;
  localAdapterVersion: null | number;
  localMissingCapabilities: string[];
  unverifiedScopes: string[];
  materialOpinionCounts: PlatformIntegrationOpinionCount[];
}

/** 草稿进入审核中的不可变转移事件；不表示正式验证或平台可发送。 */
export interface PlatformRuleTransition {
  productionApprovalId?: null | string;
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  sceneVersion: string;
  ruleVersionBefore: string;
  ruleVersionAfter: string;
  beforeStatus: 'draft';
  afterStatus: 'inReview';
  reviewId: string;
  operatorUserId: string;
  createTime: string;
}

/** 审核中原 CAS 的只读证据索引，不是正式批准或生效门禁。 */
export interface PlatformRuleReviewDossier {
  transition: PlatformRuleTransition;
  currentRuleStatus: null | string;
  currentRuleVersion: null | string;
  currentSceneVersion: null | string;
  sourceReviewLinked: boolean;
  currentSnapshotMatches: boolean;
  originalMaterialOpinions: PlatformIntegrationOpinionCount[];
}

/** 独立验证的有限期决议；validated 仍不授予灰度或普通发送。 */
export interface PlatformRuleVerification {
  id: string;
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  sourceRuleVersion: string;
  sceneVersion: string;
  transitionId: string;
  reviewId: string;
  officialEvidenceId: string;
  assessmentIds: Record<string, string>;
  platformAccountId: string;
  applicationHash: string;
  adapterKey: string;
  adapterVersion: number;
  providerStatusReceiptId: null | string;
  verifiedAtUtc: string;
  validUntilUtc: string;
  scopeNote: string;
  reason: string;
  verifierUserId: string;
  createTime: string;
}

/** 规则指针切换回执，不表示目录或场景已经开放普通投递。 */
export interface PlatformRuleGovernanceResult {
  action: 'activate' | 'rollback';
  transition: Omit<PlatformRuleTransition, 'afterStatus' | 'beforeStatus'> & {
    afterStatus: 'active';
    beforeStatus: 'canary' | 'retired' | 'validated';
  };
  scene: SocialPlatformScene;
}

/** 激活或回滚都绑定原签署范围和场景/规则 CAS。 */
export interface PlatformRuleGovernancePayload {
  sceneKey: string;
  verificationId: string;
  expectedSceneVersion: string;
  requestId: string;
  reason: string;
  productionApprovalId?: string;
}

/** 独立人工批准扩大开放范围，不是供应商或整个执行集群自动认证。 */
export interface PlatformProductionApproval {
  id: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  ruleVersion: string;
  sceneVersion: string;
  verificationId: string;
  adapterVersion: number;
  artifactId: string;
  artifactHash: string;
  artifactUploaderId: string;
  accountCoverageNote: string;
  workerDeploymentNote: string;
  validUntilUtc: string;
  requestId: string;
  reason: string;
  approverUserId: string;
  createTime: string;
}

/** 批准绑定原 CAS、单账号验证及另一管理员提交的私有原件。 */
export interface PlatformProductionApprovePayload {
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  verificationId: string;
  artifactId: string;
  artifactHash: string;
  artifactUploaderId: string;
  accountCoverageNote: string;
  workerDeploymentNote: string;
  approveAllCompatibleAuthorizedAccounts: boolean;
  validUntilUtc: string;
  requestId: string;
  reason: string;
}

/** 审阅扩大账号范围和整个执行集群原件后追加上线批准，不切换规则。 */
export function approvePlatformProduction(payload: PlatformProductionApprovePayload) {
  return requestClient.post<PlatformProductionApproval>(
    '/account/admin/socialPlatform/approveProduction', payload,
  );
}

/** 读取明确 Workspace 下的正式批准，包含原证据和使用截止。 */
export function getPlatformProductionApproval(workspaceId: string, approvalId: string) {
  return requestClient.get<PlatformProductionApproval>(
    '/account/admin/socialPlatform/productionApproval', { params: { workspaceId, approvalId } },
  );
}

/** 原批准人只读恢复永久 UUID 对应的结果，不自动重做批准。 */
export function getPlatformProductionApprovalByRequest(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformProductionApproval>(
    '/account/admin/socialPlatform/productionApprovalByRequest', { params: { workspaceId, requestId } },
  );
}

/** 正式目录开关；开放引用同平台当前 active 规则的批准，关闭保留历史。 */
export function controlProductionSocialPlatform(payload: {
  platformKey: string;
  expectedVersion: string;
  enabled: boolean;
  sceneKey: string;
  productionApprovalId?: string;
  reason: string;
}) {
  return requestClient.post<SocialPlatform>(
    '/account/admin/socialPlatform/controlProductionPlatform', payload,
  );
}

/** 复核原规则激活事件与正式批准后开放场景，不自动发送或授权账号。 */
export function openProductionSocialPlatformScene(payload: {
  sceneKey: string;
  expectedSceneVersion: string;
  expectedRuleBundleId: string;
  expectedRuleHash: string;
  productionApprovalId: string;
  reason: string;
}) {
  return requestClient.post<SocialPlatformScene>(
    '/account/admin/socialPlatform/openProductionScene', payload,
  );
}

/** 服务端逐份复核所选材料、原 CAS 和独立身份。 */
export interface PlatformRuleVerificationPayload {
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  transitionId: string;
  officialEvidenceId: string;
  assessmentIds: Record<string, string>;
  providerStatusReceiptId: null | string;
  validUntilUtc: string;
  scopeNote: string;
  reason: string;
}

/** 单一 Workspace/账号灰度事实；有效期或账号版本变化仍可随时使其不可用。 */
export interface PlatformRuleCanary {
  id: string;
  sceneKey: string;
  workspaceId: string;
  platformAccountId: string;
  ruleBundleId: string;
  ruleHash: string;
  verificationId: string;
  testGrantId: string;
  applicationHash: string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: string;
  adapterVersion: number;
  validUntilUtc: string;
  sceneVersion: string;
  status: 'active' | 'revoked';
  requestId: string;
  reason: string;
  approverUserId: string;
}

/** 灰度批准仅接受原验证账号，服务端重查所有身份和版本。 */
export interface PlatformRuleCanaryApprovePayload {
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  verificationId: string;
  platformAccountId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  requestId: string;
  reason: string;
}

/** CAS 撤销当前受众，不删除历史平台回执。 */
export interface PlatformRuleCanaryRevokePayload {
  sceneKey: string;
  canaryId: string;
  expectedSceneVersion: string;
  reason: string;
}

/** 规则原 CAS 与独立建议绑定；服务端仍须重新检查所有证据和权限。 */
export interface PlatformRuleReviewSubmissionPayload {
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  reviewId: string;
  reason: string;
}

/** 服务端复核每个引用与同版本 CAS；推荐不变更规则状态。 */
export interface PlatformRuleReviewPayload {
  requestId: string;
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedSceneVersion: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
  decision: PlatformRuleReview['decision'];
  offlineRunId: null | string;
  controlledReceiptRunId: null | string;
  evidenceIds: string[];
  assessment: null | PlatformRuleReviewAssessment;
  reason: string;
}

/** 资料查询可供管理员检查；导出只取明确选中记录的公开引用，不导出这些说明。 */
export interface PlatformEvidence {
  id: string;
  sceneKey: string;
  ruleBundleId: null | string;
  ruleHash: null | string;
  sourceType: PlatformEvidenceType;
  sourceReference: string;
  observedAt: string;
  reviewDueAt: null | string;
  summary: string;
  conflicts: string;
}

export interface SocialPlatformPage<T> {
  records: T[];
  totalCount: number;
}

export interface SocialPlatformPageQuery {
  /** 从 1 开始的数据库页码。 */
  page: number;
  pageSize: number;
}

/** 开关只携带查看时原值；新平台必须 disabled 且三个开关均为 false。 */
export interface SocialPlatformSavePayload {
  platformKey: string;
  name: string;
  status: 'active' | 'disabled';
  allowAddAccount: boolean;
  allowPrepare: boolean;
  allowSubmit: boolean;
  expectedVersion: null | string;
  /** 可省略；服务端记录资料维护操作。 */
  reason?: string;
  /** 省略或 null 保留已有排序。 */
  sortOrder?: null | number;
  officialSite?: null | string;
  documentationUrl?: null | string;
  serviceRegion?: null | string;
  description?: null | string;
  logoUrl?: null | string;
  disabledReason?: null | string;
  /** 新增平台接入策略；编辑平台时不发送。 */
  integrationStrategy?: 'newChannel' | 'recordOnly' | 'reuseAdapter';
  /** 需要接入维护权限；不传表示保留已有连接定义。 */
  connectionConfig?: PlatformConnectionConfig;
}

/** 内容配置独立保存，不携带名称、Logo、连接定义或运行开关。 */
export interface SocialPlatformContentSavePayload {
  platformKey: string;
  expectedVersion: string;
  reason?: string;
  declaredContentTypes: CreationContentType[];
  contentDefaults: AccountContentDefaults;
}

/** 连接定义独立保存，普通资料编辑不提交这个区域。 */
export interface SocialPlatformConnectionSavePayload {
  platformKey: string;
  expectedVersion: string;
  reason?: string;
  connectionConfig: PlatformConnectionConfig;
}

/** 独立更新平台目录阶段和三个运行开关。 */
export interface PlatformCapabilityControlPayload {
  platformKey: string;
  expectedVersion: string;
  catalogStage: 'connectable' | 'deliverable' | 'preparing' | 'recordable';
  allowAddAccount: boolean;
  allowPrepare: boolean;
  allowSubmit: boolean;
  disabledReason?: null | string;
  reason: string;
}

export interface SocialPlatformSceneSavePayload {
  platformKey: string;
  sceneKey: string;
  name: string;
  contentType: CreationContentType;
  presentationSubtype: null | string;
  deliveryMode: PlatformDeliveryMode;
  deliveryAction: PlatformDeliveryAction;
  expectedVersion: null | string;
  reason: string;
}

/** 紧急停用只能从已读取场景单向关闭；恢复须走独立治理。 */
export interface PlatformSceneEmergencyDisablePayload {
  sceneKey: string;
  expectedVersion: string;
  reason: string;
}

/** 新建规则须携带场景 CAS，更新已有草稿须携带其自身 CAS。 */
export type PlatformRuleSavePayload = {
  reason: string;
  sceneKey: string;
  spec: PlatformRuleSpec;
} & (
  | {
      expectedSceneVersion: null;
      expectedVersion: string;
      ruleBundleId: string;
    }
  | {
      expectedSceneVersion: string;
      expectedVersion: null;
      ruleBundleId: null;
    }
);

/** 查阅证据只能绑定查看过的版本，不能把旧结论记给最新修改的规则。 */
export type PlatformEvidenceSavePayload = {
  conflicts: null | string;
  expectedSceneVersion: string;
  observedAt: string;
  reviewDueAt?: null | string;
  reason: string;
  sceneKey: string;
  sourceReference: string;
  sourceType: PlatformEvidenceType;
  summary: string;
} & (
  | {
      expectedRuleHash: null;
      expectedRuleVersion: null;
      ruleBundleId: null;
    }
  | {
      expectedRuleHash: string;
      expectedRuleVersion: string;
      ruleBundleId: string;
    }
);

/** 元数据保存不能代替生效、停用或解除停用动作。 */
export const PLATFORM_CONTROL_ACTION_REQUIRED = 13_034;

/**
 * 分页读取全局平台目录，不根据目录开关判断租户可发送能力。
 * @param query 关键字和页码，每页最多 100 条。
 * @param signal 只读取消信号。
 * @returns 无账号或秘密的目录页，不写库。
 */
export function listSocialPlatforms(
  query: SocialPlatformPageQuery & {
    query?: string;
    status?: string;
    catalogStage?: 'connectable' | 'deliverable' | 'preparing' | 'recordable';
    contentType?: CreationContentType;
    deliveryMode?: PlatformDeliveryMode;
    verificationStatus?: 'unverified' | 'verified';
  },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<SocialPlatform>>(
    '/account/admin/socialPlatform/page',
    { params: query, signal },
  );
}

/** 分页查询平台接入应用；平台 Secret 只能通过凭据维护链路管理。 */
export function listPlatformApplications(
  query: SocialPlatformPageQuery & { platformKey?: string; query?: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformApplication>>(
    '/account/admin/socialPlatform/applicationPage',
    { params: query, signal },
  );
}

/** 保存平台接入应用配置，不接受明文密钥字段。 */
export function savePlatformApplication(
  payload: PlatformApplicationSavePayload,
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformApplication>(
    '/account/admin/socialPlatform/saveApplication',
    payload,
    { signal },
  );
}

/** 读取平台应用分层诊断；只读配置和最近运行事实，不主动探测第三方平台。 */
export function listPlatformApplicationHealth(
  query: SocialPlatformPageQuery & { platformKey?: string; query?: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformApplicationHealth>>(
    '/publish/admin/platform/application-health',
    { params: query, signal },
  );
}

/** 手动探测单个接入应用；只影响短期诊断缓存，不修改账号授权或发布状态。 */
export function probePlatformApplicationHealth(
  applicationId: string,
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformApplicationHealth>(
    '/publish/admin/platform/application-health/probe',
    undefined,
    { params: { applicationId }, signal },
  );
}

/** 分页查询场景可用的动态字典快照。 */
export function listPlatformDictionaries(
  query: SocialPlatformPageQuery & {
    platformKey: string;
    sceneKey?: string;
    dictionaryKey?: string;
  },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformDictionarySnapshot>>(
    '/account/admin/socialPlatform/dictionaryPage',
    { params: query, signal },
  );
}

/** 追加一个动态字典快照，不覆盖历史版本。 */
export function savePlatformDictionary(
  payload: PlatformDictionarySavePayload,
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformDictionarySnapshot>(
    '/account/admin/socialPlatform/saveDictionary',
    payload,
    { signal },
  );
}

/** 通过已部署 Provider 刷新字典；requestId 用于恢复同一次请求。 */
export function refreshPlatformDictionary(
  payload: {
    platformKey: string;
    sceneKey?: null | string;
    dictionaryKey: string;
    requestId: string;
  },
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformDictionaryRefreshRun>(
    '/account/admin/socialPlatform/refreshDictionary',
    payload,
    { signal },
  );
}

/** 按原 requestId 恢复刷新结果，不重复调用 Provider。 */
export function getPlatformDictionaryRefreshRun(
  requestId: string,
  signal?: AbortSignal,
) {
  return requestClient.get<PlatformDictionaryRefreshRun>(
    '/account/admin/socialPlatform/dictionaryRefreshRunByRequest',
    { params: { requestId }, signal },
  );
}

/** 分页查看指定平台的字典刷新记录。 */
export function listPlatformDictionaryRefreshRuns(
  query: SocialPlatformPageQuery & {
    platformKey: string;
    sceneKey?: string;
    dictionaryKey?: string;
  },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformDictionaryRefreshRun>>(
    '/account/admin/socialPlatform/dictionaryRefreshRunPage',
    { params: query, signal },
  );
}

/** 分页查询场景媒体策略。 */
export function listPlatformMediaPolicies(
  query: SocialPlatformPageQuery & { sceneKey: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformMediaPolicy>>(
    '/account/admin/socialPlatform/mediaPolicyPage',
    { params: query, signal },
  );
}

/** 新增或 CAS 更新场景媒体策略。 */
export function savePlatformMediaPolicy(
  payload: PlatformMediaPolicySavePayload,
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformMediaPolicy>(
    '/account/admin/socialPlatform/saveMediaPolicy',
    payload,
    { signal },
  );
}

/** 分页查询场景样式模板版本。 */
export function listPlatformStyleTemplates(
  query: SocialPlatformPageQuery & { sceneKey: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformStyleTemplate>>(
    '/account/admin/socialPlatform/styleTemplatePage',
    { params: query, signal },
  );
}

/** 新增或 CAS 更新场景样式模板。 */
export function savePlatformStyleTemplate(
  payload: PlatformStyleTemplateSavePayload,
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformStyleTemplate>(
    '/account/admin/socialPlatform/saveStyleTemplate',
    payload,
    { signal },
  );
}

/**
 * 读取明确平台的当前元数据和 CAS。
 * @param platformKey 真实平台稳定键。
 * @param signal 只读取消信号。
 * @returns 当前目录快照，不改变开关。
 */
export function getSocialPlatform(platformKey: string, signal?: AbortSignal) {
  return requestClient.get<SocialPlatform>(
    '/account/admin/socialPlatform/detail',
    { params: { platformKey }, signal },
  );
}

/**
 * 读取平台已登记场景，不构造形式/通道的笛卡尔积。
 * @param query 明确平台及页码，每页最多 100 条。
 * @param signal 只读取消信号。
 * @returns 当前场景页，不创建或激活规则。
 */
export function listSocialPlatformScenes(
  query: SocialPlatformPageQuery & { platformKey: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<SocialPlatformScene>>(
    '/account/admin/socialPlatform/scenePage',
    { params: query, signal },
  );
}

/**
 * 读取当前场景身份及 CAS，用于明确导出范围。
 * @param sceneKey 稳定场景键。
 * @param signal 只读取消信号。
 * @returns 当前快照，不改变 active 指针。
 */
export function getSocialPlatformScene(sceneKey: string, signal?: AbortSignal) {
  return requestClient.get<SocialPlatformScene>(
    '/account/admin/socialPlatform/sceneDetail',
    { params: { sceneKey }, signal },
  );
}

/**
 * 分页读取明确场景版本，不能以“最新”替代用户查看过的具体版本。
 * @param query 场景及页码，每页最多 50 条。
 * @param signal 只读取消信号。
 * @returns 校验过的版本快照，不写库。
 */
export function listSocialPlatformRules(
  query: SocialPlatformPageQuery & { sceneKey: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformRule>>(
    '/account/admin/socialPlatform/versionPage',
    { params: query, signal },
  );
}

/**
 * 分页查询场景资料，资料记录不代表联调或上线成功。
 * @param query 场景及页码，每页最多 50 条。
 * @param signal 只读取消信号。
 * @returns 已登记资料，不自动抓取其地址。
 */
export function listSocialPlatformEvidence(
  query: SocialPlatformPageQuery & { sceneKey: string },
  signal?: AbortSignal,
) {
  return requestClient.get<SocialPlatformPage<PlatformEvidence>>(
    '/account/admin/socialPlatform/evidencePage',
    { params: query, signal },
  );
}

/**
 * 保存平台名称或创建停用平台，须有读取及配置编辑权限。
 * @param payload 名称、原开关、CAS 和原因；不能从本接口改变已有开关。
 * @returns 保存后的目录；会写库并审计，不提供上线或发送能力。
 */
export function saveSocialPlatform(payload: SocialPlatformSavePayload) {
  return requestClient.post<SocialPlatform>(
    '/account/admin/socialPlatform/savePlatform',
    payload,
  );
}

/** 保存平台登记类型和创作软建议；不会激活场景或提高投递权限。 */
export function saveSocialPlatformContent(payload: SocialPlatformContentSavePayload) {
  return requestClient.post<SocialPlatform>(
    '/account/admin/socialPlatform/saveContent',
    payload,
  );
}

/** 保存连接方法定义，不保存用户凭据或修改运行开关。 */
export function saveSocialPlatformConnectionConfig(payload: SocialPlatformConnectionSavePayload) {
  return requestClient.post<SocialPlatform>(
    '/account/admin/socialPlatform/saveConnectionConfig',
    payload,
  );
}

/** 真实已注册账号连接器；与发布适配器目录分别读取，不调用第三方。 */
export interface AccountConnectionStrategy {
  key: string;
  displayName: string;
  platformKeys: string[];
  identityMode: string;
  protocolKey: string;
  minProtocolContractVersion: number;
  maxProtocolContractVersion: number;
  supportsManualSecret: boolean;
  supportedOperations: string[];
}

export function listAccountConnectionStrategies(signal?: AbortSignal) {
  return requestClient.get<AccountConnectionStrategy[]>(
    '/account/admin/socialPlatform/connectionStrategies',
    { signal },
  );
}

/**
 * 独立更新平台目录阶段和能力开关；不改变规则版本或历史发布事实。
 * @param payload 当前平台 CAS、阶段、开关和变更原因。
 * @returns 更新后的平台目录快照。
 */
export function controlSocialPlatformCapabilities(
  payload: PlatformCapabilityControlPayload,
) {
  return requestClient.post<SocialPlatform>(
    '/account/admin/socialPlatform/controlCapabilities',
    payload,
  );
}

/**
 * 保存已有场景名称或创建没有生效规则的停用场景。
 * @param payload 固定身份、CAS 和变更原因，创建后不能改换身份。
 * @returns 保存后的场景；会写库并审计，不激活场景或规则。
 */
export function saveSocialPlatformScene(
  payload: SocialPlatformSceneSavePayload,
) {
  return requestClient.post<SocialPlatformScene>(
    '/account/admin/socialPlatform/saveScene',
    payload,
  );
}

/**
 * 按明确场景 CAS 紧急停用，禁止借普通保存接口恢复或修改生效规则。
 * @param payload 当前场景版本与原因，最多 500 字符。
 * @returns 停用后的场景快照；会写库和审计，已提交结果查询不受影响。
 */
export function emergencyDisableSocialPlatformScene(
  payload: PlatformSceneEmergencyDisablePayload,
) {
  return requestClient.post<SocialPlatformScene>(
    '/account/admin/socialPlatform/emergencyDisableScene',
    payload,
  );
}

/**
 * 按场景 CAS 追加规则草稿，或按草稿 CAS 修改已有草稿。
 * @param payload 已查看的明确版本与规格及变更原因。
 * @returns 保存后的草稿；会写库并审计，不进入已验证或 active。
 */
export function saveSocialPlatformRuleDraft(payload: PlatformRuleSavePayload) {
  return requestClient.post<PlatformRule>(
    '/account/admin/socialPlatform/saveDraft',
    payload,
  );
}

/**
 * 对已读规则的合成字段样例和当前实例的代码声明执行无副作用检查。
 * @param payload 场景/规则 CAS 与两种预期样例，不包含私人内容。
 * @returns 脱敏逐例结果；不提升规则状态或证明真实平台可用。
 */
export function checkSocialPlatformRuleOffline(
  payload: PlatformRuleOfflineCheckPayload,
) {
  return requestClient.post<PlatformRuleOfflineCheck>(
    '/account/admin/socialPlatform/checkOffline',
    payload,
  );
}

/**
 * 重算合成样例并登记脱敏记录，原请求 UUID 在当前管理员范围内永久唯一。
 * @param payload 原请求键与固定场景、规则 CAS、样例；不要包含真实账号资料。
 * @returns 可恢复的服务端记录；会写库和审计，不改变规则状态。
 */
export function recordSocialPlatformRuleOffline(payload: {
  check: PlatformRuleOfflineCheckPayload;
  requestId: string;
}) {
  return requestClient.post<PlatformRuleOfflineRun>(
    '/account/admin/socialPlatform/recordOfflineRun',
    payload,
  );
}

/**
 * 按当前管理员原请求键只读恢复，不重做检查或提交。
 * @param requestId 写入前保存的小写 UUID。
 * @returns 已持久化的脱敏检查记录；未找到按服务端错误处理。
 */
export function getSocialPlatformRuleOfflineRun(requestId: string) {
  return requestClient.get<PlatformRuleOfflineRun>(
    '/account/admin/socialPlatform/offlineRunByRequest',
    { params: { requestId } },
  );
}

/**
 * 分页读取明确场景与规则版本的离线记录，不含样例字段原文。
 * @param query 场景、规则 ID 及物理分页，每页最多 50 条。
 * @returns 历史记录页；不重做检查，也不推断当前规则可上线。
 */
export function listSocialPlatformRuleOfflineRuns(
  query: SocialPlatformPageQuery & { ruleBundleId: string; sceneKey: string },
) {
  return requestClient.get<SocialPlatformPage<PlatformRuleOfflineRun>>(
    '/account/admin/socialPlatform/offlineRunPage',
    { params: query },
  );
}

/**
 * 将 publish Owner 已核对的草稿回执追加为观察；不触发平台发送，也不使规则通过验证。
 * @param payload 当前场景/规则 CAS、指定空间及正式 Attempt 和原请求 UUID。
 * @returns 追加式脱敏观察，超时后必须按原请求键核对。
 */
export function recordPlatformDeliveryObservation(
  payload: PlatformDeliveryObservationPayload,
) {
  return requestClient.post<PlatformDeliveryObservation>(
    '/account/admin/socialPlatform/recordDeliveryObservation',
    payload,
  );
}

/**
 * 只读恢复当前管理员在明确 Workspace 登记的观察，仍校验空间发布读取权限。
 * @param workspaceId 原始空间，不能从当前激活空间隐式推断。
 * @param requestId 原始 UUID，不会重新登记或重做平台动作。
 * @returns 已保存的脱敏观察。
 */
export function getPlatformDeliveryObservation(
  workspaceId: string,
  requestId: string,
) {
  return requestClient.get<PlatformDeliveryObservation>(
    '/account/admin/socialPlatform/deliveryObservationByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 只读取一个 Workspace、场景和规则版本的观察历史，数据库物理分页。
 * @param query 明确的权限空间和版本；每页最多 50 条。
 * @returns 不含其他空间或离线检查记录的脱敏页。
 */
export function listPlatformDeliveryObservations(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformDeliveryObservation>>(
    '/account/admin/socialPlatform/deliveryObservationPage',
    { params: query },
  );
}

/**
 * 分页读取一个 Workspace 的受控草稿回执登记；不读取平台原文或重新发稿。
 * @param query 明确空间、场景、规则和物理分页。
 * @returns 脱敏回执关联，不能推断规则已验证。
 */
export function listPlatformControlledDraftReceipts(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformControlledDraftReceipt>>(
    '/account/admin/socialPlatform/controlledDraftReceiptPage',
    { params: query },
  );
}

/** 分页读取受控投稿受理回执，只供投稿场景独立评审。 */
export function listPlatformControlledSubmissionReceipts(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformControlledSubmissionReceipt>>(
    '/account/admin/socialPlatform/controlledSubmissionReceiptPage',
    { params: query },
  );
}

/** 只返回对应账号已报告交接的记录。 */
export function listPlatformControlledHandoffReceipts(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformControlledReviewReceipt>>(
    '/account/admin/socialPlatform/controlledHandoffReceiptPage',
    { params: query },
  );
}

/**
 * 追加经 publish Owner 核对的受控异常内部观察；无平台请求或规则状态变化。
 * @param payload 原请求键、明确 Workspace/Attempt 与当前场景规则 CAS。
 * @returns 可按原请求键恢复的脱敏事实，超时不得换键重新登记。
 */
export function recordPlatformControlledAttemptOutcome(
  payload: PlatformControlledAttemptOutcomePayload,
) {
  return requestClient.post<PlatformControlledAttemptOutcomeRecord>(
    '/account/admin/socialPlatform/recordControlledAttemptOutcome',
    payload,
  );
}

/**
 * 只读恢复本管理员原请求的受控异常观察，不重新提交。
 * @param workspaceId 原测试 Workspace。
 * @param requestId 事先保存在路由中的请求 UUID。
 * @returns 脱敏历史记录。
 */
export function getPlatformControlledAttemptOutcome(
  workspaceId: string,
  requestId: string,
) {
  return requestClient.get<PlatformControlledAttemptOutcomeRecord>(
    '/account/admin/socialPlatform/controlledAttemptOutcomeByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 物理分页读取明确空间、场景和规则的受控异常观察。
 * @param query Workspace、场景、规则版本和分页。
 * @returns 与草稿成功观察隔离的异常历史。
 */
export function listPlatformControlledAttemptOutcomes(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformControlledAttemptOutcomeRecord>>(
    '/account/admin/socialPlatform/controlledAttemptOutcomePage',
    { params: query },
  );
}

/**
 * 上传小体量私有联调原件；不公开 URL，不修改规则或平台回执。
 * @param workspaceId 受控测试空间。
 * @param requestId 原上传请求 UUID。
 * @param file PNG/JPEG/PDF，最多 5 MiB。
 * @returns 后端计算的原件摘要及 ID。
 */
export function uploadPlatformEvidenceArtifact(
  workspaceId: string,
  requestId: string,
  file: File,
) {
  const data = new FormData();
  data.append('workspaceId', workspaceId);
  data.append('requestId', requestId);
  data.append('file', file);
  return requestClient.post<PlatformEvidenceArtifact>(
    '/account/admin/socialPlatform/uploadEvidenceArtifact',
    data,
  );
}

/**
 * 原上传者只读恢复元数据；响应不明时不得换请求键盲目重传。
 * @param workspaceId 原测试空间。
 * @param requestId 原上传 UUID。
 * @returns 不含对象 Key 的原件索引。
 */
export function getPlatformEvidenceArtifact(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformEvidenceArtifact>(
    '/account/admin/socialPlatform/evidenceArtifactByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 独立评审人或原上传者有权限时读回原件，服务端先复核 SHA-256。
 * @param workspaceId 测试空间。
 * @param artifactId 私有原件 ID。
 * @returns 作为附件保存的二进制内容。
 */
export function downloadPlatformEvidenceArtifact(workspaceId: string, artifactId: string) {
  return requestClient.get<Blob>(
    '/account/admin/socialPlatform/downloadEvidenceArtifact',
    {
      params: { workspaceId, artifactId },
      responseReturn: 'body',
      responseType: 'blob',
    },
  );
}

/**
 * 绑定内部受控观察与已上传原件，追加人工材料声明。
 * @param payload 原请求、规则 CAS、观察及原件信息。
 * @returns 待独立核验的材料记录，不授予发布资格。
 */
export function submitPlatformIntegrationEvidence(payload: PlatformIntegrationSubmissionPayload) {
  return requestClient.post<PlatformIntegrationSubmission>(
    '/account/admin/socialPlatform/submitIntegrationEvidence',
    payload,
  );
}

/**
 * 原提交人按原请求键只读恢复材料声明。
 * @param workspaceId 测试空间。
 * @param requestId 原请求 UUID。
 * @returns 已提交的材料索引。
 */
export function getPlatformIntegrationSubmission(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformIntegrationSubmission>(
    '/account/admin/socialPlatform/integrationSubmissionByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 按明确 Workspace、场景、规则物理分页读取材料。
 * @param query 指定范围及页码。
 * @returns 脱敏材料历史。
 */
export function listPlatformIntegrationSubmissions(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformIntegrationSubmission>>(
    '/account/admin/socialPlatform/integrationSubmissionPage',
    { params: query },
  );
}

/**
 * 独立评审人核对原件完整性与材料范围后追加意见；不批准规则。
 * @param payload 原请求、材料 ID、规则 CAS 与人工意见。
 * @returns 追加式意见。
 */
export function assessPlatformIntegrationEvidence(payload: PlatformIntegrationAssessmentPayload) {
  return requestClient.post<PlatformIntegrationAssessment>(
    '/account/admin/socialPlatform/assessIntegrationEvidence',
    payload,
  );
}

/**
 * 原评审人按原请求键恢复意见。
 * @param workspaceId 测试空间。
 * @param requestId 原请求 UUID。
 * @returns 已保存意见，不重新评审。
 */
export function getPlatformIntegrationAssessment(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformIntegrationAssessment>(
    '/account/admin/socialPlatform/integrationAssessmentByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 物理分页查看一个规则版本下的材料核对意见。
 * @param query 明确空间、场景、规则及页码。
 * @returns 脱敏意见历史。
 */
export function listPlatformIntegrationAssessments(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformIntegrationAssessment>>(
    '/account/admin/socialPlatform/integrationAssessmentPage',
    { params: query },
  );
}

/**
 * 追加独立评审意见；不改变规则状态、生效指针或发送能力。
 * @param payload 原请求键、规则 CAS、依据与人工核验声明。
 * @returns 已持久化的评审意见。
 */
export function recordPlatformRuleReview(payload: PlatformRuleReviewPayload) {
  return requestClient.post<PlatformRuleReview>(
    '/account/admin/socialPlatform/recordReview',
    payload,
  );
}

/**
 * 原评审人按请求键恢复已登记意见，结果不明时不可用新键重试。
 * @param workspaceId 原请求 Workspace。
 * @param requestId 原请求 UUID。
 * @returns 已持久化的原评审意见。
 */
export function getPlatformRuleReview(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformRuleReview>(
    '/account/admin/socialPlatform/reviewByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 分页读取明确 Workspace/场景/规则的评审历史，不推断当前版本资格。
 * @param query 明确范围和页码。
 * @returns 追加式评审历史。
 */
export function listPlatformRuleReviews(
  query: SocialPlatformPageQuery & {
    workspaceId: string;
    sceneKey: string;
    ruleBundleId: string;
  },
) {
  return requestClient.get<SocialPlatformPage<PlatformRuleReview>>(
    '/account/admin/socialPlatform/reviewPage',
    { params: query },
  );
}

/**
 * 按指定空间、场景和规则读取门禁事实；不会运行测试、激活规则或投递平台。
 * @param workspaceId 显式测试空间，须有发布读取权。
 * @param sceneKey 稳定场景键。
 * @param ruleBundleId 规则版本 ID。
 * @returns 最近评审与本 API 实例声明的复核快照。
 */
export function getPlatformRuleGateSnapshot(
  workspaceId: string,
  sceneKey: string,
  ruleBundleId: string,
) {
  return requestClient.get<PlatformRuleGateSnapshot>(
    '/account/admin/socialPlatform/ruleGateSnapshot',
    { params: { workspaceId, sceneKey, ruleBundleId } },
  );
}

/**
 * 把独立评审支持的规则草稿提交审核中；原键持久保存后才调用。
 * @param payload 明确的 Workspace/规则 CAS、评审 ID 和原因。
 * @returns 只含审核中转移事实，不授予平台发送能力。
 */
export function submitPlatformRuleForReview(payload: PlatformRuleReviewSubmissionPayload) {
  return requestClient.post<PlatformRuleTransition>(
    '/account/admin/socialPlatform/submitRuleForReview',
    payload,
  );
}

/**
 * 原发起人只读恢复审核中转移；不得换键重复写入。
 * @param workspaceId 原测试空间。
 * @param requestId 原请求 UUID。
 * @returns 已保存的转移事实。
 */
export function getPlatformRuleTransition(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformRuleTransition>(
    '/account/admin/socialPlatform/ruleTransitionByRequest',
    { params: { workspaceId, requestId } },
  );
}

/** 激活已验证的测试规则；真实平台和生产环境由服务端拒绝。 */
export function activatePlatformRule(payload: PlatformRuleGovernancePayload & {
  ruleBundleId: string;
  expectedRuleVersion: string;
  expectedRuleHash: string;
}) {
  return requestClient.post<PlatformRuleGovernanceResult>(
    '/account/admin/socialPlatform/activateRule', payload,
  );
}

/** 将测试场景回滚至已退役且仍有效的明确历史版本。 */
export function rollbackPlatformRule(payload: PlatformRuleGovernancePayload & {
  targetRuleBundleId: string;
  expectedCurrentRuleBundleId: string;
  expectedTargetRuleVersion: string;
  expectedTargetRuleHash: string;
}) {
  return requestClient.post<PlatformRuleGovernanceResult>(
    '/account/admin/socialPlatform/rollbackRule', payload,
  );
}

/** 原操作者只读回查已提交的激活/回滚请求，不重放指针切换。 */
export function getPlatformRuleGovernanceByRequest(requestId: string) {
  return requestClient.get<PlatformRuleGovernanceResult>(
    '/account/admin/socialPlatform/ruleGovernanceByRequest',
    { params: { requestId } },
  );
}

/** 测试环境独立控制模拟平台目录；生产和真实平台由服务端拒绝。 */
export function controlTestSocialPlatform(payload: {
  platformKey: string;
  expectedVersion: string;
  enabled: boolean;
  reason: string;
}) {
  return requestClient.post<SocialPlatform>(
    '/account/admin/socialPlatform/controlTestPlatform', payload,
  );
}

/** 仅当模拟场景已有当前 active 规则且依赖完整时开放。 */
export function openTestSocialPlatformScene(payload: {
  sceneKey: string;
  expectedSceneVersion: string;
  expectedRuleBundleId: string;
  expectedRuleHash: string;
  reason: string;
}) {
  return requestClient.post<SocialPlatformScene>(
    '/account/admin/socialPlatform/openTestScene', payload,
  );
}

/**
 * 读取进入审核时冻结的原 CAS 材料意见，并对照当前场景/规则。
 * @param workspaceId 原受控 Workspace。
 * @param sceneKey 原场景。
 * @param ruleBundleId 冻结规则 ID。
 * @returns 可追溯索引，不是最终批准或真实联调结论。
 */
export function getPlatformRuleReviewDossier(
  workspaceId: string,
  sceneKey: string,
  ruleBundleId: string,
) {
  return requestClient.get<PlatformRuleReviewDossier>(
    '/account/admin/socialPlatform/ruleReviewDossier',
    { params: { workspaceId, sceneKey, ruleBundleId } },
  );
}

/**
 * 原件读回和独立签署后，记录 inReview 到 validated 的状态转移。
 * @param payload 明确的原转移、原件范围、有效期及版本。
 * @returns 只读验证事实，不能用于普通发送。
 */
export function verifyPlatformRule(payload: PlatformRuleVerificationPayload) {
  return requestClient.post<PlatformRuleVerification>(
    '/account/admin/socialPlatform/verifyRule', payload,
  );
}

/**
 * 原签署人按永久请求键恢复验证结果，不重新签署或延长有效期。
 * @param workspaceId 原受控空间。
 * @param requestId 原请求键。
 * @returns 原验证事实。
 */
export function getPlatformRuleVerification(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformRuleVerification>(
    '/account/admin/socialPlatform/ruleVerificationByRequest',
    { params: { workspaceId, requestId } },
  );
}

/** 独立批准人只读明确验证 ID 的单账号范围。 */
export function getPlatformRuleVerificationById(workspaceId: string, verificationId: string) {
  return requestClient.get<PlatformRuleVerification>(
    '/account/admin/socialPlatform/ruleVerificationById',
    { params: { workspaceId, verificationId } },
  );
}

/** 只读当前场景灰度受众；没有灰度时返回 null。 */
export function getCurrentPlatformRuleCanary(sceneKey: string) {
  return requestClient.get<null | PlatformRuleCanary>(
    '/account/admin/socialPlatform/currentRuleCanary',
    { params: { sceneKey } },
  );
}

/** 由独立批准人配置原签署账号的持久灰度受众。 */
export function approvePlatformRuleCanary(payload: PlatformRuleCanaryApprovePayload) {
  return requestClient.post<PlatformRuleCanary>(
    '/account/admin/socialPlatform/approveRuleCanary', payload,
  );
}

/** CAS 撤销灰度范围；已提交结果仍需核对。 */
export function revokePlatformRuleCanary(payload: PlatformRuleCanaryRevokePayload) {
  return requestClient.post<PlatformRuleCanary>(
    '/account/admin/socialPlatform/revokeRuleCanary', payload,
  );
}

/** 原批准人按原请求键恢复结果，不重新批准或续期。 */
export function getPlatformRuleCanaryByRequest(workspaceId: string, requestId: string) {
  return requestClient.get<PlatformRuleCanary>(
    '/account/admin/socialPlatform/ruleCanaryByRequest',
    { params: { workspaceId, requestId } },
  );
}

/**
 * 只检查受限规格结构，不要求伪造场景版本或写入原因。
 * @param spec 完整规则规格。
 * @param signal 只读取消信号。
 * @returns 结构版本与规范摘要；不写库、不联网或生成验证证据。
 */
export function validateSocialPlatformRule(
  spec: PlatformRuleSpec,
  signal?: AbortSignal,
) {
  return requestClient.post<{ ruleHash: string; schemaVersion: 1 | 2 }>(
    '/account/admin/socialPlatform/validateStructure',
    { spec },
    { signal },
  );
}

/**
 * 追加实际查阅资料，须有读取及独立证据维护权限。
 * @param payload 场景 CAS 及可选规则 CAS/hash、公开引用、实际时间和原因。
 * @returns 已登记资料；会写库并审计，不登记真实联调成功。
 */
export function appendSocialPlatformEvidence(
  payload: PlatformEvidenceSavePayload,
) {
  return requestClient.post<PlatformEvidence>(
    '/account/admin/socialPlatform/saveEvidence',
    payload,
  );
}

export function issuePlatformRuleTestGrant(
  payload: PlatformRuleTestGrantIssuePayload,
) {
  return requestClient.post<PlatformRuleTestGrant>(
    '/account/admin/socialPlatform/issueTestGrant',
    payload,
  );
}

export function getPlatformRuleTestGrantByRequest(
  workspaceId: string,
  requestId: string,
) {
  return requestClient.get<PlatformRuleTestGrant>(
    '/account/admin/socialPlatform/testGrantByRequest',
    { params: { workspaceId, requestId } },
  );
}

export function listPlatformRuleTestGrants(query: {
  workspaceId: string;
  sceneKey: string;
  ruleBundleId: string;
  page?: number;
  pageSize?: number;
}) {
  return requestClient.get<{ records: PlatformRuleTestGrant[]; totalCount: number }>(
    '/account/admin/socialPlatform/testGrantPage',
    { params: { ...query, page: query.page ?? 1, pageSize: query.pageSize ?? 20 } },
  );
}

export function revokePlatformRuleTestGrant(
  payload: PlatformRuleTestGrantRevokePayload,
) {
  return requestClient.post<PlatformRuleTestGrant>(
    '/account/admin/socialPlatform/revokeTestGrant',
    payload,
  );
}

/** 平台级无凭据网络检测，结果不代表用户授权或发布成功。 */
export interface PlatformConnectivityResult {
  platformKey: string;
  status: 'reachable' | 'limited' | 'failed' | 'unsupported';
  endpoint: string | null;
  httpStatus: number | null;
  elapsedMs: number;
  checkedAt: string;
  message: string;
}
/** 发起一次官方 API 入口检测，不读取用户账号凭据。 */
export function probePlatformConnectivity(platformKey: string, signal?: AbortSignal) {
  return requestClient.post<PlatformConnectivityResult>(
    '/account/admin/socialPlatform/probeConnectivity', undefined, { params: { platformKey }, signal },
  );
}

/** 启停平台目录，沿用平台版本检查，不授予发布能力。 */
export function setSocialPlatformEnabled(platformKey: string, expectedVersion: string, enabled: boolean) {
  return requestClient.post<SocialPlatform>('/account/admin/socialPlatform/setEnabled', { platformKey, expectedVersion, enabled });
}
