import { apiGet, apiGetBlob, apiPostJson } from "@/shared/api/request";

/** 新发布计划只引用已冻结的中立正文，所有 bigint 由服务端作为字符串返回。 */
export interface PublishPlan {
  planId: string;
  workspaceId: string;
  requestId: string;
  version: string;
  contentItemId: string;
  contentBodyId: string;
  bodyHash: string;
  distributionIdentity: string;
  status: string;
  targets: PublishPlanTarget[];
}

export interface PublishPlanTarget {
  targetId: string;
  version: string;
  platformKey: string;
  platformName: string;
  accountId: string;
  accountName: string;
  identityVersion: number;
  sceneKey: string;
  sceneVersion: string;
  deliveryMode: string;
  deliveryAction: string;
  testGrantId?: string | null;
  publishPackageId: string | null;
  observedClaim: {
    status: string; ownerTargetId: string | null; accountId: string; claimVersion: string;
    legacyResolutionId?: string | null;
  } | null;
}

export interface PublishPackageVersion {
  executionContractHash?: string | null;
  packageVersionId: string;
  publishPackageId: string;
  planTargetId: string;
  versionNo: number;
  testGrantId?: string | null;
  packageRequestId?: string | null;
  requestHash?: string | null;
  requestType?: "prepare" | "reprepare" | "legacy" | string | null;
  platformKey: string;
  sceneKey: string;
  ruleBundleId: string;
  ruleHash: string;
  adapterKey: string;
  status: string;
  payloadHash: string;
}

export interface PublishPackageRecovery {
  observed: boolean;
  packageRequestId: string;
  requestHash: string | null;
  requestType: string | null;
  expectedTargetVersion: string | null;
  expectedCurrentVersionId: string | null;
  planTargetId: string;
  packageVersionId: string | null;
  packageVersionNo: number | null;
  status: string | null;
  current: boolean;
  retryAllowed: boolean;
  nextAction: string;
  version: PublishPackageVersion | null;
}

export interface PublishArticlePreview {
  executionContractHash?: string | null;
  packageVersionId: string;
  planTargetId: string;
  payloadHash: string;
  status: string;
  platformKey: string;
  accountId: string;
  accountName: string;
  identityBinding: string;
  sceneKey: string;
  deliveryAction: string;
  ruleBundleId: string;
  title: string;
  contentHtml: string;
  digest: string;
  author: string;
  fieldsAccepted: boolean;
  images: Array<{
    role: "cover" | "inlineImages";
    position: number;
    assetId: string;
    checksum: string;
    contentType: "image/jpeg" | "image/png";
    sizeBytes: number;
    width: number;
    height: number;
  }>;
}

/** 冻结图片组平台包，首图由微信场景承担封面；原图片字节另经 material 鉴权读取。 */
export interface PublishGalleryPreview {
  executionContractHash?: string | null;
  packageVersionId: string;
  planTargetId: string;
  payloadHash: string;
  status: string;
  platformKey: string;
  accountId: string;
  accountName: string;
  identityBinding: string;
  sceneKey: string;
  deliveryAction: string;
  ruleBundleId: string;
  title: string;
  content: string;
  fieldsAccepted: boolean;
  images: Array<{
    position: number;
    assetId: string;
    checksum: string;
    contentType: "image/jpeg" | "image/png";
    sizeBytes: number;
    width: number;
    height: number;
  }>;
}

/** 平台中立冻结包审阅；字段仅按文字展示，图片仍需 material 鉴权读取。 */
export interface PublishPackageReview {
  executionContractHash?: string | null;
  packageVersionId: string;
  planTargetId: string;
  payloadHash: string;
  status: string;
  platformKey: string;
  accountId: string;
  accountName: string;
  identityBinding: string;
  sceneKey: string;
  deliveryMode: string;
  deliveryAction: string;
  ruleBundleId: string;
  fieldsAccepted: boolean;
  missingRequiredFields: string[];
  fields: Array<{ key: string; value: string }>;
  editableFields: Array<{ key: string; label: string; maxLength: number; required: boolean; options: string[] }>;
  images: Array<{
    role: string;
    position: number;
    assetId: string;
    checksum: string;
    contentType: string;
    sizeBytes: number;
    width: number;
    height: number;
  }>;
  articleHtmlPreview: { title: string; contentHtml: string } | null;
}

export interface PublishPlanResult {
  planId: string;
  planStatus: string;
  targetCount: number;
  targets: Array<{
    targetId: string;
    platformKey: string;
    platformName: string;
    accountId: string;
    accountName: string;
    sceneKey: string;
    deliveryAction: string;
    successMeaning: string;
    resultStatus: string;
    claimVersion: string | null;
    jobId: string | null;
    jobStatus: string | null;
    attemptId: string | null;
    attemptStep: string | null;
    receiptId: string | null;
    receiptType: string | null;
    providerReceiptId: string | null;
    externalRefId: string | null;
    startedTime: string | null;
    finishedTime: string | null;
  }>;
}

/** 原投递 Worker 登记的不可变材料；预选账号不证明客户端身份。 */
export interface PublishHandoffArtifact {
  artifactId: string;
  artifactHash: string;
  workspaceId: string;
  planId: string;
  planTargetId: string;
  attemptId: string;
  jobId: string;
  packageVersionId: string;
  accountId: string;
  platformKey: string;
  sceneKey: string;
  fields: PublishPackageReview["fields"];
  media: PublishPackageReview["images"];
  providerVerified: false;
}

export interface PublishHandoffQuery {
  workspaceId: string;
  planId: string;
  planTargetId: string;
  attemptId: string;
}

/**
 * 受权读取原尝试的持久材料，不从当前稿重建或创建任务。
 * @param query 原空间、计划、目标与尝试。
 * @param signal 可取消读取，宿主丢弃迟到响应。
 * @returns 原产物指纹及原媒体证据。
 */
export function getPublishHandoffArtifact(query: PublishHandoffQuery, signal?: AbortSignal) {
  return apiGet<PublishHandoffArtifact>("/publish/plan/handoff/detail", { query: { ...query }, signal });
}

/**
 * 下载原产物JSON字节；宿主核原指纹，不在浏览器重新序列化清单。
 * @param query 已审阅的原尝试定位。
 * @param signal 可取消读取。
 * @returns 待校验的原JSON Blob，不创建产物或发送效果。
 */
export function downloadPublishHandoffArtifact(query: PublishHandoffQuery, signal?: AbortSignal) {
  return apiGetBlob("/publish/plan/handoff/download", { query: { ...query }, signal });
}

/** 人工核对只记录操作者结论，不等于供应商验证或内容已公开。 */
export interface PublishReconciliationConfirmation {
  commandId: string;
  publishAttemptId: string;
  status: string;
  outcome: "effectConfirmed" | "noEffectConfirmed";
  evidenceSource: "platformConsole" | "platformSupport" | "otherManual";
  evidenceReference: string;
  note: string;
  expiresAt: string;
}

/**
 * 为单个未知 Attempt 准备核对 Command；不改变平台占用或重复投稿。
 * @param payload 当前 Claim 代次与非秘密人工证据
 * @returns 待本人确认的原始意图摘要
 */
export function preparePublishReconciliation(payload: {
  workspaceId: string;
  publishAttemptId: string;
  expectedClaimVersion: number;
  outcome: PublishReconciliationConfirmation["outcome"];
  evidenceSource: PublishReconciliationConfirmation["evidenceSource"];
  evidenceReference: string;
  note: string;
  idempotencyKey: string;
}) {
  return apiPostJson<PublishReconciliationConfirmation>("/publish/plan/reconciliation/prepare", payload);
}

/**
 * 网络结果未知时按原键只读恢复 Command，未观察到不能换键重新创建。
 * @param query 原操作者空间与幂等键
 * @returns 原意图或未观察到标记
 */
export function recoverPublishReconciliation(query: { workspaceId: string; idempotencyKey: string }) {
  return apiGet<{ observed: boolean; confirmation: PublishReconciliationConfirmation | null }>(
    "/publish/plan/reconciliation/recovery", { query });
}

/**
 * 执行已经由统一 Command 确认的人工结论；仅写回执和占用状态。
 * @param payload 原 Command 引用
 * @returns 目标级核对结果
 */
export function executePublishReconciliation(payload: { workspaceId: string; commandId: string }) {
  return apiPostJson<{ publishAttemptId: string; receiptId: string; claimStatus: string; planStatus: string }>(
    "/publish/plan/reconciliation/execute", payload);
}

/**
 * 创建明确目标的发布计划；requestId 必须先保存，超时不换键重试。
 * @param payload 冻结正文、原摘要及用户看到的身份/场景版本。
 * @returns 服务端计划和目标 CAS，不准备包或调用平台。
 */
export function preparePublishPlan(payload: {
  workspaceId: string;
  requestId: string;
  contentBodyId: string;
  expectedBodyHash: string;
  targets: Array<{
    accountId: string;
    expectedIdentityVersion: number;
    sceneKey: string;
    expectedSceneVersion: string;
    /** 仅后台签发的短期受控联调资格；不代表生产授权。 */
    testGrantId?: string;
  }>;
}) {
  return apiPostJson<PublishPlan>("/publish/plan/prepare", payload);
}

/**
 * 按原请求恢复计划，不创建新的发布意向。
 * @param query 原操作者的空间与永久请求键。
 * @returns observed=false 不能证明旧请求已回滚。
 */
export function recoverPublishPlan(query: { workspaceId: string; requestId: string }) {
  return apiGet<{ observed: boolean; plan: PublishPlan | null }>("/publish/plan/recovery", { query });
}

/**
 * 读取计划当前 CAS 和目标，不触发准备、提交或重试。
 * @param query 计划定位。
 * @returns 只读计划摘要。
 */
export function getPublishPlan(query: { workspaceId: string; planId: string }, signal?: AbortSignal) {
  return apiGet<PublishPlan>("/publish/plan/detail", { query, signal });
}

/**
 * 原操作者明确从 preparing 计划移出一个目标；保留计划请求和已有包历史。
 * @param payload 当前计划与目标 CAS，不能移出最后一个或已有 Claim 的目标。
 * @returns 服务端剩余目标集合；结果未知时只查询原计划，不更换请求键。
 */
export function excludePublishPlanTarget(payload: {
  workspaceId: string;
  planId: string;
  expectedPlanVersion: string;
  targetId: string;
  expectedTargetVersion: string;
}) {
  return apiPostJson<PublishPlan>("/publish/plan/target/exclude", payload);
}

/**
 * 从冻结正文准备一个目标包；媒体清单由服务端核验并生成。
 * @param payload 当前目标 CAS 和受当前规则/投影器约束的补充字段。
 * @returns 新的不可变包版本，不代表平台已接受。
 */
export function preparePublishPackage(payload: {
  workspaceId: string;
  planTargetId: string;
  expectedTargetVersion: string;
  packageRequestId: string;
  requestHash: string;
  payloadJson: string;
}) {
  return apiPostJson<PublishPackageVersion>("/publish/plan/package/prepare", payload);
}

/**
 * 按当前包版本 CAS 重新投影冻结作品并追加新版本，不覆盖旧包或调用平台。
 * @param payload 当前目标 CAS、当前包版本 ID 及受限补充字段。
 * @returns 新版本摘要；结果未知时应查询 current，而不是再发送新请求。
 */
export function repreparePublishPackage(payload: {
  workspaceId: string;
  planTargetId: string;
  expectedTargetVersion: string;
  expectedCurrentVersionId: string;
  packageRequestId: string;
  requestHash: string;
  payloadJson: string;
}) {
  return apiPostJson<PublishPackageVersion>("/publish/plan/package/reprepare", payload);
}

/** 按原发布包准备请求键只读恢复，不重新准备或调用平台。 */
export function recoverPublishPackage(query: {
  workspaceId: string;
  planTargetId: string;
  packageRequestId: string;
  requestHash: string;
  requestType: "prepare" | "reprepare";
  expectedTargetVersion: string;
  expectedCurrentVersionId?: string | null;
}) {
  return apiGet<PublishPackageRecovery>("/publish/plan/package/recovery", { query });
}

/** 旧文章调用名称保持接口兼容；准备动作由目标场景和服务端投影决定。 */
export const prepareArticlePackage = preparePublishPackage;

/**
 * 原计划目标只读恢复已绑定包版本；不会重复生成包。
 * @param query 工作空间和目标 ID。
 * @returns 服务端当前不可变包版本摘要。
 */
export function getCurrentPublishPackage(query: { workspaceId: string; planTargetId: string }) {
  return apiGet<PublishPackageVersion>("/publish/plan/package/current", { query });
}

/**
 * 读取实际冻结包、账号、动作和图片证据。
 * @param query 包版本定位，不能以作品工作稿替代。
 * @returns 最终文章预览数据。
 */
export function previewArticlePackage(query: {
  workspaceId: string;
  planTargetId: string;
  packageVersionId: string;
}) {
  return apiGet<PublishArticlePreview>("/publish/plan/package/article/preview", { query });
}

/**
 * 按目标和包版本读取图集冻结投影；只读，不上传媒体。
 * @param query 当前空间、目标及原包版本。
 * @returns 冻结字段和原图顺序，不能用前端母稿取代。
 */
export function previewGalleryPackage(query: {
  workspaceId: string;
  planTargetId: string;
  packageVersionId: string;
}) {
  return apiGet<PublishGalleryPreview>("/publish/plan/package/gallery/preview", { query });
}

/**
 * 只读冻结目标的实际字段、缺口和素材证据；不会准备或调用平台，也不单独构成视觉预览。
 * @param query 当前空间、目标和不可变包版本。
 * @returns 供平台专用预览核对的冻结字段与图片证据。
 */
export function reviewPublishPackage(query: {
  workspaceId: string;
  planTargetId: string;
  packageVersionId: string;
}) {
  return apiGet<PublishPackageReview>("/publish/plan/package/review", { query });
}

/**
 * 确认用户实际预览的完整目标集合并入队；不是公开发布的证明。
 * @param payload 计划/目标 CAS、包版本及服务端载荷摘要。
 * @returns 发布 Command 与任务引用。
 */
export function confirmPublishPlan(payload: {
  workspaceId: string;
  planId: string;
  expectedPlanVersion: string;
  confirmationId: string;
  targets: Array<{
    targetId: string;
    expectedTargetVersion: string;
    packageVersionId: string;
    expectedPayloadHash: string;
    expectedExecutionContractHash?: string;
  }>;
}) {
  return apiPostJson<{
    planId: string;
    planStatus: string;
    commandId: string;
    commandStatus: string;
    jobs: Array<{ targetId: string; jobId: string; jobStatus: string }>;
  }>("/publish/plan/confirm", payload);
}

/**
 * 只读结果，不将草稿回执误称为公开发布。
 * @param query 计划定位。
 * @returns 目标级任务与平台回执摘要。
 */
export function getPublishPlanResult(query: { workspaceId: string; planId: string }, signal?: AbortSignal) {
  return apiGet<PublishPlanResult>("/publish/plan/result", { query, signal });
}

/**
 * 用户完成客户端操作后报告交接；只记录 userReported，不证明平台账号或公开状态。
 * @param payload 原计划、目标与材料就绪的 Attempt。
 * @returns 用户报告回执；同一 Attempt 重复提交复用原回执。
 */
export function acknowledgePublishHandoff(payload: {
  workspaceId: string; planId: string; planTargetId: string; attemptId: string;
}) {
  return apiPostJson<{ receiptId: string; status: "handedOff"; evidenceSource: "userReported" }>(
    "/publish/plan/handoff/acknowledge", payload);
}
