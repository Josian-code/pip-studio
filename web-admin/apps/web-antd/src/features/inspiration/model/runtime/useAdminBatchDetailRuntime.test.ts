import { createApp } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { useAdminBatchDetailRuntime } from './useAdminBatchDetailRuntime';

const { api } = vi.hoisted(() => ({
  api: {
    listAdminBatchResults: vi.fn(),
    cancelAdminExecutionTask: vi.fn(),
    retryAdminExecutionTask: vi.fn(),
  },
}));
vi.mock('../../api', () => api);
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { jobId: '42' } }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.resetAllMocks();
});

function mount() {
  const app = createApp({
    setup() {
      useAdminBatchDetailRuntime();
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  return app;
}

describe('batch progress polling', () => {
  it('waits for a slow response and does not resume after unmount', async () => {
    vi.useFakeTimers();
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
    let finish!: (value: object) => void;
    api.listAdminBatchResults.mockResolvedValueOnce({
      jobStatus: 'running',
      records: [],
    });
    api.listAdminBatchResults.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    const app = mount();
    try {
      await vi.advanceTimersByTimeAsync(3000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(2);
      await vi.advanceTimersByTimeAsync(15_000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(2);
      app.unmount();
      finish({ jobStatus: 'running', records: [] });
      await vi.advanceTimersByTimeAsync(30_000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(2);
    } finally {
      app.unmount();
    }
  });

  it('backs off failed polls and stops polling completed tasks', async () => {
    vi.useFakeTimers();
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
    api.listAdminBatchResults
      .mockResolvedValueOnce({ jobStatus: 'running', records: [] })
      .mockRejectedValueOnce(new Error('temporary failure'))
      .mockResolvedValueOnce({ jobStatus: 'completed', records: [] });
    const app = mount();
    try {
      await vi.advanceTimersByTimeAsync(3000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(2);
      await vi.advanceTimersByTimeAsync(3000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(2);
      await vi.advanceTimersByTimeAsync(3000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(3);
      await vi.advanceTimersByTimeAsync(15_000);
      expect(api.listAdminBatchResults).toHaveBeenCalledTimes(3);
    } finally {
      app.unmount();
    }
  });
});
