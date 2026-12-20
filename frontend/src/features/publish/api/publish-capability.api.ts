import { apiGet, apiPostJson } from "@/shared/api/request";
import type { CreationContentType } from "@/entities/content";

/** ready 仅是本次本地检查结论，不是业务动作授权。 */
export type PublishCapabilityStatus = "ready" | "conditional" | "blocked";

/** 缺口码用于判断，message 只用于展示；未知新码仍应保留展示。 */
export interface PublishCapabilityReason {
  code: string;
  message: string;
}

/** 已知阻断与尚待完成的成品、确认等条件分开表达。 */
export interface PublishCapabilityCheck {
  status: PublishCapabilityStatus;
  blockedReasons: PublishCapabilityReason[];
  conditions: PublishCapabilityReason[];
}

/** 当前成员权限与本地配置检查，不保证预算足够、供应商在线或生成成功。 */
export interface ContentCreationCapability {
  contentType: CreationContentType;
  productionImplemented: boolean;
  canCreate: boolean;
  blockedReasons: PublishCapabilityReason[];
}

/** 可变正文版本引用，不包含正文、媒体或不可变成品的承诺。 */
export interface CapabilityContentReference {
  contentItemId: string;
  contentBodyId: string;
  /** 未知历史值原样返回，由服务端拒绝不匹配组合。 */
  contentType: string;
  itemVersion: string | null;
  bodyVersion: string | null;
  versionNo: number | null;
}

/** 当前 API 实例的代码声明，不证明所有执行实例均兼容或可用。 */
export interface PublishAdapterCapability {
  adapterKey: string;
  version: number;
  preparationIntegrated: boolean;
  submissionIntegrated: boolean;
  articleHtmlPreviewSupported: boolean;
  resultQuerySupported: boolean;
  providerIdempotencySupported: boolean;
  revokeSupported: boolean;
}

/** 目录中真实存在的形式、子型、通道、动作组合。 */
export interface PublishSceneCapability {
  sceneKey: string;
  name: string;
  contentType: string;
  presentationSubtype: string | null;
  deliveryMode: "serverApi" | "clientHandoff" | "export";
  deliveryAction: "saveDraft" | "submit" | "handoff" | "export";
  /** draftSaved/accepted/handedOff/exported 均不能理解为已公开。 */
  successMeaning: string;
  disabled: boolean;
  sceneVersion: string | null;
  ruleBundleId: string | null;
  ruleVersionNo: number | null;
  ruleHash: string | null;
  ruleAdapterKey: string | null;
  adapter: PublishAdapterCapability | null;
  mediaPolicies?: PlatformMediaPolicy[];
  canCreate: boolean;
  /** conditional 不是检查通过，此时为 false。 */
  canPrepare: boolean;
  /** 没有已冻结并确认的发布包时为 false，不能作为发送授权。 */
  canSubmit: boolean;
  create: PublishCapabilityCheck;
  prepare: PublishCapabilityCheck;
  submit: PublishCapabilityCheck;
}

/** 当前场景生效的无秘密媒体规则摘要；发布包准备仍是权威硬校验。 */
export interface PlatformMediaPolicy {
  role: string;
  mimeTypesJson: string | null;
  containerTypesJson: string | null;
  codecsJson: string | null;
  minCount: number | null;
  maxCount: number | null;
  maxBytes: number | null;
  minWidthPx: number | null;
  maxWidthPx: number | null;
  minHeightPx: number | null;
  maxHeightPx: number | null;
  minDurationMs: number | null;
  maxDurationMs: number | null;
  minBitrateKbps: number | null;
  maxBitrateKbps: number | null;
  acquisitionMode: string | null;
  processingPolicyJson: string | null;
  rightsPolicyJson: string | null;
}

/** 无缓存的账号能力分页；每次实际写动作仍由服务端重新校验。 */
export interface PublishCapabilityDetail {
  workspaceId: string;
  accountId: string;
  platformKey: string;
  platformVersion: string | null;
  accountVersion: string | null;
  identityVersion: number;
  authVersion: number;
  credentialVersion: string | null;
  /** ISO 8601 UTC 时间。 */
  evaluatedAt: string;
  directoryBlockers: PublishCapabilityReason[];
  content: CapabilityContentReference | null;
  creationForms: ContentCreationCapability[];
  records: PublishSceneCapability[];
  totalCount: number;
}

export interface PublishCapabilityQuery {
  /** 仅配合指定账号和精确场景的受控联调资格。 */
  testGrantId?: string;
  /** 明确空间，不隐式读取激活账号或默认空间。 */
  workspaceId: string;
  accountId: string;
  /** 精确场景过滤；指定时 page 必须是 1。 */
  sceneKey?: string;
  contentBodyId?: string;
  /** 在服务端物理分页前按目标形式过滤，不由来源类型推断。 */
  contentType?: string;
  page?: number;
  /** 默认 20、最多 50 个场景。 */
  size?: number;
}

/** 冻结成品的只读匹配建议；实际能力仍以选择后的重新查询和提交时校验为准。 */
export interface PublishAccountRecommendation {
  accountId: string;
  platformKey: string;
  platformName: string;
  accountName: string | null;
  audienceSummary: string;
  sceneKey: string;
  sceneName: string;
  needsAttention: boolean;
  reasons: string[];
  blockers: string[];
}

/** 本次只读扫描的固定预算和覆盖范围，不代表提交授权。 */
export interface PublishRecommendationScan {
  candidateLimit: number;
  capabilityCheckLimit: number;
  platformLimit: number;
  scenePageSize: number;
  scenePageLimit: number;
  checkedAccounts: number;
  checkedScenes: number;
  candidateTruncated: boolean;
  capabilityTruncated: boolean;
  platformTruncated: boolean;
  sceneTruncated: boolean;
  snapshotChanged: boolean;
  evaluatedAt: string;
}

/** 与后端同版升级，不把原数组当作完整扫描的兼容响应。 */
export interface PublishAccountRecommendationResult {
  records: PublishAccountRecommendation[];
  scan: PublishRecommendationScan;
}

/**
 * 只读查询冻结成品的有界发布账号建议，不自动选择或发送。
 * @param query 明确的工作空间与冻结正文。
 * @returns 每个平台至多一个候选，可能为空；仍可手动检索其他账号。
 */
export function recommendPublishAccounts(query: { workspaceId: string; contentBodyId: string }) {
  return apiGet<PublishAccountRecommendationResult>("/publish/account/recommendations", { query });
}

/** 读取本人对当前精确定稿的有效反馈数，不读取其他成员的偏好。 */
export function getRecommendationFeedbackCount(query: { workspaceId: string; contentBodyId: string }) {
  return apiGet<number>("/publish/account/recommendations/feedback/count", { query });
}

/** 本稿不适合标记只影响本人推荐；账号仍可通过搜索手动选择。 */
export function markRecommendationNotSuitable(payload: {
  workspaceId: string; contentBodyId: string; accountId: string;
}) {
  return apiPostJson<unknown>("/publish/account/recommendations/feedback/mark", payload);
}

/** 清除本人本稿的标记，不修改账号画像或历史发送目标。 */
export function clearRecommendationFeedback(payload: { workspaceId: string; contentBodyId: string }) {
  return apiPostJson<unknown>("/publish/account/recommendations/feedback/clear", payload);
}

/**
 * 分页读取账号的真实平台能力与缺口，不触发生成、授权验证或发送。
 * @param query 明确空间和账号、可选当前正文及场景分页。
 * @param signal 切换空间、账号、正文或分页时取消旧查询；调用方仍须防止旧响应覆盖。
 * @returns request 已解包的能力详情，禁止持久化为授权或执行依据。
 */
export function getPublishCapability(query: PublishCapabilityQuery, signal?: AbortSignal) {
  return apiGet<PublishCapabilityDetail>("/publish/capability/detail", { query, signal });
}
