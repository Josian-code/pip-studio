import type { App } from 'vue';
import type { SocialPlatform } from '../api/social-platform.api';

import { computed, createApp, nextTick, ref } from 'vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { createPlatformConnectionMethod } from '../lib/platform-connection-config';
import { initializePlatformContentDefaults } from '../lib/platform-content-defaults';
import { usePlatformConfigurationRuntime } from './usePlatformConfigurationRuntime';

const api = vi.hoisted(() => ({ get: vi.fn(), connection: vi.fn(), content: vi.fn() }));
vi.mock('../api/social-platform.api', () => ({
  getSocialPlatform: api.get,
  saveSocialPlatformConnectionConfig: api.connection,
  saveSocialPlatformContent: api.content,
}));
function platform(key = 'douyin', version = '12'): SocialPlatform {
  return {
    id: '20', platformKey: key, name: '抖音', status: 'active',
    sortOrder: 10, declaredContentTypes: ['image', 'video'], contentDefaults: { image: { imageCount: 3 } },
    allowAddAccount: true, allowPrepare: false, allowSubmit: false,
    officialSite: null, documentationUrl: null, serviceRegion: null, description: null,
    logoUrl: null, disabledReason: null, disabledImpactJson: null, catalogStage: 'recordable',
    connectionConfig: { schemaVersion: 1, methods: [createPlatformConnectionMethod('token')] },
    version, openSceneCount: 0, deliveryModeCount: 0, affectedAccountCount: 6,
    supportedContentTypes: [], publishStatistics: null, activeRuleVersion: null,
    lastVerificationTime: null, alertCount: 0, verificationStatus: 'unverified',
    lastOfficialEvidenceTime: null, lastIntegrationVerificationTime: null,
    runtimeStatus: 'unknown', effectiveCapabilityStatus: 'blocked', effectiveCapabilityReason: null,
  };
}
const apps: App[] = [];
function mount(permissions = { edit: true, integration: true }) {
  const target = ref<SocialPlatform | null>(platform());
  const saved = vi.fn((value: SocialPlatform) => { target.value = value; });
  let runtime!: ReturnType<typeof usePlatformConfigurationRuntime>;
  const app = createApp({
    setup() {
      runtime = usePlatformConfigurationRuntime(
        computed(() => target.value),
        computed(() => permissions.edit),
        computed(() => permissions.integration),
        saved,
      );
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  apps.push(app);
  return { target, saved, runtime };
}
afterEach(() => apps.splice(0).forEach((app) => app.unmount()));
beforeEach(() => vi.resetAllMocks());

describe('independent platform configuration', () => {
  it('initializes partial platform values without dirtying the page and saves only selected forms', async () => {
    const { runtime } = mount();
    expect(runtime.content.defaults.image?.canvas).toEqual({ mode: 'ratio', ratioWidth: 16, ratioHeight: 9 });
    expect(runtime.content.defaults.video?.durationSeconds).toBe(60);
    expect(runtime.contentDirty.value).toBe(false);
    runtime.content.types = ['image'];
    runtime.content.defaults.image!.imageCount = 7;
    api.content.mockResolvedValue({ ...platform(), declaredContentTypes: ['image'],
      contentDefaults: initializePlatformContentDefaults(['image'], runtime.content.defaults) });
    await runtime.saveContent();
    expect(api.content.mock.lastCall?.[0].contentDefaults).toEqual({
      image: { canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 }, imageCount: 7 },
    });
    expect(runtime.contentDirty.value).toBe(false);
  });

  it('saves only content fields and keeps the connection draft at the returned version', async () => {
    const { runtime } = mount();
    runtime.connectionConfig.value.methods[0]!.description = '仍在编辑连接用途';
    runtime.content.defaults.image = { imageCount: 5 };
    runtime.content.reason = '调整建议张数';
    api.content.mockResolvedValue({ ...platform(), version: '13', contentDefaults: { image: { imageCount: 5 } } });
    await runtime.saveContent();
    await nextTick();
    expect(api.content).toHaveBeenCalledWith({
      platformKey: 'douyin', expectedVersion: '12', reason: '调整建议张数',
      declaredContentTypes: ['image', 'video'], contentDefaults: initializePlatformContentDefaults(['image', 'video'], { image: { imageCount: 5 } }),
    });
    expect(runtime.connectionConfig.value.methods[0]?.description).toBe('仍在编辑连接用途');
    expect(runtime.connectionDirty.value).toBe(true);
    runtime.connectionReason.value = '完善连接用途';
    api.connection.mockResolvedValue({
      ...platform(), version: '14', connectionConfig: runtime.connectionConfig.value,
      contentDefaults: { image: { imageCount: 5 } },
    });
    await runtime.saveConnection();
    expect(api.connection).toHaveBeenCalledWith(expect.objectContaining({ expectedVersion: '13' }));
    expect(api.connection.mock.lastCall?.[0]).not.toHaveProperty('name');
    expect(api.connection.mock.lastCall?.[0]).not.toHaveProperty('contentDefaults');
  });

  it('preserves a conflicting draft and requires review before adopting the latest version', async () => {
    const { runtime, target } = mount();
    runtime.content.defaults.image = { imageCount: 5 };
    runtime.content.reason = '本次建议';
    api.content.mockRejectedValueOnce(new Error('版本冲突'));
    await runtime.saveContent();
    expect(runtime.content.defaults.image?.imageCount).toBe(5);
    api.get.mockResolvedValue({ ...platform(), version: '15', contentDefaults: { image: { imageCount: 7 } } });
    await runtime.reloadLatest();
    await nextTick();
    expect(target.value?.contentDefaults?.image?.imageCount).toBe(7);
    expect(runtime.content.defaults.image?.imageCount).toBe(5);
    expect(runtime.contentReviewRequired.value).toBe(true);
    await runtime.saveContent();
    expect(api.content).toHaveBeenCalledTimes(1);
    runtime.confirmLatest('content');
    api.content.mockResolvedValue({ ...platform(), version: '16', contentDefaults: { image: { imageCount: 5 } } });
    await runtime.saveContent();
    expect(api.content).toHaveBeenLastCalledWith(expect.objectContaining({ expectedVersion: '15' }));
  });

  it('does not write with missing region permissions', async () => {
    const { runtime } = mount({ edit: true, integration: false });
    runtime.connectionReason.value = '没有接入维护职责';
    await runtime.saveConnection();
    expect(api.connection).not.toHaveBeenCalled();
    const denied = mount({ edit: false, integration: true });
    denied.runtime.content.reason = '没有配置维护职责';
    await denied.runtime.saveContent();
    expect(api.content).not.toHaveBeenCalled();
  });

  it('does not apply a late save or read response to another selected platform', async () => {
    const { runtime, target, saved } = mount();
    let resolve!: (value: SocialPlatform) => void;
    api.content.mockReturnValue(new Promise((done) => { resolve = done; }));
    runtime.content.reason = '原平台修改';
    const pending = runtime.saveContent();
    target.value = platform('x', '21');
    await nextTick();
    resolve({ ...platform(), version: '13' });
    await pending;
    expect(saved).not.toHaveBeenCalled();
    expect(runtime.content.reason).toBe('');
    expect(target.value?.platformKey).toBe('x');
  });

  it('keeps absent publication statistics unknown after a read failure', async () => {
    const { runtime, target } = mount();
    api.get.mockRejectedValue(new Error('统计或详情暂不可读取'));
    await runtime.reloadLatest();
    expect(runtime.reloadError.value).toContain('暂不可读取');
    expect(target.value?.publishStatistics).toBeNull();
  });

  it('does not submit a definition that marks token material as a public field', async () => {
    const { runtime } = mount();
    runtime.connectionConfig.value.methods[0]!.fields[0]!.secret = false;
    runtime.connectionReason.value = '检查定义';
    await runtime.saveConnection();
    expect(api.connection).not.toHaveBeenCalled();
    expect(runtime.connectionError.value).toContain('秘密参数');
  });
});
