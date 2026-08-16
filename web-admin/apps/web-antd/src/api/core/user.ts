import type { UserInfo } from '@vben/types';

import { md5 } from 'js-md5';

import { requestClient } from '#/api/request';
import { readPipAuthToken } from '#/lib/pip-auth-token';

export interface PipSessionUser {
  avatarUrl?: string;
  email?: string;
  id?: number | string;
  intro?: string;
  name?: string;
  nickname?: string;
  phone?: string;
  role?: string;
  username?: string;
}

export interface PipSession {
  authenticated?: boolean;
  user?: null | PipSessionUser;
}

export interface UserAccountProfileUpdateParams {
  avatarUrl?: string;
  email?: string;
  intro?: string;
  nickname?: string;
  phone?: string;
}

export interface UserAccountMutationResult {
  message?: string;
  ok?: boolean;
}

export interface UserProfileUpdateResult {
  name?: string;
  ok?: boolean;
  userId?: number | string;
}

/**
 * 查询当前登录用户的完整会话资料。
 *
 * @returns 当前会话和用户资料，不改变后端业务状态
 */
export function getUserSessionApi() {
  return requestClient.get<PipSession>('/user/session');
}

/**
 * 获取用户信息
 */
export async function getUserInfoApi() {
  const session = await getUserSessionApi();
  const user = session.user;
  if (!session.authenticated || !user) {
    throw new Error('登录状态已失效');
  }
  if (String(user.role || '').toLowerCase() !== 'admin') {
    throw new Error('当前账号没有管理台权限');
  }
  const username = user.username || user.name || 'admin';
  return {
    avatar: user.avatarUrl || '',
    desc: user.email || 'Pip Studio 管理员',
    homePath: '/admin/inspiration/news/overview',
    realName: user.nickname || user.name || username,
    roles: ['admin'],
    token: readPipAuthToken()?.tokenValue || '',
    userId: String(user.id ?? username),
    username,
  } satisfies UserInfo;
}

/**
 * 更新当前管理员的基本资料。
 *
 * @param data 昵称、头像、联系方式和个人简介
 * @returns 后端更新结果，会修改用户资料
 */
export function updateUserAccountProfileApi(
  data: UserAccountProfileUpdateParams,
) {
  return requestClient.post<UserAccountMutationResult>(
    '/user/account/profile',
    data,
  );
}

/**
 * 修改当前管理员密码。
 *
 * @param password 新密码明文，仅在 API 边界转换为 MD5
 * @returns 后端更新结果，会修改登录密码
 */
export function updateUserPasswordApi(password: string) {
  return requestClient.post<UserProfileUpdateResult>('/user/profile', {
    password: md5(password),
  });
}
