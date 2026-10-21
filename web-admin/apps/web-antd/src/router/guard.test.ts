import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';

const state = vi.hoisted(() => ({
  accessStore: {
    accessCodes: [] as string[],
    accessToken: null as null | string,
    isAccessChecked: false,
    setAccessCodes: vi.fn(),
    setAccessMenus: vi.fn(),
    setAccessRoutes: vi.fn(),
    setAccessToken: vi.fn(),
    setIsAccessChecked: vi.fn(),
  },
  clearToken: vi.fn(),
  fetchUserInfo: vi.fn(),
  generateAccess: vi.fn(),
  getAccessCodes: vi.fn(),
  userStore: {
    userInfo: null as null | { homePath: string; roles: string[] },
  },
}));

vi.mock('@vben/constants', () => ({ LOGIN_PATH: '/auth/login' }));
vi.mock('@vben/preferences', () => ({
  preferences: {
    app: { defaultHomePath: '/target' },
    transition: { progress: false },
  },
}));
vi.mock('@vben/stores', () => ({
  useAccessStore: () => state.accessStore,
  useUserStore: () => state.userStore,
}));
vi.mock('@vben/utils', () => ({
  startProgress: vi.fn(),
  stopProgress: vi.fn(),
}));
vi.mock('#/api', () => ({ getAccessCodesApi: state.getAccessCodes }));
vi.mock('#/lib/pip-auth-token', () => ({
  clearPipAuthToken: state.clearToken,
}));
vi.mock('#/router/routes', () => ({
  accessRoutes: [],
  coreRouteNames: ['Login'],
}));
vi.mock('#/store', () => ({
  useAuthStore: () => ({ fetchUserInfo: state.fetchUserInfo }),
}));
vi.mock('./access', () => ({ generateAccess: state.generateAccess }));

import { createRouterGuard } from './guard';

function guardedRouter() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { component: {}, name: 'Target', path: '/target' },
      { component: {}, name: 'Other', path: '/other' },
      { component: {}, name: 'Login', path: '/auth/login' },
    ],
  });
  router.onError(vi.fn());
  createRouterGuard(router);
  return router;
}

beforeEach(() => {
  vi.resetAllMocks();
  state.accessStore.accessCodes = ['socialPlatform.read'];
  state.accessStore.accessToken = 'current-token';
  state.accessStore.isAccessChecked = false;
  state.accessStore.setAccessCodes.mockImplementation((codes: string[]) => {
    state.accessStore.accessCodes = codes;
  });
  state.accessStore.setAccessToken.mockImplementation(
    (token: null | string) => {
      state.accessStore.accessToken = token;
    },
  );
  state.accessStore.setIsAccessChecked.mockImplementation(
    (checked: boolean) => {
      state.accessStore.isAccessChecked = checked;
    },
  );
  state.userStore.userInfo = null;
  state.fetchUserInfo.mockResolvedValue({
    homePath: '/target',
    roles: ['admin'],
  });
  state.getAccessCodes.mockResolvedValue([]);
  state.generateAccess.mockResolvedValue({
    accessibleMenus: [],
    accessibleRoutes: [],
  });
});

describe('current admin route initialization', () => {
  it('rechecks a persisted session and replaces stale granted codes before route generation', async () => {
    const router = guardedRouter();
    await router.push('/target');

    expect(state.fetchUserInfo).toHaveBeenCalledOnce();
    expect(state.getAccessCodes).toHaveBeenCalledOnce();
    expect(state.accessStore.setAccessCodes.mock.calls).toEqual([[[]], [[]]]);
    expect(state.generateAccess).toHaveBeenCalledWith(
      expect.objectContaining({
        roles: ['admin'],
      }),
    );
    expect(state.accessStore.accessCodes).toEqual([]);
    expect(state.accessStore.isAccessChecked).toBe(true);
  });

  it('combines current responsibilities with unchanged user roles for Vben filtering', async () => {
    state.userStore.userInfo = { homePath: '/target', roles: ['admin'] };
    state.getAccessCodes.mockResolvedValue(['socialPlatform.account.read']);
    const router = guardedRouter();
    await router.push('/target');

    expect(state.fetchUserInfo).not.toHaveBeenCalled();
    expect(state.generateAccess).toHaveBeenCalledWith(
      expect.objectContaining({
        roles: ['admin', 'socialPlatform.account.read'],
      }),
    );
    expect(state.userStore.userInfo.roles).toEqual(['admin']);
    expect(state.accessStore.accessCodes).toEqual([
      'socialPlatform.account.read',
    ]);

    await router.push('/other');
    expect(state.getAccessCodes).toHaveBeenCalledOnce();
  });

  it('does not register routes or retain old codes when current permission reading fails', async () => {
    const error = new Error('管理权限读取失败');
    state.getAccessCodes.mockRejectedValue(error);
    const router = guardedRouter();

    await expect(router.push('/target')).rejects.toBe(error);
    expect(state.generateAccess).not.toHaveBeenCalled();
    expect(state.accessStore.accessCodes).toEqual([]);
    expect(state.accessStore.isAccessChecked).toBe(false);
    expect(state.clearToken).not.toHaveBeenCalled();
  });

  it('keeps the authentication failure cleanup before permission loading', async () => {
    state.fetchUserInfo.mockRejectedValue(new Error('登录状态已失效'));
    const router = guardedRouter();
    await router.push('/target');

    expect(router.currentRoute.value.path).toBe('/auth/login');
    expect(state.clearToken).toHaveBeenCalledOnce();
    expect(state.accessStore.accessToken).toBeNull();
    expect(state.getAccessCodes).not.toHaveBeenCalled();
    expect(state.generateAccess).not.toHaveBeenCalled();
  });
});
