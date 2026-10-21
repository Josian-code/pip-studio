import { beforeEach, describe, expect, it, vi } from 'vitest';

const api = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
}));

vi.mock('#/api/request', () => ({
  requestClient: api,
}));
vi.mock('#/lib/pip-auth-token', () => ({
  clearPipAuthToken: vi.fn(),
  savePipAuthToken: vi.fn(),
}));

import { getAccessCodesApi } from './auth';

describe('current admin access codes', () => {
  beforeEach(() => vi.resetAllMocks());

  it('maps explicit server responsibilities rather than the admin role', async () => {
    api.get.mockResolvedValue({
      userId: '1',
      permissions: [
        { key: 'socialPlatform.read', name: '发布平台读取' },
        { key: 'socialPlatform.account.read', name: '发布账号读取' },
      ],
    });

    await expect(getAccessCodesApi()).resolves.toEqual([
      'socialPlatform.read',
      'socialPlatform.account.read',
    ]);
    expect(api.get).toHaveBeenCalledWith('/admin/permissions/current', {
      signal: undefined,
    });
    expect(api.post).not.toHaveBeenCalled();
  });

  it('keeps an empty current grant set empty', async () => {
    api.get.mockResolvedValue({ userId: '2', permissions: [] });
    await expect(getAccessCodesApi()).resolves.toEqual([]);
  });

  it('propagates permission lookup failure', async () => {
    const error = new Error('管理权限读取失败');
    api.get.mockRejectedValue(error);
    await expect(getAccessCodesApi()).rejects.toBe(error);
  });
});
