import { md5 } from 'js-md5';

import { requestClient } from '#/api/request';
import { getCurrentAdminPermissions } from '#/features/admin';
import { clearPipAuthToken, savePipAuthToken } from '#/lib/pip-auth-token';

export namespace AuthApi {
  /** 登录接口参数 */
  export interface LoginParams {
    password?: string;
    username?: string;
  }

  /** 登录接口返回值 */
  export interface LoginResult {
    accessToken: string;
  }

  export interface PipLoginResult {
    ok?: boolean;
    session?: PipSession;
    tokenName?: string;
    tokenValue?: string;
  }

  export interface PipSession {
    authenticated?: boolean;
    permissions?: string[];
    user?: {
      id?: number | string;
      name?: string;
      nickname?: string;
      role?: string;
      username?: string;
    } | null;
  }
}

/**
 * 登录
 */
export async function loginApi(data: AuthApi.LoginParams) {
  const result = await requestClient.post<AuthApi.PipLoginResult>(
    '/user/auth/login',
    {
      name: data.username?.trim(),
      password: md5(data.password || ''),
    },
  );
  const role = String(result.session?.user?.role || '').toLowerCase();
  const accessToken = result.tokenValue?.trim() || '';
  if (!accessToken || !result.session?.authenticated) {
    throw new Error('登录失败，请检查账号和密码');
  }
  if (role !== 'admin') {
    clearPipAuthToken();
    throw new Error('当前账号没有管理台权限');
  }
  savePipAuthToken(result.tokenName, accessToken);
  return {
    accessToken,
  } satisfies AuthApi.LoginResult;
}

/**
 * Pip Studio 当前不使用 refresh token；保留函数签名供 Vben 请求层扩展。
 */
export async function refreshTokenApi() {
  return Promise.reject<{ data: string }>(
    new Error('Pip Studio 未启用 refresh token'),
  );
}

/**
 * 退出登录
 */
export async function logoutApi() {
  try {
    return await requestClient.post('/user/auth/logout', {});
  } finally {
    clearPipAuthToken();
  }
}

/**
 * 读取当前有效管理职责，供 Vben 菜单和按钮判断；不从 admin 角色推断授权。
 * @returns 服务端当次返回的显式职责标识，不改变后端授权状态。
 */
export async function getAccessCodesApi() {
  const snapshot = await getCurrentAdminPermissions();
  return snapshot.permissions.map((permission) => permission.key);
}
