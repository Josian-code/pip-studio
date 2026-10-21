import { apiGet, apiPostJson } from "@/shared/api/request";
import { clearAuthToken, readAuthToken, saveAuthToken } from "@/shared/api/auth-token";
import { md5 } from "@/shared/lib/crypto/md5";

type UserId = string | number;

export interface UserShellUser {
  avatarUrl?: string | undefined;
  email?: string | undefined;
  id?: UserId | undefined;
  name?: string | undefined;
  nickname?: string | undefined;
  role?: string | undefined;
  username?: string | undefined;
}

export interface UserShellAccount {
  active?: boolean | undefined;
  audience?: string | undefined;
  authStatus?: string | undefined;
  defaultTheme?: string | undefined;
  defaultThemeLabel?: string | undefined;
  externalAccountId?: string | undefined;
  id?: UserId | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  platformKey?: string | undefined;
  platformLabel?: string | undefined;
  stickerDefaultCaptionWords?: number | undefined;
  stickerDefaultImageCount?: number | undefined;
  stickerDefaultRatio?: string | undefined;
  stickerNotes?: string | undefined;
  styleProfile?: string | undefined;
  tone?: string | undefined;
  topics?: string[] | undefined;
  wechatAppId?: string | undefined;
  wechatAuthor?: string | undefined;
  wechatSecret?: string | undefined;
  writingPersona?: string | undefined;
  writingPersonaLabel?: string | undefined;
}

export interface UserShellWorkspace {
  defaultTimezone?: string | undefined;
  id?: UserId | undefined;
  name?: string | undefined;
  status?: string | undefined;
}

export interface UserSessionPayload {
  activePlatformAccount: UserShellAccount | null;
  activeWorkspaceId?: UserId | null | undefined;
  activeWorkspace?: UserShellWorkspace | null | undefined;
  authenticated: boolean;
  creditBalance?: number | string | null | undefined;
  credits?: number | string | null | undefined;
  memberRole?: string | undefined;
  membershipName?: string | undefined;
  ok?: boolean | undefined;
  permissions?: string[] | undefined;
  planName?: string | undefined;
  points?: number | string | null | undefined;
  platformAccounts: UserShellAccount[];
  quotaBalance?: number | string | null | undefined;
  user: UserShellUser | null;
  workspaces?: UserShellWorkspace[] | undefined;
}

export interface UserLoginPayload {
  name: string;
  password: string;
  role?: string | undefined;
}

export interface UserLoginResult {
  ok?: boolean | undefined;
  session?: UserSessionPayload | undefined;
  tokenName?: string | undefined;
  tokenValue?: string | undefined;
}

export interface UserRegisterPayload {
  name: string;
  password: string;
}

export type UserRegisterResult = Record<string, never>;

export interface UserProfileUpdatePayload {
  password?: string | undefined;
}

export interface UserProfileUpdateResult {
  name?: string | undefined;
  ok?: boolean | undefined;
  userId?: UserId | undefined;
}

export interface UserLogoutResult {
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

/**
 * 查询当前登录会话、Workspace 和平台账号壳层信息。
 * @returns 后端返回的会话上下文，不改变后端业务状态。
 */
export function getSession() {
  const requestToken = readAuthToken();
  return apiGet<UserSessionPayload>("/user/session").then((result) => {
    const currentToken = readAuthToken();
    if (
      !result.authenticated &&
      currentToken?.tokenName === requestToken?.tokenName &&
      currentToken?.tokenValue === requestToken?.tokenValue
    ) {
      clearAuthToken();
    }
    return result;
  });
}

/**
 * 使用用户名和密码完成认证，但不写入当前前端认证 token。
 * @param payload 登录账号、密码和可选角色。
 * @returns 登录认证结果和后端返回的 token，用于添加账号等不切换当前账号的场景。
 */
export function authenticateAccount(payload: UserLoginPayload) {
  return apiPostJson<UserLoginResult>("/user/auth/login", withPasswordDigest(payload));
}

/**
 * 使用用户名和密码创建当前登录会话。
 * @param payload 登录账号、密码和可选角色。
 * @returns 登录结果和最新会话信息，会替换当前前端认证 token。
 */
export function login(payload: UserLoginPayload) {
  return authenticateAccount(payload).then((result) => {
    saveAuthToken(result.tokenName, result.tokenValue);
    return result;
  });
}

/**
 * 使用本地账号和密码注册，不创建登录会话。
 * @param payload 注册账号和密码。
 * @returns 注册成功空对象，会创建用户但不改变后端登录态。
 */
export function register(payload: UserRegisterPayload) {
  return apiPostJson<UserRegisterResult>("/user/auth/register", withPasswordDigest(payload));
}

/**
 * 退出当前用户会话。
 * @returns 退出结果，会清理后端登录态。
 */
export function logout() {
  return apiPostJson<UserLogoutResult>("/user/auth/logout", {}).then((result) => {
    clearAuthToken();
    return result;
  });
}

/**
 * 修改当前用户登录密码。
 * @param payload 新密码，空值由后端拒绝。
 * @returns 保存后的用户标识和登录用户名，会更新后端密码。
 */
export function updateProfile(payload: UserProfileUpdatePayload) {
  return apiPostJson<UserProfileUpdateResult>("/user/profile", withPasswordDigest(payload));
}
