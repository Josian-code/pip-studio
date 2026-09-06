import { createApp } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { AdminProfile } from '../../api';
import { useAdminSettingsRuntime } from './useAdminSettingsRuntime';

const api = vi.hoisted(() => ({
  listAdminProfiles: vi.fn(),
  listAdminDependencies: vi.fn(),
  getAdminRetention: vi.fn(),
  getAdminCatalogStatus: vi.fn(),
  listAdminAudit: vi.fn(),
  saveAdminConfig: vi.fn(),
}));
vi.mock('../../api', () => api);
vi.mock('ant-design-vue', () => ({ message: { success: vi.fn() } }));

function deferred<T>() {
  let resolve!: (result: T) => void;
  const promise = new Promise<T>((done) => {
    resolve = done;
  });
  return { promise, resolve };
}
let app: ReturnType<typeof createApp>;
function mount() {
  let runtime!: ReturnType<typeof useAdminSettingsRuntime>;
  app = createApp({
    setup() {
      runtime = useAdminSettingsRuntime();
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  return runtime;
}
afterEach(() => {
  app?.unmount();
  vi.resetAllMocks();
});

describe('settings loading and saving', () => {
  it('does not probe dependencies on entry or apply a stale tab response', async () => {
    const old = deferred<AdminProfile[]>();
    api.listAdminProfiles.mockReturnValue(old.promise);
    api.listAdminDependencies.mockResolvedValue([]);
    const runtime = mount();
    expect(api.listAdminDependencies).not.toHaveBeenCalled();
    expect(api.listAdminAudit).not.toHaveBeenCalled();
    expect(runtime).not.toHaveProperty('audit');
    expect(runtime).not.toHaveProperty('catalog');
    expect(api.getAdminCatalogStatus).not.toHaveBeenCalled();
    runtime.activeTab.value = 'dependencies';
    await runtime.load();
    old.resolve([{ configType: 'heat' } as AdminProfile]);
    await old.promise;
    expect(runtime.profiles.value).toEqual([]);
    expect(runtime.loading.value).toBe(false);
  });

  it('keeps failed drafts open, prevents duplicate saves, and replaces only the saved policy', async () => {
    const profile = {
      profileId: 1,
      configType: 'heat',
      fields: [{}],
      values: {},
    } as AdminProfile;
    api.listAdminProfiles.mockResolvedValue([profile]);
    const runtime = mount();
    await runtime.load();
    runtime.edit(profile);
    api.saveAdminConfig.mockRejectedValueOnce(new Error('配置已被修改'));
    const payload = { configType: 'heat', expectedProfileId: 1, values: {} };
    await runtime.save(payload);
    expect(runtime.editorOpen.value).toBe(true);
    expect(runtime.saveError.value).toBe('配置已被修改');
    const pending = deferred<AdminProfile>();
    api.saveAdminConfig.mockReturnValue(pending.promise);
    const saving = runtime.save(payload);
    await runtime.save(payload);
    expect(api.saveAdminConfig).toHaveBeenCalledTimes(2);
    pending.resolve({ ...profile, profileId: 2 });
    await saving;
    expect(runtime.profiles.value[0]?.profileId).toBe(2);
    expect(runtime.editorOpen.value).toBe(false);
    expect(runtime.saving.value).toBe(false);
  });
});
