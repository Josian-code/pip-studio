import { useTimeoutPoll } from '@vueuse/core';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { channelCapabilityLabel } from '../channel-presentation';
import type {
  AdminChannel,
  AdminChannelConfigSchema,
  AdminChannelCreatePayload,
  AdminChannelItem,
  AdminChannelUpdatePayload,
  AdminExecutionTask,
  AdminRun,
  AdminSubscriptionSummary,
} from '../../api';
import {
  getAdminChannel,
  getAdminChannelConfigSchema,
  getAdminExecutionTask,
  getAdminSubscriptionSummary,
  listAdminChannelItems,
  submitAdminChannelTask,
  updateAdminChannel,
} from '../../api';

export function useAdminChannelDetailRuntime() {
  type TaskAction =
    | 'collect'
    | 'check'
    | 'validate'
    | 'validate_enable'
    | 'recover'
    | 'verify_recovery';
  const route = useRoute();
  const router = useRouter();
  const channelId = computed(() => String(route.params['channelId'] || ''));
  const channel = ref<AdminChannel | null>(null);
  const subscription = ref<AdminSubscriptionSummary | null>(null);
  const config = ref<AdminChannelConfigSchema | null>(null);
  const loading = ref(true);
  const error = ref('');
  const editorOpen = ref(false);
  const editorError = ref('');
  const editorLoading = ref(false);
  const taskOpen = ref(false);
  const taskResultOpen = ref(false);
  const repairJobId = ref<number | null>(null);
  const repairRevision = ref(0);
  const taskAction = ref<TaskAction>('collect');
  const taskResultAction = ref<TaskAction>('collect');
  const taskLoading = ref(false);
  const taskError = ref('');
  const taskResultError = ref('');
  const taskReason = ref('');
  const taskNotice = ref('');
  const taskJobId = ref<number | null>(null);
  const taskDetail = ref<AdminExecutionTask | null>(null);
  let taskRequestsInFlight = 0;
  let taskPollFailures = 0;
  let taskRequestId = 0;
  let lastRecoveryPoll = 0;
  const activeItemTotal = ref<number | null>(null);
  const summaryError = ref('');
  let loadRequestId = 0;
  let contextId = 0;
  interface TaskResultSummary {
    taskAction?: string;
  }

  const taskActive = computed(() =>
    ['queued', 'running'].includes(
      String(taskDetail.value?.status || '').toLowerCase(),
    ),
  );
  const taskOutput = computed<TaskResultSummary>(() => {
    try {
      const output: unknown = JSON.parse(taskDetail.value?.outputJson || '{}');
      return output && typeof output === 'object' && !Array.isArray(output)
        ? (output as TaskResultSummary)
        : {};
    } catch {
      return {};
    }
  });

  async function load() {
    const currentRequest = ++loadRequestId;
    loading.value = true;
    error.value = '';
    summaryError.value = '';
    try {
      const channelResult = await getAdminChannel(channelId.value);
      if (currentRequest !== loadRequestId) return;
      channel.value = channelResult;
      if (channelResult.recoveryRepairJobId && !taskJobId.value) {
        taskJobId.value = channelResult.recoveryRepairJobId;
        taskAction.value = 'recover';
        taskResultAction.value = 'recover';
        taskDetail.value = {
          jobId: taskJobId.value,
          status: channelResult.recoveryRepairJobStatus || 'queued',
        };
        void loadTask();
      }
      const executable = channelResult.entryType === 'executable_channel';
      const id = channelId.value;
      // 各块独立更新，配置或统计慢时不阻塞其他已返回的数据。
      async function updateSummary<T>(
        request: Promise<T>,
        apply: (value: T | null) => void,
      ) {
        try {
          const value = await request;
          if (currentRequest === loadRequestId) apply(value);
        } catch {
          if (currentRequest !== loadRequestId) return;
          apply(null);
          summaryError.value = '部分概要信息加载失败，请刷新重试';
        }
      }
      const results = await Promise.allSettled([
        updateSummary(getAdminSubscriptionSummary(id), (value) => {
          subscription.value = value;
        }),
        updateSummary(
          executable
            ? listAdminChannelItems(id, {
                limit: 1,
                offset: 0,
                presenceStatus: 'active',
              })
            : Promise.resolve({ totalCount: 0 }),
          (value) => {
            activeItemTotal.value = value?.totalCount ?? null;
          },
        ),
        updateSummary(
          getAdminChannelConfigSchema({ channelId: id }),
          (value) => {
            config.value = value;
          },
        ),
      ]);
      if (currentRequest !== loadRequestId) return;
      if (results.some((result) => result.status === 'rejected'))
        summaryError.value = '部分概要信息加载失败，请刷新重试';
    } catch (reason) {
      if (currentRequest === loadRequestId)
        error.value =
          reason instanceof Error ? reason.message : '渠道详情加载失败';
    } finally {
      if (currentRequest === loadRequestId) loading.value = false;
    }
  }

  function capability() {
    return channel.value ? channelCapabilityLabel(channel.value) : '未启用';
  }

  function openRun(run: AdminRun) {
    if (run.recordId) {
      void router.push({
        path: `/admin/inspiration/news/runs/${run.recordId}`,
        query: {
          ...route.query,
          channelId: channelId.value,
          channelView: 'runs',
        },
      });
    }
  }

  function openItem(item: AdminChannelItem) {
    if (!item.itemId) return;
    void router.push({
      path: `/admin/inspiration/news/channels/${encodeURIComponent(channelId.value)}/items/${item.itemId}`,
      query: route.query,
    });
  }

  function openEdit() {
    if (!canEdit()) return;
    editorError.value = '';
    editorOpen.value = true;
  }

  function canEdit() {
    return ['system', 'workspace'].includes(channel.value?.sourceScope || '');
  }

  function taskLabel(action: TaskAction) {
    return action === 'validate_enable'
      ? '检查修复并启用'
      : action === 'verify_recovery'
        ? '恢复验证'
        : action === 'validate'
          ? '来源检查'
          : action === 'recover' || action === 'check'
            ? '一键检查修复'
            : '立即采集';
  }

  function checkAndRepair() {
    if (
      !channel.value ||
      taskActive.value ||
      taskLoading.value ||
      !canValidate()
    )
      return;
    if (
      channel.value.recoveryStatus === 'pending_it' &&
      channel.value.recoveryRepairJobId
    ) {
      repairJobId.value = channel.value.recoveryRepairJobId;
      taskResultOpen.value = true;
    } else if (
      channel.value.configStatus !== 'ready' ||
      channel.value.credentialStatus === 'missing' ||
      channel.value.recoveryStatus === 'pending_it'
    ) {
      // 无法执行采集时仍保留真实检查记录，不在界面伪造修复成功。
      openTask('validate');
    } else if (canRecover()) {
      openTask('recover');
    } else if (
      channel.value.lifecycleStatus !== 'active' ||
      channel.value.complianceStatus !== 'allowed'
    ) {
      openTask('validate_enable');
    } else {
      // 健康或仍在自愈的渠道执行真实采集，不提前宣告恢复或修改治理状态。
      openTask('check');
    }
  }

  function canCollect() {
    return canValidate();
  }

  function canValidate() {
    return Boolean(
      channel.value && channel.value.entryType === 'executable_channel',
    );
  }

  function canRecover(itVerification = false) {
    return Boolean(
      channel.value &&
      (itVerification
        ? channel.value.recoveryStatus === 'pending_it'
        : channel.value.manualRequired &&
          channel.value.recoveryStatus !== 'pending_it' &&
          channel.value.recoveryStatus !== 'repairing') &&
      (channel.value.lifecycleStatus === 'active' ||
        (channel.value.lifecycleStatus === 'restricted' &&
          channel.value.manualRequired)) &&
      channel.value.entryType === 'executable_channel' &&
      channel.value.configStatus === 'ready' &&
      channel.value.credentialStatus !== 'missing' &&
      channel.value.complianceStatus === 'allowed',
    );
  }

  function openTask(action: TaskAction) {
    if (
      taskActive.value ||
      taskLoading.value ||
      (action === 'collect'
        ? !canCollect()
        : action === 'recover' || action === 'verify_recovery'
          ? !canRecover(action === 'verify_recovery')
          : !canValidate())
    )
      return;
    taskAction.value = action;
    taskError.value = '';
    taskReason.value =
      action === 'recover'
        ? '运营发起一键修复：重新请求当前来源，成功采集后解除故障限制'
        : '';
    if (['recover', 'collect', 'check', 'validate'].includes(action))
      void confirmTask();
    else taskOpen.value = true;
  }

  async function loadTask() {
    if (!taskJobId.value) return;
    const currentRequest = ++taskRequestId;
    taskRequestsInFlight++;
    try {
      const result = await getAdminExecutionTask(taskJobId.value);
      if (currentRequest !== taskRequestId) return;
      if (!result.task) throw new Error('未找到本次操作记录，请刷新重试');
      const wasActive = taskActive.value;
      taskDetail.value = result.task;
      const actualAction = taskOutput.value.taskAction;
      if (
        actualAction &&
        [
          'collect',
          'validate',
          'validate_enable',
          'recover',
          'verify_recovery',
        ].includes(actualAction) &&
        !(
          actualAction === 'recover' &&
          taskResultAction.value === 'verify_recovery'
        ) &&
        !(actualAction === 'collect' && taskResultAction.value === 'check')
      )
        taskResultAction.value = actualAction as TaskAction;
      taskNotice.value = taskDetail.value?.message || taskNotice.value;
      taskResultError.value = '';
      taskPollFailures = 0;
      if (wasActive && !taskActive.value && !editorOpen.value) {
        repairRevision.value++;
        await load();
      }
    } catch (reason) {
      if (currentRequest === taskRequestId) {
        taskPollFailures = Math.min(taskPollFailures + 1, 4);
        taskResultError.value =
          reason instanceof Error ? reason.message : '处理进度加载失败';
      }
    } finally {
      taskRequestsInFlight--;
    }
  }

  const taskPolling = useTimeoutPoll(
    async () => {
      if (document.visibilityState !== 'visible' || taskRequestsInFlight > 0)
        return;
      if (taskActive.value) await loadTask();
      else if (
        !loading.value &&
        !editorOpen.value &&
        !taskOpen.value &&
        !taskLoading.value &&
        ['self_healing', 'observing', 'repairing'].includes(
          channel.value?.recoveryStatus || '',
        ) &&
        Date.now() - lastRecoveryPoll >= 15000
      ) {
        lastRecoveryPoll = Date.now();
        await load();
      }
    },
    () => Math.min(30_000, 3000 * 2 ** taskPollFailures),
    { immediate: false },
  );

  function startTaskPolling() {
    taskPolling.resume();
  }

  function newIdempotencyKey() {
    return (
      globalThis.crypto?.randomUUID?.() ||
      `admin-${Date.now()}-${Math.random().toString(36).slice(2)}`
    );
  }

  async function confirmTask() {
    if (!channel.value || taskLoading.value) return;
    if (taskAction.value === 'verify_recovery' && !taskReason.value.trim()) {
      taskError.value = '请填写 IT 检查与处理记录';
      return;
    }
    taskLoading.value = true;
    taskError.value = '';
    const context = contextId;
    try {
      const result = await submitAdminChannelTask({
        channelId: channel.value.channelId,
        action: taskAction.value,
        idempotencyKey: newIdempotencyKey(),
        ...(['recover', 'verify_recovery'].includes(taskAction.value)
          ? { reason: taskReason.value.trim() }
          : {}),
      });
      if (context !== contextId) return;
      if (!result.accepted || !result.jobId)
        throw new Error(result.message || '操作未能开始，请稍后重试');
      taskOpen.value = false;
      taskResultOpen.value = false;
      repairJobId.value = taskAction.value === 'collect' ? null : result.jobId;
      taskJobId.value = result.jobId ?? null;
      taskResultAction.value = taskAction.value;
      taskResultError.value = '';
      taskNotice.value = result.alreadyActive
        ? '已有操作正在处理中'
        : `${taskLabel(taskAction.value)}已开始`;
      taskDetail.value = result.jobId
        ? {
            id: result.jobId,
            jobId: result.jobId,
            commandId: result.commandId ?? null,
            status: result.jobStatus || 'queued',
            message: result.message ?? null,
          }
        : null;
      await loadTask();
      if (context !== contextId) return;
      await load();
      if (context === contextId && taskAction.value !== 'collect')
        taskResultOpen.value = true;
    } catch (reason) {
      if (context !== contextId) return;
      taskError.value =
        reason instanceof Error
          ? reason.message
          : `${taskLabel(taskAction.value)}未能开始`;
    } finally {
      if (context === contextId) {
        taskLoading.value = false;
        repairRevision.value++;
      }
    }
  }

  async function submitChannel(
    payload: AdminChannelCreatePayload | AdminChannelUpdatePayload,
  ) {
    editorError.value = '';
    editorLoading.value = true;
    const context = contextId;
    try {
      const result = await updateAdminChannel(
        payload as AdminChannelUpdatePayload,
      );
      if (context !== contextId) return false;
      channel.value = result;
      editorOpen.value = false;
      await load();
      return context === contextId;
    } catch (reason) {
      if (context === contextId)
        editorError.value =
          reason instanceof Error ? reason.message : '渠道更新失败';
      return false;
    } finally {
      if (context === contextId) editorLoading.value = false;
    }
  }

  watch(
    channelId,
    () => {
      contextId++;
      taskRequestId++;
      channel.value = null;
      config.value = null;
      subscription.value = null;
      taskJobId.value = null;
      taskDetail.value = null;
      activeItemTotal.value = null;
      editorOpen.value = false;
      editorLoading.value = false;
      taskOpen.value = false;
      taskResultOpen.value = false;
      repairJobId.value = null;
      repairRevision.value = 0;
      taskLoading.value = false;
      taskNotice.value = '';
      taskError.value = '';
      taskResultError.value = '';
      taskResultAction.value = 'collect';
      taskReason.value = '';
      void load();
    },
    { immediate: true },
  );
  watch(taskOpen, (open, previous) => {
    if (previous && !open) taskError.value = '';
  });
  onMounted(startTaskPolling);

  onBeforeUnmount(() => {
    contextId++;
    taskRequestId++;
    loadRequestId++;
    taskPolling.pause();
  });
  return {
    route,
    router,
    channelId,
    channel,
    subscription,
    config,
    activeItemTotal,
    summaryError,
    loading,
    error,
    editorOpen,
    editorError,
    editorLoading,
    taskOpen,
    taskResultOpen,
    repairJobId,
    repairRevision,
    taskAction,
    taskResultAction,
    taskLoading,
    taskError,
    taskResultError,
    taskReason,
    taskNotice,
    taskJobId,
    taskDetail,
    taskActive,
    taskOutput,
    load,
    capability,
    canEdit,
    openRun,
    openItem,
    openEdit,
    taskLabel,
    canCollect,
    canValidate,
    canRecover,
    openTask,
    checkAndRepair,
    loadTask,
    startTaskPolling,
    newIdempotencyKey,
    confirmTask,
    submitChannel,
  };
}
