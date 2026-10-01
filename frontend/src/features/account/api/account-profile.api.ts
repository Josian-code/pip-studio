import { apiGet, apiPostJson } from "@/shared/api/request";

/** 账号身份依据，不能由用户输入直接设置 providerVerified。 */
export type AccountIdentityBinding = "unknown" | "userReported" | "providerVerified";
/** 授权记录状态；configured、credential_verified 均不等于接口权限已核实。 */
export type AccountAuthorizationStatus =
  | "unconfigured"
  | "missing_secret"
  | "configured"
  | "credential_verified"
  | "authorized"
  | "expired"
  | "revoked";

export interface PlatformAccountIdentity {
  id: string;
  workspaceId: string;
  version: string;
  platformKey: string;
  name: string;
  externalAccountId: string;
  authorName: string;
  identityBinding: AccountIdentityBinding;
  identityVersion: number;
  verifiedExternalIdentity: string | null;
  authStatus: AccountAuthorizationStatus;
  authVersion: number;
  scopes: string[];
  /** UTC 时间，无验证证据时为空。 */
  authExpiresAt: string | null;
  connectionStrategyKey: string | null;
  /** 只表示配置存在，不代表可解密或可发送。 */
  credentialConfigured: boolean;
}

/** 账号记录保存不包含任何秘密、授权状态或 scope。 */
export interface PlatformAccountRecordSavePayload {
  workspaceId: string;
  accountId?: string;
  expectedVersion?: string;
  platformKey: string;
  name: string;
  externalAccountId?: string;
  authorName?: string;
}

/** 长期画像，不包括本次图片尺寸或临时创作要求。 */
export interface AccountProfile {
  positioning: string;
  domain: string;
  topics: string[];
  audience: string;
  languageTag: string;
  writingPersona: string;
  writingStyle: string;
  visualStyle: string;
  constraints: {
    tone: string;
    notes: string;
    avoidTerms: string[];
    mustPreserve: string[];
  };
}

export interface AccountProfileSnapshot {
  workspaceId: string;
  accountId: string;
  identityVersion: number;
  profileVersion: number;
  schemaVersion: number;
  source: "legacy" | "userConfirmed" | null;
  profile: AccountProfile;
}

export interface AccountProfileSavePayload {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedProfileVersion: number;
  schemaVersion: number;
  profile: AccountProfile;
}

export interface AccountSnapshotQuery {
  workspaceId: string;
  accountId: string;
}

/**
 * 查询指定账号的当前身份版本及已记录授权状态。
 * @param query 明确的空间和账号，不使用全局激活账号兜底。
 * @param signal 调用方取消信号。
 * @returns 不含凭据引用或秘密的身份快照，不触发平台验证。
 */
export function getPlatformAccountIdentity(query: AccountSnapshotQuery, signal?: AbortSignal) {
  return apiGet<PlatformAccountIdentity>("/account/record/detail", { query, signal });
}

/**
 * 保存通用账号普通资料。
 * @param payload 新建无 accountId/expectedVersion，更新必须携带原 CAS 版本。
 * @returns 保存后的账号身份；改变外部身份会使旧连接失效，不自动连接或发送。
 */
export function savePlatformAccountRecord(payload: PlatformAccountRecordSavePayload) {
  return apiPostJson<PlatformAccountIdentity>("/account/record/save", payload);
}

/**
 * 读取一个账号的完整长期画像。
 * @param query 明确空间和账号。
 * @param signal 调用方取消信号。
 * @returns 当前画像版本和内容；无画像时返回空偏好，GET 不补建数据。
 */
export function getAccountProfileSnapshot(query: AccountSnapshotQuery, signal?: AbortSignal) {
  return apiGet<AccountProfileSnapshot>("/account/profile/detail", { query, signal });
}

/**
 * 用户明确保存长期画像，服务端检查身份版本及画像版本。
 * @param payload 完整画像及读取时版本，禁止把临时创作约束隐式转成此请求。
 * @returns 保存后的画像快照；相同内容和来源不重复增加画像版本。
 */
export function saveAccountProfile(payload: AccountProfileSavePayload) {
  return apiPostJson<AccountProfileSnapshot>("/account/profile/save", payload);
}
