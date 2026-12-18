import { createApp } from 'vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useAdminChannelRecovery } from './useAdminChannelRecovery';

const { latest, preview, submit, push } = vi.hoisted(() => ({
  latest: vi.fn(), preview: vi.fn(), submit: vi.fn(), push: vi.fn(),
}));
vi.mock('../../api', () => ({
  getLatestAdminRecovery: latest, previewAdminBatch: preview, submitAdminBatch: submit,
}));
vi.mock('vue-router', () => ({ useRouter: () => ({ push }) }));
const jobId = '9112345678901234567';
const url = `/admin/inspiration/news/batches/${jobId}`;
const idle = { jobId: '', active: false };
const active = { jobId, active: true, total: 136, running: 1, queued: 0 };
let app: ReturnType<typeof createApp>;

async function mount() {
  let runtime!: ReturnType<typeof useAdminChannelRecovery>;
  app = createApp({
    setup() {
      runtime = useAdminChannelRecovery();
      return () => null;
    },
  });
  app.mount(document.createElement('div'));
  await Promise.resolve();
  return runtime;
}

describe('一键恢复', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
    latest.mockResolvedValue(idle);
    preview.mockResolvedValue({ previewToken: 'snapshot', eligibleCount: 5 });
    submit.mockResolvedValue({ accepted: true, jobId });
  });
  afterEach(() => {
    app.unmount();
    vi.useRealTimers();
    vi.restoreAllMocks();
    vi.resetAllMocks();
  });

  it('按全局异常状态预览，不带列表、分页或渠道用途条件', async () => {
    const runtime = await mount();
    await runtime.start();
    expect(preview).toHaveBeenCalledWith({ action: 'recover_channels', verifyIt: false });
    expect(submit).not.toHaveBeenCalled();
    await Promise.all([runtime.submit(), runtime.submit()]);
    expect(submit).toHaveBeenCalledTimes(1);
    expect(push).toHaveBeenCalledWith(url);
    expect(runtime.progress.value?.active).toBe(true);
  });

  it('重新进入时直接查看活动批次，全部子任务完成才切换回恢复入口', async () => {
    latest.mockResolvedValueOnce(active).mockResolvedValue({ ...active, active: false, running: 0 });
    const runtime = await mount();
    await runtime.start();
    expect(push).toHaveBeenCalledWith(url);
    expect(preview).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(3000);
    expect(runtime.progress.value?.active).toBe(false);
    expect(runtime.progress.value?.jobId).toBe(jobId);
    await runtime.start();
    expect(runtime.open.value).toBe(true);
  });

  it('其他管理员已发起时直接查看该批次', async () => {
    const runtime = await mount();
    latest.mockResolvedValue(active);
    await runtime.start();
    expect(preview).not.toHaveBeenCalled();
    expect(push).toHaveBeenCalledWith(url);
  });

  it('查询失败时允许重查，不盲目创建新任务', async () => {
    latest.mockRejectedValue(new Error('网络错误'));
    const runtime = await mount();
    await runtime.start();
    expect(runtime.statusError.value).toBe(true);
    expect(preview).not.toHaveBeenCalled();
    latest.mockResolvedValue(active);
    await runtime.start();
    expect(push).toHaveBeenCalledWith(url);
  });

  it('无可执行目标时禁止提交，验证待 IT 渠道使用新快照和实际记录', async () => {
    preview.mockResolvedValueOnce({ previewToken: 'empty', eligibleCount: 0, pendingItCount: 3 })
      .mockResolvedValueOnce({ previewToken: 'it', eligibleCount: 3, pendingItCount: 3 });
    const runtime = await mount();
    await runtime.start();
    await runtime.submit();
    runtime.verifyIt.value = true;
    await runtime.refresh();
    await runtime.submit();
    expect(submit).not.toHaveBeenCalled();
    runtime.reason.value = '代理端口已恢复并验证';
    await runtime.submit();
    expect(submit).toHaveBeenCalledWith(expect.objectContaining({
      previewToken: 'it', reason: '代理端口已恢复并验证',
    }));
  });

  it('重试复用幂等键，关闭后不再提交', async () => {
    submit.mockRejectedValue(new Error('请求超时'));
    const runtime = await mount();
    await runtime.start();
    await runtime.submit();
    expect(runtime.error.value).toBe('请求超时');
    await runtime.submit();
    expect(submit.mock.calls[1]).toEqual(submit.mock.calls[0]);
    runtime.close();
    await runtime.submit();
    expect(submit).toHaveBeenCalledTimes(2);
  });
});
