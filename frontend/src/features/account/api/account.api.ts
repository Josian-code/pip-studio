import { apiGet, apiPostJson } from "@/shared/api/request";
import { md5 } from "@/shared/lib/crypto/md5";

interface AccountApiRecord {
  [key: string]: unknown;
}

export type AccountId = string | number;
export type NullableAccountId = AccountId | null;

export interface SettingsOption {
  colors?: Record<string, string> | undefined;
  description?: string | undefined;
  label?: string | undefined;
  name?: string | undefined;
  summary?: string | undefined;
  value?: string | undefined;
}

export interface SettingsPersonaOption extends SettingsOption {
  avoid?: string[] | undefined;
  boundaryLabel?: string | undefined;
  closingLabel?: string | undefined;
  description?: string | undefined;
  dataLabel?: string | undefined;
  openingLabel?: string | undefined;
  rhythmLabel?: string | undefined;
  summary?: string | undefined;
  voiceLabel?: string | undefined;
}

export interface SettingsStyleOption {
  description?: string | undefined;
  id?: AccountId | undefined;
  key?: string | undefined;
  label?: string | undefined;
  manifest?: Record<string, never> | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  previewKey?: string | undefined;
  previewKind?: string | undefined;
  sourceType?: string | undefined;
  sourceTypeLabel?: string | undefined;
  sourceValue?: string | undefined;
  status?: string | undefined;
  statusLabel?: string | undefined;
  templateType?: string | undefined;
  themeKey?: string | undefined;
  updatedAt?: string | undefined;
}

export interface SettingsUserPayload {
  avatarUrl?: string | undefined;
  bio?: string | undefined;
  email?: string | undefined;
  id?: AccountId | undefined;
  intro?: string | undefined;
  inviteLink?: string | undefined;
  name?: string | undefined;
  nickname?: string | undefined;
  phone?: string | undefined;
  qqName?: string | undefined;
  qqOpenId?: string | undefined;
  role?: string | undefined;
  status?: string | undefined;
  subscriptionExpiresAt?: string | undefined;
  subscriptionName?: string | undefined;
  username?: string | undefined;
  wechatName?: string | undefined;
  wechatOpenId?: string | undefined;
}

export interface SettingsAccountPayload {
  active?: boolean | undefined;
  id?: NullableAccountId | undefined;
  /** 长期画像字段由账号详情运行时补入；不改变旧账号保存接口。 */
  positioning?: string | undefined;
  domain?: string | undefined;
  languageTag?: string | undefined;
  visualStyle?: string | undefined;
  avoidTerms?: string[] | undefined;
  mustPreserve?: string[] | undefined;
  profileNotes?: string | undefined;
  profileVersion?: number | undefined;
  profileIdentityVersion?: number | undefined;
  profileSchemaVersion?: number | undefined;
  audience?: string | undefined;
  defaultTheme?: string | undefined;
  defaultThemeLabel?: string | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  platformKey?: string | undefined;
  platformLabel?: string | undefined;
  stickerDefaultCaptionWords?: number | string | undefined;
  stickerDefaultImageCount?: number | string | undefined;
  stickerDefaultRatio?: string | undefined;
  stickerNotes?: string | undefined;
  styleProfile?: string | undefined;
  tone?: string | undefined;
  topics?: string[] | string | undefined;
  wechatAppId?: string | undefined;
  wechatAuthor?: string | undefined;
  wechatSecret?: string | undefined;
  writingPersona?: string | undefined;
  writingPersonaLabel?: string | undefined;
}

export interface SettingsAccountListItem extends SettingsAccountPayload {
  id?: AccountId | undefined;
  active?: boolean | undefined;
  topics?: string[] | undefined;
}

export interface SettingsPayload {
  ok?: boolean | undefined;
  account?: SettingsAccountPayload | null | undefined;
  accountFormMode?: string | undefined;
  accounts?: SettingsAccountListItem[] | undefined;
  message?: string | undefined;
  personas?: SettingsPersonaOption[] | undefined;
  selectedAccount?: SettingsAccountPayload | null | undefined;
  selectedAccountId?: NullableAccountId | undefined;
  session?: AccountApiRecord | undefined;
  styles?: SettingsStyleOption[] | undefined;
  themes?: SettingsOption[] | undefined;
  user?: SettingsUserPayload | undefined;
}

export interface SettingsQuery {
  accountId?: NullableAccountId | undefined;
  mode?: string | undefined;
}

export interface PlatformAccountListPayload extends AccountApiRecord {
  activeAccount?: SettingsAccountPayload | null | undefined;
  accounts?: SettingsAccountListItem[] | undefined;
  ok?: boolean | undefined;
}

export interface PlatformAccountDetailPayload extends AccountApiRecord {
  account?: SettingsAccountPayload | null | undefined;
  accountFormMode?: string | undefined;
  ok?: boolean | undefined;
  selectedAccountId?: NullableAccountId | undefined;
}

export interface AccountSwitchPayload extends AccountApiRecord {
  platformAccountId: AccountId;
  workspaceId?: NullableAccountId | undefined;
}

export interface AccountSwitchResult extends AccountApiRecord {
  activePlatformAccountId?: NullableAccountId | undefined;
  activePlatformKey?: string | undefined;
  ok?: boolean | undefined;
}

export type AccountDeleteResult = Record<string, never>;

export interface UserAccountProfileUpdatePayload extends AccountApiRecord {
  avatarUrl?: string | undefined;
  email?: string | undefined;
  intro?: string | undefined;
  nickname?: string | undefined;
  password?: string | undefined;
  phone?: string | undefined;
}

export interface UserAccountMutationResult extends AccountApiRecord {
  message?: string | undefined;
  ok?: boolean | undefined;
}

export interface UserSocialBindPayload extends AccountApiRecord {
  bind: boolean;
  displayName?: string | undefined;
  openId?: string | undefined;
  provider: "qq" | "wechat";
}

export interface UserDeviceOfflineResult extends AccountApiRecord {
  message?: string | undefined;
  offlineCount?: number | undefined;
  ok?: boolean | undefined;
}

export interface UserInviteRecord extends AccountApiRecord {
  createdAt?: string | undefined;
  id?: AccountId | undefined;
  inviteeName?: string | undefined;
  inviteeUserId?: NullableAccountId | undefined;
  joinedAt?: string | undefined;
  status?: string | undefined;
  workspaceId?: NullableAccountId | undefined;
}

export interface UserInviteRecordsResult extends AccountApiRecord {
  inviteLink?: string | undefined;
  records?: UserInviteRecord[] | undefined;
}

export interface SaveIdentityPayload extends AccountApiRecord {
  name: string;
  password?: string | undefined;
}

export interface SaveAccountPayload extends SettingsAccountPayload {
  accountId?: NullableAccountId | undefined;
  workspaceId?: NullableAccountId | undefined;
  stickerDefaultHeight?: number | string | undefined;
  stickerDefaultRatioPreset?: string | undefined;
  stickerDefaultWidth?: number | string | undefined;
}

interface PlatformAccountSavePayload extends AccountApiRecord {
  accountId?: NullableAccountId | undefined;
  workspaceId?: NullableAccountId | undefined;
  audience?: string | undefined;
  defaultTheme?: string | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  stickerDefaultCaptionWords?: number | string | undefined;
  stickerDefaultImageCount?: number | string | undefined;
  stickerDefaultRatio?: string | undefined;
  stickerNotes?: string | undefined;
  styleProfile?: string | undefined;
  tone?: string | undefined;
  topics?: string[] | string | undefined;
  wechatAppid?: string | undefined;
  wechatAuthor?: string | undefined;
  /** 仅允许把服务端脱敏占位符回传；真实 Secret 走独立确认接口。 */
  wechatSecret?: string | undefined;
  writingPersona?: string | undefined;
}

interface PlatformAccountSaveResult extends AccountApiRecord {
  accountId?: NullableAccountId | undefined;
  platformAccountId?: NullableAccountId | undefined;
  selectedAccountId?: NullableAccountId | undefined;
  ok?: boolean | undefined;
}

function withPasswordDigest<TPayload extends { password?: string | undefined }>(payload: TPayload): TPayload {
  if (payload.password === undefined) {
    return payload;
  }
  return {
    ...payload,
    password: payload.password ? md5(payload.password) : payload.password,
  };
}

function toPlatformAccountSavePayload(payload: SaveAccountPayload): PlatformAccountSavePayload {
  return {
    accountId: payload.accountId || payload.id || null,
    workspaceId: payload.workspaceId,
    audience: payload.audience,
    defaultTheme: payload.defaultTheme,
    name: payload.name,
    notes: payload.notes,
    stickerDefaultCaptionWords: payload.stickerDefaultCaptionWords,
    stickerDefaultImageCount: payload.stickerDefaultImageCount,
    stickerDefaultRatio: payload.stickerDefaultRatio,
    stickerNotes: payload.stickerNotes,
    styleProfile: payload.styleProfile,
    tone: payload.tone,
    topics: payload.topics,
    wechatAppid: payload.wechatAppId,
    wechatAuthor: payload.wechatAuthor,
    wechatSecret: payload.wechatSecret === "***" ? payload.wechatSecret : undefined,
    writingPersona: payload.writingPersona,
  };
}

/**
 * 切换当前 Workspace 下的激活平台账号。
 * @param accountId 目标平台账号标识。
 * @param workspaceId 明确的工作空间，后端重新校验成员权限。
 * @returns 切换后的激活账号信息，会更新后端账号上下文。
 */
export function switchAccount(accountId: AccountId, workspaceId?: NullableAccountId) {
  return apiPostJson<AccountSwitchResult>("/account/switchActive", { platformAccountId: accountId, workspaceId });
}

/**
 * 查询当前 Workspace 的平台账号列表。
 * @param workspaceId 可选 Workspace 标识。
 * @returns 平台账号列表和激活账号，不改变后端业务状态。
 */
export function listPlatformAccounts(workspaceId?: NullableAccountId) {
  return apiGet<PlatformAccountListPayload>("/account/list", { query: { workspaceId } });
}

/**
 * 查询平台账号详情和发布计划配置。
 * @param query 账号标识和页面模式。
 * @param workspaceId 可选 Workspace 标识。
 * @returns 账号详情、文章计划和贴图计划，不改变后端业务状态。
 */
export function getPlatformAccountDetail(query: SettingsQuery = {}, workspaceId?: NullableAccountId) {
  return apiGet<PlatformAccountDetailPayload>("/account/detail", {
    query: { ...query, workspaceId },
  });
}

/**
 * 查询设置页基础数据。
 * @param query 账号标识和页面模式。
 * @returns 设置页用户、选项和基础账号数据，不改变后端业务状态。
 */
export function getSettings(query: SettingsQuery = {}, includeAccounts = true) {
  return apiGet<SettingsPayload>("/settings/payload", { query: { ...query, includeAccounts } });
}

/**
 * 保存平台账号、发布计划和贴图默认配置。
 * @param payload 账号资料和默认配置；不会发送 Secret，凭据配置使用独立确认入口。
 * @returns 保存后的账号标识，会更新后端平台账号事实。
 */
export async function saveAccount(payload: SaveAccountPayload) {
  const result = await apiPostJson<PlatformAccountSaveResult>("/account/save", toPlatformAccountSavePayload(payload));
  const selectedAccountId = result.accountId || payload.accountId || payload.id || null;
  return {
    ...result,
    message: "账号配置已保存。",
    selectedAccountId,
  };
}

/**
 * 删除当前 Workspace 下的平台账号。
 * @param accountId 平台账号标识。
 * @param workspaceId 账号所属工作空间，不从其他空间的激活偏好推断。
 * @returns 删除结果，会触发后端账号状态变化。
 */
export function deletePlatformAccount(accountId: AccountId, workspaceId?: NullableAccountId) {
  return apiPostJson<AccountDeleteResult>("/account/delete", {}, { query: { accountId, workspaceId } });
}

/**
 * 更新我的账户资料。
 * @param payload 昵称、头像、联系方式、简介或新密码。
 * @returns 操作结果，会更新后端用户资料。
 */
export function updateUserAccountProfile(payload: UserAccountProfileUpdatePayload) {
  return apiPostJson<UserAccountMutationResult>("/user/account/profile", withPasswordDigest(payload));
}

/**
 * 绑定或解绑我的社交账号。
 * @param payload 社交平台和绑定状态。
 * @returns 操作结果，会更新后端社交绑定状态。
 */
export function updateUserSocialBinding(payload: UserSocialBindPayload) {
  return apiPostJson<UserAccountMutationResult>("/user/account/social", payload);
}

/**
 * 下线除当前会话外的其他登录设备。
 * @returns 下线结果，会清理后端设备状态和其他 token。
 */
export function offlineOtherUserDevices() {
  return apiPostJson<UserDeviceOfflineResult>("/user/account/devices/offline-others", {});
}

/**
 * 查询我的邀请记录。
 * @returns 当前 Workspace 的邀请链接和邀请记录。
 */
export function listUserInviteRecords() {
  return apiGet<UserInviteRecordsResult>("/user/account/invite-records");
}

/**
 * 注销当前登录身份。
 * @returns 注销结果，会使当前账号登录态失效。
 */
export function deactivateUserAccount() {
  return apiPostJson<UserAccountMutationResult>("/user/account/deactivate", {});
}
