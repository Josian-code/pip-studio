import type { App } from 'vue';
import type { SocialPlatform } from '../api/social-platform.api';

import { createApp, nextTick } from 'vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { createPlatformConnectionMethod } from '../lib/platform-connection-config';
import { useSocialPlatformCatalogRuntime } from './useSocialPlatformCatalogRuntime';

const api = vi.hoisted(() => ({
  permissions: vi.fn(),
  list: vi.fn(),
  scenes: vi.fn(),
  save: vi.fn(),
  get: vi.fn(),
  capabilities: vi.fn(),
  query: {} as Record<string, string>,
  replace: vi.fn(),
}));
vi.mock('vue-router', async () => {
  const { reactive } = await import('vue');
  api.query = reactive(api.query);
  return {
    useRoute: () => ({ query: api.query, params: { platformKey: 'douyin' } }),
    useRouter: () => ({ replace: api.replace }),
  };
});
vi.mock('#/features/admin', () => ({ getCurrentAdminPermissions: api.permissions }));
vi.mock('../api/social-platform.api', () => ({
  listSocialPlatforms: api.list,
  listSocialPlatformScenes: api.scenes,
  saveSocialPlatform: api.save,
  getSocialPlatform: api.get,
  controlSocialPlatformCapabilities: api.capabilities,
  saveSocialPlatformScene: vi.fn(),
}));
vi.mock('../api/platform-config-package.api', () => ({
  getPlatformConfigImportResult: vi.fn(),
  importPlatformConfigPackage: vi.fn(),
  previewPlatformConfigPackage: vi.fn(),
}));

function platform(): SocialPlatform {
  return {
    id: '20', platformKey: 'douyin', name: '抖音', status: 'active',
    allowAddAccount: true, allowPrepare: false, allowSubmit: false,
    officialSite: null, documentationUrl: null, serviceRegion: null,
    description: null, logoUrl: null, disabledReason: null,
    connectionConfig: { schemaVersion: 1, methods: [createPlatformConnectionMethod('token')] },
    disabledImpactJson: null, catalogStage: 'recordable', version: '9007199254740993',
    openSceneCount: 0, deliveryModeCount: 0, affectedAccountCount: 500,
    supportedContentTypes: [], publishStatistics: null,
    activeRuleVersion: null, lastVerificationTime: null, alertCount: 0,
    verificationStatus: 'unverified', lastOfficialEvidenceTime: null,
    lastIntegrationVerificationTime: null, runtimeStatus: 'unknown',
    effectiveCapabilityStatus: 'blocked', effectiveCapabilityReason: null,
  };
}
const apps: App[] = [];
function mountedRuntime(options: { detailOnly?: boolean } = {}) {
  let runtime!: ReturnType<typeof useSocialPlatformCatalogRuntime>;
  const app = createApp({
    setup() {
      runtime = useSocialPlatformCatalogRuntime(options);
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  apps.push(app);
  return runtime;
}
async function settle() {
  for (let index = 0; index < 8; index++) await Promise.resolve();
}
function grant(...keys: string[]) {
  api.permissions.mockResolvedValue({
    userId: '9',
    permissions: keys.map((key) => ({ key, name: key })),
  });
}
beforeEach(() => {
  vi.resetAllMocks();
  Object.keys(api.query).forEach((key) => delete api.query[key]);
  grant('socialPlatform.read', 'socialPlatform.config.edit');
  api.list.mockResolvedValue({ records: [], totalCount: 0 });
  api.scenes.mockResolvedValue({ records: [], totalCount: 0 });
  api.save.mockResolvedValue(platform());
  api.capabilities.mockResolvedValue(platform());
});
afterEach(() => apps.splice(0).forEach((app) => app.unmount()));

describe('platform directory connection editing', () => {
  it('opens a detail URL directly without querying the list', async () => {
    api.get.mockResolvedValue(platform());
    const runtime = mountedRuntime({ detailOnly: true });
    await settle();
    expect(api.get).toHaveBeenCalledWith('douyin');
    expect(api.list).not.toHaveBeenCalled();
    expect(runtime.selectedPlatform.value?.platformKey).toBe('douyin');
  });

  it('saves ordinary metadata without a user-entered reason or disabling reason', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.openPlatformEditor(platform());
    runtime.platformForm.name = '抖音更新';
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenCalledWith(expect.objectContaining({ name: '抖音更新', reason: undefined }));
    expect(api.save.mock.lastCall?.[0]).not.toHaveProperty('disabledReason');
  });

  it('keeps the selected page size and filters when reloading after a save', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.searchText.value = 'douyin';
    runtime.statusFilter.value = 'active';
    await runtime.loadCatalog(2, 10);
    expect(api.list).toHaveBeenLastCalledWith(expect.objectContaining({
      page: 2, pageSize: 10, query: 'douyin', status: 'active',
    }));
    expect(runtime.pageSize.value).toBe(10);
    runtime.openPlatformEditor(platform());
    runtime.platformForm.reason = '核对资料';
    await runtime.submitPlatformEditor();
    expect(api.list).toHaveBeenLastCalledWith(expect.objectContaining({
      page: 2, pageSize: 10, query: 'douyin', status: 'active',
    }));
  });

  it('omits connection metadata without integration permission, preserving the stored definition', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.openPlatformEditor(platform());
    runtime.platformForm.name = '新的平台名称';
    runtime.platformForm.reason = '核对名称';
    runtime.platformForm.connectionConfig = platform().connectionConfig!;
    runtime.platformForm.connectionConfig!.methods[0]!.displayName = '不应写入';
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenCalledWith(expect.objectContaining({
      name: '新的平台名称', expectedVersion: '9007199254740993',
    }));
    expect(api.save.mock.lastCall?.[0]).not.toHaveProperty('connectionConfig');
  });

  it('keeps connection definition editing out of ordinary metadata even with integration permission', async () => {
    grant('socialPlatform.read', 'socialPlatform.config.edit', 'socialPlatform.integration.edit');
    const runtime = mountedRuntime();
    await settle();
    runtime.openPlatformEditor(platform());
    runtime.platformForm.reason = '按官方参数维护';
    runtime.platformForm.connectionConfig = platform().connectionConfig!;
    const method = runtime.platformForm.connectionConfig.methods[0]!;
    method.fields[0]!.secret = false;
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenCalledWith(expect.objectContaining({ reason: '按官方参数维护' }));
    expect(api.save.mock.lastCall?.[0]).not.toHaveProperty('connectionConfig');
  });

  it('saves the one-character X platform key through the metadata editor', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.openPlatformEditor({ ...platform(), platformKey: 'x', name: 'X' });
    runtime.platformForm.reason = '核对 X 平台目录';
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenCalledWith(expect.objectContaining({
      platformKey: 'x', name: 'X',
    }));
  });

  it('keeps a new platform and its connection definitions disabled until account records are explicitly opened', async () => {
    grant('socialPlatform.read', 'socialPlatform.config.edit', 'socialPlatform.integration.edit');
    const runtime = mountedRuntime();
    await settle();
    runtime.openPlatformEditor();
    runtime.platformForm.platformKey = 'new_platform';
    runtime.platformForm.name = '新平台';
    runtime.platformForm.integrationStrategy = 'recordOnly';
    runtime.platformForm.connectionConfig = {
      schemaVersion: 1, methods: [createPlatformConnectionMethod('token')],
    };
    runtime.platformForm.reason = '登记平台及连接参数';
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenCalledWith(expect.objectContaining({
      platformKey: 'new_platform', status: 'disabled',
      allowAddAccount: false, allowPrepare: false, allowSubmit: false,
      expectedVersion: null, integrationStrategy: 'recordOnly',
    }));
    expect(api.save.mock.lastCall?.[0]).not.toHaveProperty('connectionConfig');
    expect(api.capabilities).not.toHaveBeenCalled();
  });

  it('opens disabled platforms at recordable and submits account recording only after explicit choices', async () => {
    const disabled = {
      ...platform(), platformKey: 'new_platform', status: 'disabled' as const,
      catalogStage: 'preparing' as const, allowAddAccount: false,
    };
    const runtime = mountedRuntime();
    await settle();
    runtime.openCapabilityEditor(disabled);
    expect(runtime.capabilityForm).toMatchObject({
      platformKey: 'new_platform', catalogStage: 'recordable',
      allowAddAccount: false, allowPrepare: false, allowSubmit: false,
      expectedVersion: '9007199254740993', reason: '',
    });
    await runtime.submitCapabilityEditor();
    expect(api.capabilities).not.toHaveBeenCalled();
    expect(runtime.capabilityEditorError.value).toBe('变更原因不能为空。');

    const opened = { ...disabled, status: 'active' as const, catalogStage: 'recordable' as const, allowAddAccount: true };
    api.capabilities.mockResolvedValue(opened);
    api.list.mockResolvedValue({ records: [opened], totalCount: 1 });
    runtime.capabilityForm.allowAddAccount = true;
    runtime.capabilityForm.reason = ' 开放账号画像和连接参数配置 ';
    await runtime.submitCapabilityEditor();
    expect(api.capabilities).toHaveBeenCalledWith({
      platformKey: 'new_platform', catalogStage: 'recordable',
      allowAddAccount: true, allowPrepare: false, allowSubmit: false,
      expectedVersion: '9007199254740993', disabledReason: null,
      reason: '开放账号画像和连接参数配置',
    });
    expect(runtime.capabilityEditorOpen.value).toBe(false);
    expect(runtime.selectedPlatform.value).toEqual(opened);
  });

  it.each([
    { status: 'active' as const, catalogStage: 'preparing' as const, allowPrepare: false, allowSubmit: false },
    { status: 'disabled' as const, catalogStage: 'connectable' as const, allowPrepare: true, allowSubmit: false },
    { status: 'disabled' as const, catalogStage: 'deliverable' as const, allowPrepare: true, allowSubmit: true },
  ])('preserves existing preparation and delivery settings for $status $catalogStage', async (existing) => {
    const runtime = mountedRuntime();
    await settle();
    runtime.openCapabilityEditor({ ...platform(), ...existing });
    expect(runtime.capabilityForm).toMatchObject({
      catalogStage: existing.catalogStage,
      allowPrepare: existing.allowPrepare, allowSubmit: existing.allowSubmit,
    });
    expect(api.capabilities).not.toHaveBeenCalled();
  });

  it('applies a platform link filter before the first physical page request', async () => {
    api.query.platformKey = 'douyin';
    api.query.tab = 'user-accounts';
    const runtime = mountedRuntime();
    await settle();
    expect(api.list).toHaveBeenCalledWith(expect.objectContaining({
      page: 1, pageSize: 20, query: 'douyin',
    }));
    expect(runtime.activeTab.value).toBe('catalog');
  });

  it('updates same-page platform links and opens governance through the existing catalog', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.activeTab.value = 'adapters';
    api.query.platformKey = 'x';
    api.query.tab = 'governance';
    await nextTick();
    await settle();
    expect(api.list).toHaveBeenLastCalledWith(expect.objectContaining({
      page: 1, pageSize: 20, query: 'x',
    }));
    expect(runtime.activeTab.value).toBe('catalog');
  });

  it('switches the exact account target when a fuzzy directory query also matches the old platform', async () => {
    grant('socialPlatform.read', 'socialPlatform.account.read');
    const oldPlatform = { ...platform(), platformKey: 'xiaohongshu', name: '小红书' };
    api.query.platformKey = 'xiaohongshu';
    api.query.tab = 'user-accounts';
    api.list.mockResolvedValueOnce({ records: [oldPlatform], totalCount: 1 });
    const runtime = mountedRuntime();
    await settle();
    expect(runtime.selectedPlatform.value?.platformKey).toBe('xiaohongshu');
    const nextPlatform = { ...platform(), platformKey: 'x', name: 'X' };
    let resolvePage!: (value: { records: SocialPlatform[]; totalCount: number }) => void;
    api.list.mockReturnValueOnce(new Promise((resolve) => { resolvePage = resolve; }));
    api.query.platformKey = 'x';
    await nextTick();
    expect(runtime.selectedPlatform.value).toBeNull();
    expect(runtime.accountPlatformKey.value).toBe('x');
    resolvePage({ records: [oldPlatform, nextPlatform], totalCount: 2 });
    await settle();
    expect(runtime.selectedPlatform.value?.platformKey).toBe('x');
    expect(runtime.accountPlatformKey.value).toBe('x');
  });

  it('retains ordinary drafts after reloading a conflicting platform and waits for version review', async () => {
    const runtime = mountedRuntime();
    await settle();
    runtime.openPlatformEditor(platform());
    runtime.platformForm.name = '本次名称';
    runtime.platformForm.reason = '核对运营平台名称';
    api.save.mockRejectedValueOnce(new Error('版本冲突'));
    await runtime.submitPlatformEditor();
    api.get.mockResolvedValue({ ...platform(), name: '其他管理员名称', version: '9007199254740994' });
    await runtime.reloadPlatformEditor();
    expect(runtime.platformForm.name).toBe('本次名称');
    expect(runtime.platformEditorLatest.value?.name).toBe('其他管理员名称');
    expect(runtime.platformEditorReviewRequired.value).toBe(true);
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenCalledTimes(1);
    runtime.confirmPlatformEditorLatest();
    api.save.mockResolvedValue({ ...platform(), name: '本次名称', version: '9007199254740995' });
    await runtime.submitPlatformEditor();
    expect(api.save).toHaveBeenLastCalledWith(expect.objectContaining({
      expectedVersion: '9007199254740994', name: '本次名称',
    }));
  });
});
