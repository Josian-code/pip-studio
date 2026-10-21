import type { PublishStatistics } from '#/features/publish';
import type {
  AdminAccountConnectionParameters,
  AdminAccountConnectionState,
  AdminAccountProfileSnapshot,
} from './account-admin-detail.types';

import { requestClient } from '#/api/request';

/** 复用公共内容分类，作为所有平台账号的领域建议；不读取订阅来源或私有账号。 */
export function getAdminAccountContentDomains(signal?: AbortSignal) {
  return requestClient.get<{ key: string; label: string; enabled: boolean }[]>(
    '/inspiration/hotspot/industry/list', { signal },
  );
}

/** 后台账号列表投影；独立于当前 Workspace，不包含凭据或完整画像。 */
export interface AdminPlatformAccount {
  id: string;
  workspaceId: string;
  workspaceName?: null | string;
  createUserId: null | string;
  updateUserId: null | string;
  platformKey: string;
  platformName: string;
  platformLogoUrl: null | string;
  name: string;
  avatarUrl: null | string;
  /** 已登记场景的内容形式，包含停用场景；不表示当前可发送。 */
  supportedContentTypes: string[];
  publishStatistics: PublishStatistics | null;
  externalAccountId: null | string;
  authorName: null | string;
  displayName?: null | string;
  accountUrl?: null | string;
  accountType?: null | string;
  preferredContentTypes?: null | string[];
  platformDeclaredContentTypes?: string[];
  effectiveContentTypes?: string[];
  workspaceDefault?: boolean;
  accountStatus?: string;
  identityBinding: string;
  authStatus: string;
  status: string;
  version: string;
  createTime: null | string;
  updateTime: null | string;
}

/** 只读账号身份与授权证据摘要；不回传 Secret、Token 或受控凭据引用。 */
export interface AdminPlatformAccountDetail extends AdminPlatformAccount {
  identityVersion: number;
  authVersion: number;
  verifiedExternalIdentity: null | string;
  scopes: string[];
  authExpiresAt: null | string;
  credentialConfigured: boolean;
  profile: AdminAccountProfileSnapshot | null;
  connectionParameters: AdminAccountConnectionParameters | null;
  connection: AdminAccountConnectionState | null;
}

/** 页码及筛选均由服务端物理分页处理，ID 保持十进制字符串。 */
export interface AdminPlatformAccountPageQuery {
  page: number;
  size: number;
  workspaceId?: string;
  createUserId?: string;
  platformKey?: string;
  query?: string;
  authStatus?: string;
}

/** 管理员维护基本信息、画像及创作偏好，不能修改归属或连接身份。 */
export interface AdminPlatformAccountSavePayload {
  workspaceId: string;
  accountId: string;
  expectedVersion: string;
  name: string;
  authorName?: null | string;
  /** 省略或 null 保留原头像；空串明确清除。 */
  avatarUrl?: null | string;
  preferences?: {
    expectedIdentityVersion: number;
    expectedProfileVersion: number;
    profile: NonNullable<AdminAccountProfileSnapshot['profile']>;
    preferredContentTypes: null | string[];
  };
}

/**
 * 按管理员账号读取职责查询跨 Workspace 账号页；不加载完整账号集合。
 * @param query 当前页及可选的工作空间、创建用户、平台和关键词筛选。
 * @param signal 只读请求取消信号。
 */
export function listAdminPlatformAccounts(
  query: AdminPlatformAccountPageQuery,
  signal?: AbortSignal,
) {
  return requestClient.get<{
    records: AdminPlatformAccount[];
    totalCount: number;
  }>('/account/admin/platformAccount/page', { params: query, signal });
}

/**
 * 读取明确工作空间和账号的脱敏详情，不调用第三方或变更授权。
 * @param target 必须同时提供 Workspace 和账号 ID。
 * @param signal 只读请求取消信号。
 */
export function getAdminPlatformAccount(
  target: { workspaceId: string; accountId: string },
  signal?: AbortSignal,
) {
  return requestClient.get<AdminPlatformAccountDetail>(
    '/account/admin/platformAccount/detail',
    { params: target, signal },
  );
}

/**
 * 在同一事务审计并保存明确账号的基本信息及创作偏好；版本冲突保留草稿。
 * @param payload 工作空间、账号、查看时版本、基本信息及可选创作偏好。
 */
export function saveAdminPlatformAccount(
  payload: AdminPlatformAccountSavePayload,
) {
  return requestClient.post<AdminPlatformAccountDetail>(
    '/account/admin/platformAccount/saveRecord',
    payload,
  );
}

/** 上传到明确账号所属空间，返回头像草稿地址，保存账号后生效。 */
export function uploadAdminAccountAvatar(target: { workspaceId: string; accountId: string }, file: File) {
  return requestClient.upload<string>('/account/admin/platformAccount/uploadAvatar', {
    ...target,
    file,
  });
}
