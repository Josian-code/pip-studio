import type { SocialPlatformPermissionKey } from './admin-permission.api';

import { requestClient } from '#/api/request';

/** 查询明确对象，不加载用户全集；enabled 是记录标记，须结合 active/deleted 理解。 */
export interface AdminPermissionSubject {
  userId: string;
  name: string;
  active: boolean;
  grants: {
    permission: SocialPlatformPermissionKey;
    name: string;
    grantId: null | string;
    version: null | string;
    enabled: boolean;
    deleted: boolean;
  }[];
}

/** 每次只准备一人的一项职责；用户 ID/CAS 保持十进制字符串。 */
export interface AdminPermissionPreparePayload {
  requestId: string;
  subjectUserId: string;
  permission: SocialPlatformPermissionKey;
  enabled: boolean;
  expectedVersion: null | string;
  reason: string;
}

/** 决策不能携带新的对象、职责、状态或原因。 */
export interface AdminPermissionDecisionPayload {
  commandId: string;
  scopeHash: string;
}

/** 原授权操作事实。succeeded 表示当时已变更，不代表当前仍具备该权限。 */
export interface AdminPermissionOperation {
  commandId: string;
  requestId: string;
  status: 'awaitingConfirmation' | 'canceled' | 'succeeded';
  scopeHash: string;
  createdAt: string;
  expiresAt: string;
  confirmedAt: null | string;
  change: {
    subjectUserId: string;
    subjectName: string;
    permission: SocialPlatformPermissionKey;
    permissionName: string;
    grantId: null | string;
    expectedVersion: null | string;
    previousEnabled: boolean;
    enabled: boolean;
    reason: string;
  };
  result: null | {
    grantId: string;
    subjectUserId: string;
    permission: SocialPlatformPermissionKey;
    enabled: boolean;
    version: string;
  };
}

/** 未观察到记录不证明原请求失败，须保留原键和原载荷。 */
export interface AdminPermissionRecovery {
  observed: boolean;
  operation: AdminPermissionOperation | null;
}

/** 授权维护固定拒绝码，不能用网络异常推断操作未发生。 */
export const ADMIN_PERMISSION_MAINTENANCE_CODES = {
  confirmationInvalid: 26_009,
  noChange: 26_010,
  recordInvalid: 26_011,
  subjectInvalid: 26_007,
  versionConflict: 26_008,
} as const;

/**
 * 读取明确用户的六项可维护职责，不授予或写入默认记录。
 * @param subjectUserId 明确对象 ID。
 * @param signal 只读取消信号。
 * @returns 原记录、缺记录及失效状态。
 */
export function getAdminPermissionSubject(
  subjectUserId: string,
  signal?: AbortSignal,
) {
  return requestClient.get<AdminPermissionSubject>('/admin/permissions/subject', {
    params: { subjectUserId },
    signal,
  });
}

/**
 * 持久化原授权快照与待确认命令，不实际授予/撤销。
 * @param payload 原对象、职责、CAS、原因和 UUID；重试必须完全复用。
 * @returns 待确认操作或同一原请求的历史状态。
 */
export function prepareAdminPermissionChange(
  payload: AdminPermissionPreparePayload,
) {
  return requestClient.post<AdminPermissionOperation>(
    '/admin/permissionChange/prepare',
    payload,
  );
}

/**
 * 确认已查看的原授权摘要，同事务变更职责与执行记录。
 * @param payload 原命令和原摘要，不能换内容。
 * @returns 原不可变成功结果；重复调用不重授后来已撤销的职责。
 */
export function confirmAdminPermissionChange(
  payload: AdminPermissionDecisionPayload,
) {
  return requestClient.post<AdminPermissionOperation>(
    '/admin/permissionChange/confirm',
    payload,
  );
}

/**
 * 明确取消原待确认授权；过期可取消，已成功不能当作撤权操作。
 * @param payload 原命令和摘要。
 * @returns 原取消事实；取消后需新准备，不能重新确认。
 */
export function cancelAdminPermissionChange(
  payload: AdminPermissionDecisionPayload,
) {
  return requestClient.post<AdminPermissionOperation>(
    '/admin/permissionChange/cancel',
    payload,
  );
}

/**
 * 读取原操作者的历史请求，不能用于判断当前职责状态。
 * @param commandId 原命令 ID。
 * @param signal 只读取消信号。
 * @returns 原冻结范围和原结果。
 */
export function getAdminPermissionChange(
  commandId: string,
  signal?: AbortSignal,
) {
  return requestClient.get<AdminPermissionOperation>(
    '/admin/permissionChange/detail',
    { params: { commandId }, signal },
  );
}

/**
 * 超时后按原请求键只读核对，不自动重发授权或创建新请求。
 * @param requestId 原操作者的小写 UUID。
 * @param signal 只读取消信号。
 * @returns 是否已观察到原准备及其当前操作结果。
 */
export function recoverAdminPermissionChange(
  requestId: string,
  signal?: AbortSignal,
) {
  return requestClient.get<AdminPermissionRecovery>(
    '/admin/permissionChange/recovery',
    { params: { requestId }, signal },
  );
}
