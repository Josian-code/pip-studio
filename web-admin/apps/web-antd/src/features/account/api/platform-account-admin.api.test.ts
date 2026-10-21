import { defaultResponseInterceptor, RequestClient } from '@vben/request';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import {
  getAdminAccountContentDomains,
  getAdminPlatformAccount,
  listAdminPlatformAccounts,
  saveAdminPlatformAccount,
  uploadAdminAccountAvatar,
} from './platform-account-admin.api';

const request = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), upload: vi.fn() }));
vi.mock('#/api/request', () => ({ requestClient: request }));

describe('administrator platform account contract', () => {
  beforeEach(() => vi.clearAllMocks());

  it('reads the public content classification catalog without requiring inspiration admin permission', async () => {
    const controller = new AbortController();
    await getAdminAccountContentDomains(controller.signal);
    expect(request.get).toHaveBeenCalledWith('/inspiration/hotspot/industry/list', { signal: controller.signal });
  });

  it('sends avatar bytes as multipart through the request client with exact target IDs', async () => {
    const file = new File(['avatar bytes'], 'avatar.png', { type: 'image/png' });
    const avatarUrl = 'https://images.example/avatar.png';
    const adapter = vi.fn(async (config) => {
      expect(config.headers.get('Content-Type')).toBe('multipart/form-data');
      expect(config.data).toBeInstanceOf(FormData);
      expect(config.data.get('workspaceId')).toBe('9007199254740993');
      expect(config.data.get('accountId')).toBe('9007199254740994');
      expect(config.data.get('file')).toBe(file);
      return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: avatarUrl } };
    });
    const client = new RequestClient({ adapter, responseReturn: 'data' });
    client.addResponseInterceptor(defaultResponseInterceptor({
      codeField: 'code', dataField: 'data', successCode: 200,
    }));
    request.upload.mockImplementationOnce(client.upload);

    await expect(uploadAdminAccountAvatar({
      workspaceId: '9007199254740993', accountId: '9007199254740994',
    }, file)).resolves.toBe(avatarUrl);
    expect(adapter).toHaveBeenCalledOnce();
    expect(adapter.mock.calls[0]?.[0].url).toBe('/account/admin/platformAccount/uploadAvatar');
    expect(request.post).not.toHaveBeenCalled();
  });

  it('uses physical page/size and preserves Workspace and user IDs as strings', async () => {
    const controller = new AbortController();
    await listAdminPlatformAccounts({
      page: 5,
      size: 20,
      workspaceId: '9007199254740993',
      createUserId: '9007199254740994',
      platformKey: 'douyin',
      query: '运营',
      authStatus: 'configured',
    }, controller.signal);
    expect(request.get).toHaveBeenCalledWith('/account/admin/platformAccount/page', {
      params: {
        page: 5,
        size: 20,
        workspaceId: '9007199254740993',
        createUserId: '9007199254740994',
        platformKey: 'douyin',
        query: '运营',
        authStatus: 'configured',
      },
      signal: controller.signal,
    });
  });

  it('targets the same explicit Workspace/account for detail and audited CAS save', async () => {
    await getAdminPlatformAccount({
      workspaceId: '11',
      accountId: '9007199254740993',
    });
    await saveAdminPlatformAccount({
      workspaceId: '11',
      accountId: '9007199254740993',
      expectedVersion: '9007199254740994',
      name: '新名称',
      authorName: null,
    });
    expect(request.get).toHaveBeenCalledWith('/account/admin/platformAccount/detail', {
      params: { workspaceId: '11', accountId: '9007199254740993' },
      signal: undefined,
    });
    expect(request.post).toHaveBeenCalledWith('/account/admin/platformAccount/saveRecord', {
      workspaceId: '11',
      accountId: '9007199254740993',
      expectedVersion: '9007199254740994',
      name: '新名称',
      authorName: null,
    });
  });
});
