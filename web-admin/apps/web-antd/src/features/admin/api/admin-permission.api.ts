import { requestClient } from '#/api/request';

/** 显式全局管理权限，与历史 admin 角色和 Workspace 权限分开。 */
export type AdminPermissionKey =
  | 'admin.permission.manage'
  | 'socialPlatform.account.read'
  | 'socialPlatform.account.edit'
  | 'socialPlatform.config.edit'
  | 'socialPlatform.integration.edit'
  | 'socialPlatform.resource.edit'
  | 'socialPlatform.emergency.disable'
  | 'socialPlatform.evidence.edit'
  | 'socialPlatform.read'
  | 'socialPlatform.rule.activate'
  | 'socialPlatform.rule.review';

/** 平台职责可单独委派，不允许传播授权管理自身。 */
export type SocialPlatformPermissionKey = Exclude<
  AdminPermissionKey,
  'admin.permission.manage'
>;

/** 仅供当次界面可见性使用，不能长期缓存后替代后端复核。 */
export interface AdminPermissionSnapshot {
  userId: string;
  permissions: { key: AdminPermissionKey; name: string }[];
}

/** 当前服务端有效用户或显式职责检查拒绝。 */
export const ADMIN_PERMISSION_DENIED = 26_006;

/**
 * 读取自己的当前全局管理职责；有效用户可能返回空集合。
 * @param signal 只读取消信号。
 * @returns 无其他用户/授权原因的权限快照；不授予、刷新或续期授权。
 */
export function getCurrentAdminPermissions(signal?: AbortSignal) {
  return requestClient.get<AdminPermissionSnapshot>(
    '/admin/permissions/current',
    { signal },
  );
}
