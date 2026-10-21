import { createApp, defineComponent, nextTick } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { useAdminChannelDetailRuntime } from './useAdminChannelDetailRuntime';

const { api, route } = vi.hoisted(() => ({
  api: {
    getAdminChannel: vi.fn(),
    getAdminSubscriptionSummary: vi.fn(),
    listAdminChannelItems: vi.fn(),
    listAdminRuns: vi.fn(),
    getAdminChannelConfigSchema: vi.fn(),
    submitAdminChannelTask: vi.fn(),
    getAdminExecutionTask: vi.fn(),
    updateAdminChannel: vi.fn(),
  },
  route: { params: { channelId: '10' }, query: {} },
}));
vi.mock('vue-router', () => ({
  useRoute: () => route,
  useRouter: () => ({ push: vi.fn() }),
}));
vi.mock('../../api', () => api);
afterEach(() => vi.clearAllMocks());

describe('channel detail summary', () => {
  it('does not overlap slow task polls and ignores completion after unmount', async () => {
    vi.useFakeTimers();
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
    api.getAdminChannel.mockResolvedValue({ channelId: 10 });
    api.getAdminSubscriptionSummary.mockResolvedValue({});
    api.listAdminChannelItems.mockResolvedValue({ records: [], totalCount: 0 });
    api.getAdminChannelConfigSchema.mockResolvedValue({ fields: [] });
    let finish!: (value: object) => void;
    api.getAdminExecutionTask.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    let runtime!: ReturnType<typeof useAdminChannelDetailRuntime>;
    const app = createApp({
      setup() {
        runtime = useAdminChannelDetailRuntime();
        return () => null;
      },
    });
    app.mount(document.createElement('div'));
    try {
      runtime.taskJobId.value = 42;
      runtime.taskDetail.value = { jobId: 42, status: 'running' };
      await vi.advanceTimersByTimeAsync(3000);
      expect(api.getAdminExecutionTask).toHaveBeenCalledTimes(1);
      await vi.advanceTimersByTimeAsync(15_000);
      expect(api.getAdminExecutionTask).toHaveBeenCalledTimes(1);
      app.unmount();
      finish({ task: { jobId: 42, status: 'completed' } });
      await vi.advanceTimersByTimeAsync(30_000);
      expect(api.getAdminExecutionTask).toHaveBeenCalledTimes(1);
      expect(runtime.taskDetail.value?.status).toBe('running');
    } finally {
      app.unmount();
      vi.useRealTimers();
      vi.restoreAllMocks();
    }
  });

  it('shows ready metrics while configuration is still loading', async () => {
    let resolveConfig!: (value: { fields: never[] }) => void;
    api.getAdminChannel.mockResolvedValue({
      channelId: 10,
      entryType: 'executable_channel',
    });
    api.getAdminSubscriptionSummary.mockResolvedValue({
      subscriptionCount: 12,
    });
    api.listAdminChannelItems.mockResolvedValue({
      records: [],
      totalCount: 80,
    });
    api.getAdminChannelConfigSchema.mockReturnValue(
      new Promise((resolve) => {
        resolveConfig = resolve;
      }),
    );
    let runtime!: ReturnType<typeof useAdminChannelDetailRuntime>;
    const app = createApp({
      setup() {
        runtime = useAdminChannelDetailRuntime();
        return () => null;
      },
    });
    app.mount(document.createElement('div'));
    try {
      await vi.waitFor(() =>
        expect(runtime.subscription.value?.subscriptionCount).toBe(12),
      );
      expect(runtime.activeItemTotal.value).toBe(80);
      expect(runtime.channel.value?.channelId).toBe(10);
      expect(runtime.config.value).toBeNull();
      expect(runtime.loading.value).toBe(true);
      resolveConfig({ fields: [] });
      await vi.waitFor(() => expect(runtime.loading.value).toBe(false));
    } finally {
      resolveConfig({ fields: [] });
      app.unmount();
    }
  });

  it('routes the single repair entry by current state and keeps the latest task separate from old repair history', async () => {
    const channel = {
      channelId: 10,
      channelName: '运营渠道',
      entryType: 'executable_channel',
      sourceScope: 'system',
      lifecycleStatus: 'active',
      configStatus: 'ready',
      complianceStatus: 'allowed',
      recoveryStatus: 'healthy',
    };
    api.getAdminChannel.mockResolvedValue(channel);
    api.getAdminSubscriptionSummary.mockResolvedValue({});
    api.listAdminChannelItems.mockResolvedValue({ records: [], totalCount: 0 });
    api.listAdminRuns.mockResolvedValue({ records: [], totalCount: 0 });
    api.getAdminChannelConfigSchema.mockResolvedValue({ fields: [] });
    api.submitAdminChannelTask.mockResolvedValue({
      accepted: true,
      jobId: 42,
      jobStatus: 'completed',
    });
    api.getAdminExecutionTask.mockResolvedValue({
      task: {
        jobId: 42,
        status: 'completed',
        outputJson: '{"taskAction":"collect"}',
      },
    });
    let runtime!: ReturnType<typeof useAdminChannelDetailRuntime>;
    const app = createApp({
      setup() {
        runtime = useAdminChannelDetailRuntime();
        return () => null;
      },
    });
    app.mount(document.createElement('div'));
    try {
      await vi.waitFor(() => expect(runtime.loading.value).toBe(false));
      runtime.checkAndRepair();
      await vi.waitFor(() => expect(runtime.taskLoading.value).toBe(false));
      expect(api.submitAdminChannelTask).toHaveBeenLastCalledWith(
        expect.objectContaining({ action: 'check' }),
      );
      expect(runtime.taskResultAction.value).toBe('check');
      expect(runtime.taskResultOpen.value).toBe(true);
      expect(runtime.repairJobId.value).toBe(42);
      api.getAdminChannel.mockResolvedValue({
        ...channel,
        recoveryRepairJobId: 20,
        recoveryRepairJobStatus: 'failed',
      });
      await runtime.load();
      expect(runtime.taskJobId.value).toBe(42);
      expect(runtime.taskDetail.value?.status).toBe('completed');
      runtime.channel.value!.lifecycleStatus = 'paused';
      runtime.checkAndRepair();
      expect(runtime.taskAction.value).toBe('validate_enable');
      expect(runtime.taskOpen.value).toBe(true);
      runtime.taskOpen.value = false;
      runtime.channel.value!.lifecycleStatus = 'active';
      runtime.channel.value!.manualRequired = true;
      runtime.channel.value!.recoveryStatus = 'pending_operator';
      runtime.checkAndRepair();
      await vi.waitFor(() => expect(runtime.taskLoading.value).toBe(false));
      expect(api.submitAdminChannelTask).toHaveBeenLastCalledWith(
        expect.objectContaining({ action: 'recover' }),
      );
      api.submitAdminChannelTask.mockClear();
      runtime.channel.value!.recoveryStatus = 'pending_it';
      runtime.checkAndRepair();
      expect(runtime.taskResultOpen.value).toBe(true);
      expect(runtime.repairJobId.value).toBe(20);
      expect(api.submitAdminChannelTask).not.toHaveBeenCalled();
      const resultAction = runtime.taskResultAction.value;
      runtime.openTask('verify_recovery');
      await nextTick();
      runtime.taskReason.value = '';
      await runtime.confirmTask();
      expect(runtime.taskError.value).toContain('IT 检查');
      runtime.taskOpen.value = false;
      await nextTick();
      expect(runtime.taskError.value).toBe('');
      expect(runtime.taskResultError.value).toBe('');
      expect(runtime.taskResultAction.value).toBe(resultAction);
      expect(runtime.taskJobId.value).toBe(42);
      api.getAdminExecutionTask.mockResolvedValueOnce({});
      await runtime.loadTask();
      expect(runtime.taskResultError.value).toContain('未找到');
      expect(runtime.taskDetail.value?.jobId).toBe(42);
    } finally {
      app.unmount();
    }
  });

  it('detects before enabling a paused channel and does not claim rejected repairs succeeded', async () => {
    api.getAdminChannel.mockResolvedValue({
      channelId: 10,
      channelName: 'Paused Feed',
      version: 7,
      platformId: 11,
      entryType: 'executable_channel',
      sourceScope: 'system',
      lifecycleStatus: 'paused',
      complianceStatus: 'allowed',
      configStatus: 'ready',
      collectPolicy: 'on_follow',
      subscriptionEnabled: true,
      followable: true,
      manualRequired: false,
      subscriptionCatalogVisible: true,
    });
    api.listAdminChannelItems.mockResolvedValue({ totalCount: 0 });
    api.listAdminRuns.mockResolvedValue({ records: [], totalCount: 0 });
    api.getAdminSubscriptionSummary.mockResolvedValue({});
    api.getAdminChannelConfigSchema.mockResolvedValue({ fields: [] });
    api.updateAdminChannel.mockResolvedValue({
      channelId: 10,
      lifecycleStatus: 'active',
    });
    let runtime!: ReturnType<typeof useAdminChannelDetailRuntime>;
    const app = createApp({
      setup() {
        runtime = useAdminChannelDetailRuntime();
        return () => null;
      },
    });
    app.mount(document.createElement('div'));
    try {
      await vi.waitFor(() => expect(runtime.loading.value).toBe(false));
      expect(runtime.canRecover()).toBe(false);
      runtime.openTask('recover');
      expect(runtime.taskOpen.value).toBe(false);
      for (const lifecycleStatus of [
        'paused',
        'disabled',
        'restricted',
        'candidate',
      ]) {
        runtime.channel.value!.lifecycleStatus = lifecycleStatus;
        runtime.channel.value!.sourceScope = 'workspace';
        runtime.channel.value!.complianceStatus = 'blocked';
        runtime.channel.value!.collectable = false;
        expect(runtime.canValidate()).toBe(true);
        expect(runtime.canCollect()).toBe(true);
      }
      api.submitAdminChannelTask.mockResolvedValue({
        accepted: false,
        message: '来源访问失败',
      });
      runtime.openTask('validate_enable');
      expect(runtime.taskOpen.value).toBe(true);
      await runtime.confirmTask();
      expect(api.submitAdminChannelTask).toHaveBeenCalledWith(
        expect.objectContaining({ channelId: 10, action: 'validate_enable' }),
      );
      expect(api.updateAdminChannel).not.toHaveBeenCalled();
      expect(runtime.channel.value!.lifecycleStatus).toBe('candidate');
      runtime.taskOpen.value = false;
      runtime.channel.value!.lifecycleStatus = 'restricted';
      runtime.channel.value!.complianceStatus = 'allowed';
      runtime.channel.value!.manualRequired = true;
      api.submitAdminChannelTask.mockResolvedValue({
        accepted: false,
        message: '请求过于频繁',
      });
      runtime.openTask('recover');
      await vi.waitFor(() => expect(runtime.taskLoading.value).toBe(false));
      expect(runtime.taskError.value).toBe('请求过于频繁');
      expect(runtime.taskJobId.value).toBeNull();
      expect(runtime.taskOpen.value).toBe(false);
      expect(runtime.taskNotice.value).toBe('');
    } finally {
      app.unmount();
    }
  });

  it('does not query content for templates and requires actual IT treatment for verification', async () => {
    api.getAdminChannel.mockResolvedValue({
      channelId: 10,
      entryType: 'route_template',
      sourceScope: 'system',
      lifecycleStatus: 'restricted',
      manualRequired: true,
      recoveryStatus: 'pending_it',
      complianceStatus: 'allowed',
      configStatus: 'ready',
    });
    api.getAdminSubscriptionSummary.mockResolvedValue({});
    api.getAdminChannelConfigSchema.mockResolvedValue({ fields: [] });
    let runtime: ReturnType<typeof useAdminChannelDetailRuntime>;
    const app = createApp(
      defineComponent({
        setup() {
          runtime = useAdminChannelDetailRuntime();
          return () => null;
        },
      }),
    );
    app.mount(document.createElement('div'));
    await vi.waitFor(() => expect(runtime!.loading.value).toBe(false));
    expect(api.listAdminChannelItems).not.toHaveBeenCalled();
    expect(api.listAdminRuns).not.toHaveBeenCalled();
    expect(runtime!.canRecover()).toBe(false);
    expect(runtime!.canCollect()).toBe(false);
    expect(runtime!.canValidate()).toBe(false);
    runtime!.openTask('validate_enable');
    expect(runtime!.taskOpen.value).toBe(false);
    runtime!.channel.value!.entryType = 'executable_channel';
    expect(runtime!.canRecover()).toBe(false);
    expect(runtime!.canRecover(true)).toBe(true);
    runtime!.openTask('verify_recovery');
    runtime!.taskReason.value = '   ';
    await runtime!.confirmTask();
    expect(api.submitAdminChannelTask).not.toHaveBeenCalled();
    expect(runtime!.taskError.value).toContain('IT 检查');
    let resolveTask!: (value: unknown) => void;
    api.submitAdminChannelTask.mockReturnValue(
      new Promise((resolve) => {
        resolveTask = resolve;
      }),
    );
    runtime!.taskReason.value = ' 已修复选择器 ';
    const pending = runtime!.confirmTask();
    expect(api.submitAdminChannelTask).toHaveBeenCalledWith(
      expect.objectContaining({ reason: '已修复选择器' }),
    );
    app.unmount();
    resolveTask({ jobId: 99 });
    await pending;
    expect(runtime!.taskJobId.value).toBeNull();
    expect(api.getAdminExecutionTask).not.toHaveBeenCalled();
  });

  it('keeps the channel and numeric counts when an independent summary request fails', async () => {
    api.getAdminChannel.mockResolvedValue({
      channelId: 10,
      channelName: 'Workspace feed',
      sourceScope: 'workspace',
      entryType: 'executable_channel',
    });
    api.getAdminSubscriptionSummary.mockRejectedValue(new Error('temporary'));
    api.listAdminChannelItems.mockResolvedValue({
      records: [],
      totalCount: 12,
    });
    api.listAdminRuns.mockResolvedValue({ records: [], totalCount: 3 });
    api.getAdminChannelConfigSchema.mockResolvedValue({ fields: [] });
    let runtime: ReturnType<typeof useAdminChannelDetailRuntime>;
    const app = createApp(
      defineComponent({
        setup() {
          runtime = useAdminChannelDetailRuntime();
          return () => null;
        },
      }),
    );
    app.mount(document.createElement('div'));
    await vi.waitFor(() => expect(runtime!.loading.value).toBe(false));
    expect(runtime!.channel.value?.channelId).toBe(10);
    expect(runtime!.activeItemTotal.value).toBe(12);
    expect(api.listAdminChannelItems).toHaveBeenCalledTimes(1);
    expect(api.listAdminChannelItems).toHaveBeenCalledWith('10', {
      limit: 1,
      offset: 0,
      presenceStatus: 'active',
    });
    expect(runtime!.canEdit()).toBe(true);
    expect(runtime!.summaryError.value).toContain('部分概要');
    app.unmount();
    await nextTick();
  });
});
