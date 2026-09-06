import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { createApp, defineComponent } from 'vue';
import { describe, expect, it, vi } from 'vitest';
import { useAdminRunDetailRuntime } from './useAdminRunDetailRuntime';

const api = vi.hoisted(() => ({
  getAdminRun: vi.fn(),
  getAdminRunEvidence: vi.fn(),
}));
vi.mock('../../api', () => api);
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { recordId: '12' }, query: {} }),
  useRouter: () => ({ push: vi.fn() }),
}));

describe('run detail', () => {
  it('loads the business batch without requesting technical evidence', async () => {
    api.getAdminRun.mockResolvedValue({ recordId: 12, channelId: 10 });
    api.getAdminRunEvidence.mockRejectedValue(new Error('object unavailable'));
    let runtime: ReturnType<typeof useAdminRunDetailRuntime>;
    const app = createApp(
      defineComponent({
        setup() {
          runtime = useAdminRunDetailRuntime();
          return () => null;
        },
      }),
    );
    app.mount(document.createElement('div'));
    await runtime!.load();
    expect(runtime!.run.value?.recordId).toBe(12);
    expect(runtime!.error.value).toBe('');
    expect(api.getAdminRunEvidence).not.toHaveBeenCalled();
    app.unmount();
  });

  it('gives natural-flow detail grids an explicit table height and bounded wrapper', () => {
    for (const file of ['channels/detail.vue', 'runs/detail.vue']) {
      const source = readFileSync(
        resolve('apps/web-antd/src/views/inspiration', file),
        'utf8',
      );
      expect(source).not.toMatch(/height:\s*'auto'/);
      expect(source).toMatch(/height:\s*[4-9]\d\d/);
      expect(source).toContain('h-auto min-w-0 shrink-0');
    }
  });
});
