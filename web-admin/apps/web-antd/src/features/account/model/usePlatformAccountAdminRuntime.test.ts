import type { App } from 'vue';
import type { AdminPlatformAccountDetail } from '../api/platform-account-admin.api';

import { createApp } from 'vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { usePlatformAccountAdminRuntime } from './usePlatformAccountAdminRuntime';

const api = vi.hoisted(() => ({
  permissions: vi.fn(),
  list: vi.fn(),
  detail: vi.fn(),
  save: vi.fn(),
  upload: vi.fn(),
  platforms: vi.fn(),
  platform: vi.fn(),
}));
vi.mock('#/features/admin', () => ({ getCurrentAdminPermissions: api.permissions }));
vi.mock('../api/platform-account-admin.api', () => ({
  listAdminPlatformAccounts: api.list,
  getAdminPlatformAccount: api.detail,
  saveAdminPlatformAccount: api.save,
  uploadAdminAccountAvatar: api.upload,
}));
vi.mock('../api/social-platform.api', () => ({
  listSocialPlatforms: api.platforms,
  getSocialPlatform: api.platform,
}));

function account(
  overrides: Partial<AdminPlatformAccountDetail> = {},
): AdminPlatformAccountDetail {
  return {
    id: '9007199254740993', workspaceId: '11', createUserId: '9', updateUserId: null,
    platformKey: 'douyin', platformName: '抖音', platformLogoUrl: null, name: '原名称',
    avatarUrl: null, supportedContentTypes: ['video'], publishStatistics: null,
    externalAccountId: 'reported', authorName: null, identityBinding: 'userReported',
    authStatus: 'unconfigured', status: 'active', version: '9007199254740994',
    createTime: null, updateTime: null, identityVersion: 2, authVersion: 3,
    verifiedExternalIdentity: null, scopes: [], authExpiresAt: null,
    credentialConfigured: false, profile: null, connectionParameters: null, connection: null, ...overrides,
  };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}
async function settle() {
  for (let index = 0; index < 8; index++) await Promise.resolve();
}
const apps: App[] = [];
function mountedRuntime(initialPlatformKey = '', detailOnly = false) {
  let runtime!: ReturnType<typeof usePlatformAccountAdminRuntime>;
  const app = createApp({
    setup() {
      runtime = usePlatformAccountAdminRuntime(initialPlatformKey, '', { detailOnly });
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  apps.push(app);
  return runtime;
}
function grant(...keys: string[]) {
  api.permissions.mockResolvedValue({
    userId: '9',
    permissions: keys.map((key) => ({ key, name: key })),
  });
}
beforeEach(() => {
  vi.resetAllMocks();
  grant('socialPlatform.account.read', 'socialPlatform.account.edit');
  api.list.mockResolvedValue({ records: [], totalCount: 0 });
  api.platforms.mockResolvedValue({ records: [], totalCount: 0 });
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
});

describe('cross Workspace account administration', () => {
  it('saves an editable profile and only account overrides while preserving hidden preferences', async () => {
    const runtime = mountedRuntime('', true);
    await settle();
    const target = account({ preferredContentTypes: [], platformDeclaredContentTypes: ['article', 'image'], profile: {
      workspaceId: '11', accountId: account().id, identityVersion: 2, profileVersion: 4, schemaVersion: 3, source: 'userConfirmed',
      profile: { positioning: '旧定位', domain: '', topics: [], audience: '', languageTag: '', writingPersona: '', writingStyle: '', visualStyle: '', constraints: null,
        contentDefaults: { image: { imageCount: 5 } }, mediaPreferences: { code: { languages: ['Java'] } } },
      platformContentDefaults: { image: { imageCount: 3, canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 } } },
    } });
    api.detail.mockResolvedValue(target);
    await runtime.openDetail(target, 'edit');
    runtime.form.profile.positioning = '新定位';
    expect(target.profile?.profile?.positioning).toBe('旧定位');
    api.save.mockRejectedValueOnce(new Error('版本冲突'));
    await runtime.submit();
    expect(api.save.mock.lastCall?.[0].preferences).toMatchObject({
      expectedIdentityVersion: 2, expectedProfileVersion: 4, preferredContentTypes: null,
      profile: { positioning: '新定位', contentDefaults: { image: { imageCount: 5 } }, mediaPreferences: { code: { languages: ['Java'] } } },
    });
    expect(api.save.mock.lastCall?.[0].preferences.profile.contentDefaults.image).not.toHaveProperty('canvas');
    expect(api.save.mock.lastCall?.[0]).not.toHaveProperty('reason');
    const remote = structuredClone(target);
    remote.profile!.profile!.positioning = '他人修改';
    remote.profile!.profileVersion = 5;
    api.detail.mockResolvedValue(remote);
    await runtime.reloadDetail();
    expect(runtime.form.profile.positioning).toBe('新定位');
    expect(runtime.detail.value?.profile?.profile?.positioning).toBe('他人修改');
    expect(runtime.reviewRequired.value).toBe(true);
  });

  it('checks avatar files, locks saving during upload, and keeps errors recoverable', async () => {
    const runtime = mountedRuntime('', true);
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    await runtime.uploadAvatar(new File(['svg'], 'bad.svg', { type: 'image/svg+xml' }));
    expect(api.upload).not.toHaveBeenCalled();
    const pending = deferred<string>();
    api.upload.mockReturnValueOnce(pending.promise);
    const file = new File(['fixture'], 'avatar.png', { type: 'image/png' });
    const uploading = runtime.uploadAvatar(file);
    await runtime.submit();
    expect(api.save).not.toHaveBeenCalled();
    expect(runtime.uploading.value).toBe(true);
    expect(api.upload).toHaveBeenCalledWith({ workspaceId: '11', accountId: account().id }, file);
    pending.resolve('https://images.example/avatar.png');
    await uploading;
    expect(runtime.form.avatarUrl).toBe('https://images.example/avatar.png');
    expect(runtime.hasUnsavedChanges.value).toBe(true);
    api.upload.mockRejectedValueOnce(new Error('上传失败'));
    await runtime.uploadAvatar(file);
    expect(runtime.form.avatarUrl).toBe('https://images.example/avatar.png');
    expect(runtime.uploading.value).toBe(false);
    expect(runtime.detailError.value).toBe('上传失败');
  });

  it.each([
    [{ code: 400, message: '图片内容无法识别，请选择有效的图片' }, '图片内容无法识别，请选择有效的图片'],
    [{ code: 500, message: '' }, '账号维护请求未完成，请重试。'],
    [null, '账号维护请求未完成，请重试。'],
  ])('keeps avatar upload failures readable and preserves the current draft (%j)', async (error, expected) => {
    const runtime = mountedRuntime('', true);
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    runtime.form.avatarUrl = 'https://images.example/previous.png';
    api.upload.mockRejectedValueOnce(error);

    await runtime.uploadAvatar(new File(['avatar'], 'avatar.png', { type: 'image/png' }));

    expect(runtime.detailError.value).toBe(expected);
    expect(runtime.form.avatarUrl).toBe('https://images.example/previous.png');
    expect(runtime.uploading.value).toBe(false);
    expect(api.save).not.toHaveBeenCalled();
  });

  it('opens direct account details without loading the list or platform directory', async () => {
    grant('socialPlatform.account.read', 'socialPlatform.read');
    const runtime = mountedRuntime('', true);
    await settle();
    expect(api.list).not.toHaveBeenCalled();
    expect(api.platforms).not.toHaveBeenCalled();
    const target = account();
    api.detail.mockResolvedValue(target);
    await runtime.openDetail({ id: target.id, workspaceId: target.workspaceId });
    expect(api.detail).toHaveBeenCalledWith({ workspaceId: '11', accountId: target.id }, expect.any(AbortSignal));
    expect(runtime.detail.value).toEqual(target);
    expect(runtime.detailMode.value).toBe('view');
    await runtime.loadPage();
    expect(api.list).not.toHaveBeenCalled();
  });

  it('rejects malformed direct targets and a response from a different workspace', async () => {
    const runtime = mountedRuntime('', true);
    await settle();
    for (const target of [{ id: '', workspaceId: '11' }, { id: '42', workspaceId: '0' }, { id: '1e4', workspaceId: '11' }]) {
      await runtime.openDetail(target);
      expect(runtime.detailError.value).toContain('账号地址无效');
    }
    expect(api.detail).not.toHaveBeenCalled();
    api.detail.mockResolvedValue(account({ workspaceId: '12' }));
    await runtime.openDetail(account());
    expect(runtime.detail.value).toBeNull();
    expect(runtime.detailError.value).toContain('账号详情与请求目标不一致');
  });

  it('returns to the same read-only detail after saving or cancelling edits', async () => {
    const runtime = mountedRuntime('', true);
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    runtime.form.name = '已更新';
    api.save.mockResolvedValue(account({ name: '已更新', version: '9007199254740995' }));
    await runtime.submit();
    expect(runtime.detail.value?.name).toBe('已更新');
    expect(runtime.detailMode.value).toBe('view');
    expect(runtime.detailOpen.value).toBe(true);
    expect(runtime.hasUnsavedChanges.value).toBe(false);
    expect(api.list).not.toHaveBeenCalled();

    await runtime.openDetail(account(), 'edit');
    runtime.form.name = '应放弃的修改';
    runtime.cancelEdit();
    await settle();
    expect(runtime.detailMode.value).toBe('view');
    expect(runtime.detail.value?.name).toBe('原名称');
    expect(runtime.hasUnsavedChanges.value).toBe(false);
    expect(api.save).toHaveBeenCalledTimes(1);
    expect(api.detail).toHaveBeenLastCalledWith({ workspaceId: '11', accountId: account().id }, expect.any(AbortSignal));
  });

  it('keeps the selected page size and rejects pagination outside the service limit', async () => {
    const runtime = mountedRuntime();
    await settle();
    await runtime.loadPage(2, 50);
    expect(runtime.pageSize.value).toBe(50);
    await runtime.loadPage(3);
    expect(api.list).toHaveBeenLastCalledWith(expect.objectContaining({ page: 3, size: 50 }), expect.any(AbortSignal));
    api.list.mockClear();
    await runtime.loadPage(0, 50);
    await runtime.loadPage(1, 101);
    expect(api.list).not.toHaveBeenCalled();
    expect(runtime.listError.value).toContain('每页数量');
  });

  it('does not let catalog permission expose cross Workspace accounts', async () => {
    grant('socialPlatform.read', 'socialPlatform.config.edit');
    const runtime = mountedRuntime();
    await settle();
    expect(runtime.canRead.value).toBe(false);
    expect(api.list).not.toHaveBeenCalled();
    expect(api.platforms).not.toHaveBeenCalled();
  });

  it('sends all filters with current database page and cancels stale page responses', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.workspaceId.value = '9007199254740995';
    runtime.createUserId.value = '9007199254740996';
    runtime.platformKey.value = 'douyin';
    runtime.query.value = ' 工作室 ';
    runtime.authStatus.value = 'configured';
    const old = deferred<{ records: AdminPlatformAccountDetail[]; totalCount: number }>();
    api.list.mockReturnValueOnce(old.promise);
    const oldLoad = runtime.loadPage(4);
    const oldSignal = api.list.mock.lastCall?.[1] as AbortSignal;
    api.list.mockResolvedValueOnce({
      records: [account({ name: '新筛选结果' })], totalCount: 101,
    });
    const latestLoad = runtime.loadPage(1);
    await latestLoad;
    expect(api.list).toHaveBeenLastCalledWith({
      page: 1, size: 20, workspaceId: '9007199254740995',
      createUserId: '9007199254740996', platformKey: 'douyin',
      query: '工作室', authStatus: 'configured',
    }, expect.any(AbortSignal));
    expect(oldSignal.aborted).toBe(true);
    old.resolve({ records: [account({ name: '迟到结果' })], totalCount: 9 });
    await oldLoad;
    expect(runtime.records.value[0]?.name).toBe('新筛选结果');
    expect(runtime.total.value).toBe(101);
    expect(runtime.page.value).toBe(1);
  });

  it('accepts the X platform key and bounds account keywords to the server contract', async () => {
    const runtime = mountedRuntime();
    await settle();
    api.list.mockClear();
    runtime.platformKey.value = 'x';
    runtime.query.value = 'a'.repeat(100);
    await runtime.loadPage(1);
    expect(api.list).toHaveBeenCalledWith(expect.objectContaining({
      platformKey: 'x', query: 'a'.repeat(100),
    }), expect.any(AbortSignal));
    runtime.query.value = 'a'.repeat(101);
    await runtime.loadPage(1);
    expect(api.list).toHaveBeenCalledTimes(1);
    expect(runtime.listError.value).toBe('搜索关键词最多 100 个字符。');
  });

  it('resolves only the latest explicitly selected Workspace/account detail', async () => {
    const runtime = mountedRuntime();
    await settle();
    const old = deferred<AdminPlatformAccountDetail>();
    api.detail.mockReturnValueOnce(old.promise);
    const oldDetail = runtime.openDetail(account({ workspaceId: '11' }), 'edit');
    api.detail.mockResolvedValueOnce(account({ workspaceId: '12', name: '目标账号' }));
    await runtime.openDetail(account({ workspaceId: '12' }), 'edit');
    old.resolve(account({ workspaceId: '11', name: '旧空间账号' }));
    await oldDetail;
    expect(runtime.detail.value?.workspaceId).toBe('12');
    expect(runtime.form.name).toBe('目标账号');
  });

  it('saves only names under the freshly read target/version, ignoring injected identities', async () => {
    const runtime = mountedRuntime();
    await settle();
    const target = account();
    api.detail.mockResolvedValue(target);
    await runtime.openDetail(target, 'edit');
    Object.assign(runtime.form, {
      name: ' 新名称 ', authorName: ' 新署名 ',
      workspaceId: '999', accountId: '888', platformKey: 'wechat_mp',
      secret: 'transient',
    });
    api.save.mockResolvedValue(account({ name: '新名称' }));
    await runtime.submit();
    expect(api.save).toHaveBeenCalledWith({
      workspaceId: '11', accountId: '9007199254740993',
      expectedVersion: '9007199254740994',
      name: '新名称', authorName: '新署名',
    });
    expect(runtime.detailOpen.value).toBe(false);
    expect(runtime.success.value).toBe('账号资料与创作偏好已保存。');
  });

  it('retries a failed detail read with the original explicit target', async () => {
    const runtime = mountedRuntime();
    await settle();
    api.detail.mockRejectedValueOnce(new Error('暂时无法读取'));
    await runtime.openDetail(account({ workspaceId: '12' }), 'edit');
    expect(runtime.detail.value).toBeNull();
    api.detail.mockResolvedValueOnce(account({ workspaceId: '12' }));
    await runtime.reloadDetail();
    expect(api.detail).toHaveBeenLastCalledWith({
      workspaceId: '12', accountId: '9007199254740993',
    }, expect.any(AbortSignal));
    expect(runtime.detail.value?.workspaceId).toBe('12');
  });

  it('preserves user edits on a CAS failure and never grants write from read only', async () => {
    const runtime = mountedRuntime();
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    runtime.form.name = '待保存';
    api.save.mockRejectedValue(new Error('版本冲突'));
    await runtime.submit();
    expect(runtime.detailError.value).toBe('版本冲突');
    expect(runtime.detailOpen.value).toBe(true);
    expect(runtime.form.name).toBe('待保存');
    grant('socialPlatform.account.read');
    await runtime.initialize();
    await settle();
    await runtime.submit();
    expect(api.save).toHaveBeenCalledTimes(1);
    expect(runtime.canEdit.value).toBe(false);
  });

  it('preserves unchanged avatars and supports an explicit clear under the freshly read CAS', async () => {
    const runtime = mountedRuntime();
    await settle();
    const target = account({ avatarUrl: 'https://example.test/avatar.png' });
    api.detail.mockResolvedValue(target);
    await runtime.openDetail(target, 'edit');
    expect(runtime.form.avatarUrl).toBe('https://example.test/avatar.png');
    api.save.mockRejectedValue(new Error('版本冲突'));
    await runtime.submit();
    expect(api.save.mock.lastCall?.[0]).not.toHaveProperty('avatarUrl');
    expect(runtime.form.avatarUrl).toBe(target.avatarUrl);
    runtime.form.avatarUrl = '';
    await runtime.submit();
    expect(api.save.mock.lastCall?.[0]).toMatchObject({
      workspaceId: target.workspaceId, accountId: target.id,
      expectedVersion: target.version, avatarUrl: '',
    });
  });

  it('preserves avatar edits on CAS failure and clears detail state when closed', async () => {
    const runtime = mountedRuntime();
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    runtime.form.avatarUrl = ' https://example.test/new-avatar.png ';
    runtime.detailTab.value = 'publish';
    api.save.mockRejectedValue(new Error('版本冲突'));
    await runtime.submit();
    expect(api.save.mock.lastCall?.[0]).toMatchObject({
      avatarUrl: 'https://example.test/new-avatar.png', expectedVersion: '9007199254740994',
    });
    expect(runtime.form.avatarUrl).toBe(' https://example.test/new-avatar.png ');
    runtime.closeDetail();
    expect(runtime.detail.value).toBeNull();
    expect(runtime.detailOpen.value).toBe(false);
    expect(runtime.detailTab.value).toBe('basic');
    expect(runtime.form.avatarUrl).toBe('');
    const next = account({ workspaceId: '12', avatarUrl: 'assets/images/avatar.png' });
    api.detail.mockResolvedValueOnce(next);
    await runtime.openDetail(next);
    expect(runtime.form.avatarUrl).toBe('assets/images/avatar.png');
    expect(runtime.detail.value?.workspaceId).toBe('12');
    expect(runtime.detailMode.value).toBe('view');
  });

  it('bounds avatar address without submitting a partial maintenance request', async () => {
    const runtime = mountedRuntime();
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    runtime.form.avatarUrl = 'a'.repeat(2049);
    await runtime.submit();
    expect(api.save).not.toHaveBeenCalled();
    expect(runtime.detailError.value).toBe('头像地址最多 2048 字符。');
  });

  it('bounds remote platform searches to one page and ignores responses after unmount', async () => {
    grant('socialPlatform.account.read', 'socialPlatform.read');
    const runtime = mountedRuntime();
    await settle();
    await runtime.loadPlatformOptions(' 未列于首屏的平台 ');
    expect(api.platforms).toHaveBeenLastCalledWith({
      page: 1, pageSize: 20, query: '未列于首屏的平台',
    }, expect.any(AbortSignal));
    const pending = deferred<{ records: AdminPlatformAccountDetail[]; totalCount: number }>();
    api.list.mockReturnValueOnce(pending.promise);
    const load = runtime.loadPage(2);
    const signal = api.list.mock.lastCall?.[1] as AbortSignal;
    apps.pop()?.unmount();
    pending.resolve({ records: [account()], totalCount: 1 });
    await load;
    expect(signal.aborted).toBe(true);
    expect(runtime.records.value).toEqual([]);
  });

  it('preserves edits and the selected tab during a conflict reload, then requires explicit review', async () => {
    const runtime = mountedRuntime();
    await settle();
    api.detail.mockResolvedValue(account());
    await runtime.openDetail(account(), 'edit');
    runtime.form.name = '本次名称';
    runtime.detailTab.value = 'defaults';
    api.save.mockRejectedValueOnce(new Error('版本冲突'));
    await runtime.submit();
    api.detail.mockResolvedValueOnce(account({ name: '其他成员名称', version: '9007199254740995' }));
    await runtime.reloadDetail();
    expect(runtime.detail.value?.name).toBe('其他成员名称');
    expect(runtime.form.name).toBe('本次名称');
    expect(runtime.detailTab.value).toBe('defaults');
    expect(runtime.reviewRequired.value).toBe(true);
    await runtime.submit();
    expect(api.save).toHaveBeenCalledTimes(1);
    runtime.confirmLatestVersion();
    api.save.mockResolvedValueOnce(account({ name: '本次名称', version: '9007199254740996' }));
    await runtime.submit();
    expect(api.save).toHaveBeenLastCalledWith(expect.objectContaining({
      name: '本次名称', expectedVersion: '9007199254740995',
    }));
  });
});
