import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";

/** 与热点同源的内容领域；不包含订阅来源分类或分类器关键词。 */
export interface AccountContentDomain {
  key: string;
  label: string;
  enabled: boolean;
}

/** 读取登录用户可见的公共内容分类，仅提供画像建议，不读取订阅或改写已有画像。 */
export function getAccountContentDomains(signal?: AbortSignal) {
  return apiGet<AccountContentDomain[]>("/inspiration/hotspot/industry/list", { signal });
}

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
  displayName?: string | null | undefined;
  accountUrl?: string | null | undefined;
  accountType?: string | null | undefined;
  /** 运营账号头像，与平台 Logo 独立；历史响应可缺省。 */
  avatarUrl?: string | null | undefined;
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
  accountStatus?: string | undefined;
  workspaceDefault?: boolean | undefined;
  preferredContentTypes?: string[] | null | undefined;
  platformDeclaredContentTypes?: string[] | undefined;
  effectiveContentTypes?: string[] | undefined;
}

/** 账号记录保存不包含任何秘密、授权状态或 scope。 */
export interface PlatformAccountRecordSavePayload {
  workspaceId: string;
  accountId?: string;
  expectedVersion?: string;
  platformKey: string;
  name: string;
  displayName?: string | null | undefined;
  accountUrl?: string | null | undefined;
  accountType?: string | null | undefined;
  /** HTTP(S) 或受控素材地址；省略/null 保留，空字符串明确清除。 */
  avatarUrl?: string | null | undefined;
  externalAccountId?: string;
  authorName?: string;
}

/** 长期画像，不包括本次图片尺寸或临时创作要求。 */
export interface AccountMediaPreferences {
  text?: { structure?: string; lengthPreference?: string; referenceStyle?: string } | undefined;
  image?: { style?: string; composition?: string; aspectRatio?: string; imageCount?: number | null } | undefined;
  video?: { narrativeStyle?: string; pace?: string; durationPreference?: string; subtitleStyle?: string } | undefined;
  audio?: { voiceStyle?: string; pace?: string; durationPreference?: string; musicStyle?: string } | undefined;
  code?: { languages?: string[]; style?: string; documentationStyle?: string; exampleDepth?: string } | undefined;
}

/** 创作默认画布；比例与固定像素互斥，真实生产规格由选中的模型核验。 */
export type AccountCanvas =
  | { mode: "ratio"; ratioWidth?: number | undefined; ratioHeight?: number | undefined }
  | { mode: "pixels"; widthPx?: number | undefined; heightPx?: number | undefined };

/** 可独立保存的创作默认值；视频、音频仅保存偏好，不表示已接入生产能力。 */
export interface AccountContentDefaults {
  article?: { targetWords?: number | undefined; paragraphCount?: number | undefined; imageCount?: number | undefined } | undefined;
  image?: { canvas?: AccountCanvas | undefined; imageCount?: number | undefined } | undefined;
  video?: {
    canvas?: AccountCanvas | undefined;
    durationSeconds?: number | undefined;
    resolution?: string | undefined;
    frameRate?: number | undefined;
    subtitles?: boolean | undefined;
  } | undefined;
  audio?: {
    durationSeconds?: number | undefined;
    language?: string | undefined;
    voice?: string | undefined;
    pace?: number | undefined;
  } | undefined;
}

/** 平台中立的长期画像；媒体偏好不表示已有生成或发送能力。 */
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
  /** v1 快照可缺省；v2 完整保存时 null 表示清除媒体偏好。 */
  mediaPreferences?: AccountMediaPreferences | null | undefined;
  /** v3 扩展；普通画像保存保留此区域，独立默认值接口负责更新。 */
  contentDefaults?: AccountContentDefaults | null | undefined;
}

export interface AccountProfileSnapshot {
  platformKey?: string | null;
  workspaceId: string;
  accountId: string;
  identityVersion: number;
  profileVersion: number;
  schemaVersion: number;
  source: "legacy" | "userConfirmed" | null;
  profile: AccountProfile;
  platformContentDefaults?: AccountContentDefaults | null | undefined;
  platformDeclaredContentTypes?: string[] | undefined;
  preferredContentTypes?: string[] | null | undefined;
}

export interface AccountProfileSavePayload {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedProfileVersion: number;
  schemaVersion: number;
  profile: AccountProfile;
}

export interface AccountContentDefaultsSavePayload {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedProfileVersion: number;
  schemaVersion: 3;
  contentDefaults: AccountContentDefaults;
  updatePreferredContentTypes?: boolean | undefined;
  /** null 继承平台，空数组表示暂无常用形式。 */
  preferredContentTypes?: string[] | null | undefined;
  /** 明确采用已读历史微信图片规格时附带其 CAS 版本。 */
  expectedScenePreferenceVersion?: string | null | undefined;
  migrateSceneDefaults?: boolean | undefined;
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

/** 上传当前 Workspace 账号头像；上传返回的地址仍需随普通资料保存才生效。 */
export function uploadPlatformAccountAvatar(target: { workspaceId: string; accountId: string }, file: File) {
  const data = new FormData();
  data.append("workspaceId", target.workspaceId);
  data.append("accountId", target.accountId);
  data.append("file", file);
  return apiPostForm<string>("/account/record/avatar/upload", data);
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

/** 仅更新创作默认值，保留共同画像及媒体风格；仍检查同一画像 CAS 版本。 */
export function saveAccountContentDefaults(payload: AccountContentDefaultsSavePayload) {
  return apiPostJson<AccountProfileSnapshot>("/account/profile/defaults/save", payload);
}
