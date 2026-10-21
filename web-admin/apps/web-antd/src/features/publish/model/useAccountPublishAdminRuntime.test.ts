import type { App } from 'vue';
import type { PublishAccountAdminPage, PublishAccountAdminTarget, PublishAccountRecord } from '../api/publish-account-admin.api';

import { createApp, ref } from 'vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { useAccountPublishAdminRuntime } from './useAccountPublishAdminRuntime';

const api = vi.hoisted(() => ({ records: vi.fn(), attempts: vi.fn() }));
vi.mock('../api/publish-account-admin.api', () => ({
  listAdminAccountPublishRecords: api.records, listAdminAccountPublishAttempts: api.attempts,
}));

function record(overrides: Partial<PublishAccountRecord> = {}): PublishAccountRecord {
  return {
    workspaceId: '11', accountId: '9007199254740993', publishPackageId: '9007199254740994',
    packageVersionId: null, contentItemId: null, planId: null, planTargetId: null,
    attemptId: '9007199254740995', receiptId: null, providerReceiptId: null,
    platformKey: 'wechat_mp', sceneKey: 'wechat_mp.article.draft', contentType: 'article',
    title: '真实草稿作品', packageStatus: 'submitted', attemptStatus: 'succeeded',
    actionType: 'saveDraft', deliveryStatus: 'draftSaved', receiptType: 'draftSaved',
    receiptStatus: 'success', providerStatus: null, failureCategory: null, errorCode: null,
    externalRefPresent: true, createdTime: null, startedTime: null, finishedTime: null, receivedTime: null,
    ...overrides,
  };
}
function deferred() {
  let resolve!: (value: PublishAccountAdminPage) => void;
  const promise = new Promise<PublishAccountAdminPage>((done) => { resolve = done; });
  return { promise, resolve };
}
async function settle() {
  for (let index = 0; index < 8; index++) await Promise.resolve();
}
const apps: App[] = [];
function mountedRuntime(initialTarget: PublishAccountAdminTarget | null = {
  workspaceId: '11', accountId: '9007199254740993',
}) {
  const target = ref(initialTarget);
  let runtime!: ReturnType<typeof useAccountPublishAdminRuntime>;
  const app = createApp({
    setup() {
      runtime = useAccountPublishAdminRuntime(target);
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  apps.push(app);
  return { runtime, target };
}
beforeEach(() => {
  vi.resetAllMocks();
  api.records.mockResolvedValue({ records: [], totalCount: 0 });
  api.attempts.mockResolvedValue({ records: [], totalCount: 0 });
});
afterEach(() => apps.splice(0).forEach((app) => app.unmount()));

describe('account publication read pagination', () => {
  it('queries one physical page with string IDs and preserves the genuine delivery evidence', async () => {
    api.records.mockResolvedValueOnce({ records: [record()], totalCount: 45 });
    const { runtime } = mountedRuntime();
    await settle();
    expect(api.records).toHaveBeenCalledWith({
      workspaceId: '11', accountId: '9007199254740993', page: 1, size: 20,
    }, expect.any(AbortSignal));
    expect(runtime.records.value[0]?.deliveryStatus).toBe('draftSaved');
    expect(runtime.records.value[0]?.providerStatus).toBeNull();
    api.records.mockResolvedValueOnce({ records: [record({ title: '第二页' })], totalCount: 45 });
    await runtime.load(2);
    expect(api.records).toHaveBeenLastCalledWith({
      workspaceId: '11', accountId: '9007199254740993', page: 2, size: 20,
    }, expect.any(AbortSignal));
    expect(runtime.page.value).toBe(2);
    expect(runtime.total.value).toBe(45);
    expect(api.records).toHaveBeenCalledTimes(2);
  });

  it('clears the former Workspace immediately and ignores a late response for the same account ID', async () => {
    const old = deferred();
    api.records.mockReturnValueOnce(old.promise);
    const { runtime, target } = mountedRuntime();
    const oldSignal = api.records.mock.lastCall?.[1] as AbortSignal;
    api.records.mockResolvedValueOnce({ records: [record({ workspaceId: '12' })], totalCount: 1 });
    target.value = { workspaceId: '12', accountId: '9007199254740993' };
    expect(runtime.records.value).toEqual([]);
    expect(runtime.total.value).toBeNull();
    expect(oldSignal.aborted).toBe(true);
    await settle();
    old.resolve({ records: [record()], totalCount: 88 });
    await settle();
    expect(runtime.records.value[0]?.workspaceId).toBe('12');
    expect(runtime.total.value).toBe(1);
    expect(api.records).toHaveBeenLastCalledWith({
      workspaceId: '12', accountId: '9007199254740993', page: 1, size: 20,
    }, expect.any(AbortSignal));
  });

  it('resets pagination on history mode changes and suppresses the previous page response', async () => {
    const { runtime } = mountedRuntime();
    await settle();
    const old = deferred();
    api.records.mockReturnValueOnce(old.promise);
    const oldLoad = runtime.load(4);
    const oldSignal = api.records.mock.lastCall?.[1] as AbortSignal;
    api.attempts.mockResolvedValueOnce({ records: [record({ title: '历史尝试' })], totalCount: 101 });
    runtime.mode.value = 'attempts';
    expect(runtime.page.value).toBe(1);
    expect(oldSignal.aborted).toBe(true);
    await settle();
    old.resolve({ records: [record({ title: '迟到作品' })], totalCount: 1 });
    await oldLoad;
    expect(runtime.records.value[0]?.title).toBe('历史尝试');
    expect(runtime.total.value).toBe(101);
    expect(api.attempts).toHaveBeenCalledWith({
      workspaceId: '11', accountId: '9007199254740993', page: 1, size: 20,
    }, expect.any(AbortSignal));
  });

  it('keeps failed reads distinct from an empty history and retries the same requested page', async () => {
    const { runtime } = mountedRuntime();
    await settle();
    api.records.mockRejectedValueOnce(new Error('暂时无法读取'));
    await runtime.load(3);
    expect(runtime.error.value).toBe('暂时无法读取');
    expect(runtime.total.value).toBeNull();
    expect(runtime.records.value).toEqual([]);
    api.records.mockResolvedValueOnce({ records: [], totalCount: 0 });
    await runtime.retry();
    expect(api.records).toHaveBeenLastCalledWith(expect.objectContaining({ page: 3, size: 20 }), expect.any(AbortSignal));
    expect(runtime.error.value).toBe('');
    expect(runtime.total.value).toBe(0);
  });

  it('rejects a returned record from a different explicit target', async () => {
    api.records.mockResolvedValueOnce({ records: [record({ accountId: '99' })], totalCount: 1 });
    const { runtime } = mountedRuntime();
    await settle();
    expect(runtime.records.value).toEqual([]);
    expect(runtime.total.value).toBeNull();
    expect(runtime.error.value).toBe('发布记录与当前账号不一致，请重新读取。');
  });

  it('cancels and removes cached history on close and ignores responses after unmount', async () => {
    const { runtime, target } = mountedRuntime();
    await settle();
    const pending = deferred();
    api.records.mockReturnValueOnce(pending.promise);
    const load = runtime.load(2);
    const signal = api.records.mock.lastCall?.[1] as AbortSignal;
    target.value = null;
    expect(signal.aborted).toBe(true);
    expect(runtime.records.value).toEqual([]);
    expect(runtime.total.value).toBeNull();
    apps.pop()?.unmount();
    pending.resolve({ records: [record()], totalCount: 1 });
    await load;
    expect(runtime.records.value).toEqual([]);
    expect(runtime.total.value).toBeNull();
    expect(runtime.loading.value).toBe(false);
  });

  it('does not fall back to a default Workspace or send invalid pagination', async () => {
    const { runtime, target } = mountedRuntime(null);
    await settle();
    expect(api.records).not.toHaveBeenCalled();
    target.value = { workspaceId: 'default', accountId: '9' };
    await settle();
    expect(api.records).not.toHaveBeenCalled();
    expect(runtime.error.value).toContain('明确的工作空间');
    target.value = { workspaceId: '11', accountId: '9' };
    await settle();
    api.records.mockClear();
    await runtime.load(0);
    expect(api.records).not.toHaveBeenCalled();
    expect(runtime.error.value).toContain('有效页码');
  });
});
