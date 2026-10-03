import type { Ref } from 'vue';
import type {
  PlatformRule,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type {
  BootstrapAccount,
  BootstrapAction,
  BootstrapConnectionState,
  BootstrapPrepare,
  BootstrapJob,
} from '../api/account-connection.api';

import { computed, onScopeDispose, ref, shallowRef, watch } from 'vue';
import { useTimeoutPoll } from '@vueuse/core';
import {
  confirmBootstrapCommand,
  cancelBootstrapCommand,
  executeBootstrapCredential,
  executeBootstrapConnection,
  getBootstrapCommand,
  getBootstrapConnection,
  getBootstrapJob,
  pageBootstrapAccounts,
  prepareBootstrapAction,
  recoverBootstrapAction,
} from '../api/account-connection.api';

interface OriginalIntent {
  kind: 'credential' | 'connection';
  workspaceId: string;
  accountId: string;
  idempotencyKey: string;
  ruleId: string;
  ruleHash: string;
  commandId?: string;
  jobId?: string;
}

/** 有界只读追踪，单位毫秒；暂停不表示服务器任务停止。 */
const JOB_POLL_INTERVAL_MS = 2500;
const JOB_POLL_WINDOW_MS = 120_000;
const TERMINAL_JOB_STATUSES = new Set(['completed', 'failed', 'canceled']);

/** 后台候选连接只编排已有确认与任务，秘密不进入业务 Store 或持久化恢复标记。 */
export function usePlatformConnectionBootstrap(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
) {
  const workspaceId = ref('');
  const accountId = ref<string>();
  const query = ref('');
  const accounts = shallowRef<BootstrapAccount[]>([]);
  const page = ref(1);
  const total = ref(0);
  const state = shallowRef<BootstrapConnectionState | null>(null);
  const pending = shallowRef<BootstrapAction | null>(null);
  const original = shallowRef<OriginalIntent | null>(null);
  const job = shallowRef<BootstrapJob | null>(null);
  const trackingPaused = ref(false);
  const commandStatus = ref('');
  const canReject = computed(() =>
    ['awaitingConfirmation', 'pendingConfirmation'].includes(
      commandStatus.value,
    ),
  );
  const secret = ref('');
  const busy = ref(false);
  const error = ref('');
  const message = ref('');
  let epoch = 0;
  let disposed = false;
  let pollStartedAt = 0;
  const current = (value: number) => !disposed && value === epoch;
  const storageKey = () =>
    `pip-platform-bootstrap:${scene.value?.sceneKey || ''}`;

  function remember(value: OriginalIntent | null) {
    original.value = value;
    try {
      if (value)
        window.sessionStorage.setItem(storageKey(), JSON.stringify(value));
      else window.sessionStorage.removeItem(storageKey());
    } catch {
      /* 定位存储失败不扩大后端权限或暂存秘密。 */
    }
  }

  async function readOriginalJob() {
    const intent = original.value;
    if (!intent?.commandId || !intent.jobId) {
      pause();
      return;
    }
    const version = epoch;
    try {
      const result = await getBootstrapJob(intent.workspaceId, intent.jobId);
      if (!current(version) || original.value !== intent) return;
      if (
        result.job.workspaceId !== intent.workspaceId ||
        result.job.accountId !== intent.accountId ||
        result.job.commandId !== intent.commandId ||
        result.job.jobId !== intent.jobId
      )
        throw new Error('任务身份不符');
      job.value = result.job;
      if (TERMINAL_JOB_STATUSES.has(result.job.status)) {
        pause();
        trackingPaused.value = false;
        message.value = `原连接任务状态：${result.job.status}，请核对账号证据。`;
        const updated = await getBootstrapConnection(
          intent.workspaceId,
          intent.accountId,
        );
        if (!current(version) || original.value !== intent) return;
        state.value = updated;
        pending.value = null;
        remember(null);
      } else if (Date.now() - pollStartedAt >= JOB_POLL_WINDOW_MS) {
        pause();
        trackingPaused.value = true;
      }
    } catch {
      if (current(version) && original.value === intent) {
        pause();
        trackingPaused.value = true;
        error.value = '原任务暂时无法读取，可能仍在执行，请继续核对。';
      }
    }
  }

  const { pause, resume } = useTimeoutPoll(
    readOriginalJob,
    JOB_POLL_INTERVAL_MS,
    { immediate: false },
  );

  function resumeTracking() {
    if (!original.value?.jobId) return;
    pollStartedAt = Date.now();
    trackingPaused.value = false;
    error.value = '';
    resume();
  }

  async function trackJob(
    intent: OriginalIntent,
    commandId: string,
    jobId: string,
  ) {
    const version = epoch;
    remember({ ...intent, commandId, jobId });
    pending.value = null;
    secret.value = '';
    pollStartedAt = Date.now();
    await readOriginalJob();
    if (
      current(version) &&
      original.value?.jobId === jobId &&
      !trackingPaused.value
    )
      resumeTracking();
  }

  async function run(action: (version: number) => Promise<void>) {
    if (busy.value) return;
    const version = epoch;
    busy.value = true;
    error.value = '';
    try {
      await action(version);
    } catch {
      if (current(version))
        error.value = '操作结果尚未核实，请使用原操作继续核对。';
    } finally {
      if (current(version)) {
        busy.value = false;
        secret.value = '';
      }
    }
  }

  async function loadAccounts(nextPage = 1) {
    if (original.value || !scene.value || !/^[1-9]\d*$/.test(workspaceId.value))
      return;
    const platformKey = scene.value.platformKey;
    await run(async (version) => {
      const result = await pageBootstrapAccounts(
        workspaceId.value,
        platformKey,
        query.value,
        nextPage,
      );
      if (!current(version)) return;
      accounts.value = result.records;
      total.value = result.totalCount;
      page.value = nextPage;
    });
  }

  async function reloadState() {
    if (!accountId.value) return;
    const workspace = workspaceId.value;
    const account = accountId.value;
    await run(async (version) => {
      const result = await getBootstrapConnection(workspace, account);
      if (
        current(version) &&
        accountId.value === account &&
        workspaceId.value === workspace
      )
        state.value = result;
    });
  }

  async function prepare(kind: 'credential' | 'connection') {
    if (original.value) {
      await recover();
      return;
    }
    const snapshot = state.value;
    const selected = rule.value;
    const sourceScene = scene.value;
    if (
      !snapshot ||
      !selected ||
      !sourceScene ||
      selected.status !== 'draft' ||
      !accountId.value
    )
      return;
    if (
      snapshot.account.id !== accountId.value ||
      snapshot.account.platformKey !== sourceScene.platformKey
    )
      return;
    const payload: BootstrapPrepare = {
      workspaceId: workspaceId.value,
      accountId: accountId.value,
      expectedIdentityVersion: snapshot.account.identityVersion,
      expectedAuthVersion: snapshot.account.authVersion,
      expectedCredentialVersion: snapshot.credential.credentialVersion,
      idempotencyKey: `account:${crypto.randomUUID()}`,
      sceneKey: sourceScene.sceneKey,
      ruleBundleId: selected.ruleBundleId,
      expectedRuleHash: selected.ruleHash,
    };
    remember({
      kind,
      workspaceId: payload.workspaceId,
      accountId: payload.accountId,
      idempotencyKey: payload.idempotencyKey,
      ruleId: selected.ruleBundleId,
      ruleHash: selected.ruleHash,
    });
    await run(async (version) => {
      const result = await prepareBootstrapAction(kind, payload);
      if (current(version) && original.value) {
        pending.value = result;
        commandStatus.value = result.status;
        remember({ ...original.value, commandId: result.commandId });
      }
    });
  }

  async function recover() {
    const intent = original.value;
    if (!intent) return;
    await run(async (version) => {
      const result = await recoverBootstrapAction(
        intent.kind,
        intent.workspaceId,
        intent.idempotencyKey,
      );
      if (!current(version)) return;
      pending.value = result.credential || result.connection || null;
      if (!pending.value) {
        if (intent.commandId) {
          const detail = await getBootstrapCommand(
            intent.workspaceId,
            intent.commandId,
          );
          if (!current(version)) return;
          const task = detail.jobs?.find(
            (value) =>
              value.accountId === intent.accountId &&
              value.commandId === intent.commandId,
          );
          if (task) {
            await trackJob(intent, intent.commandId, task.jobId);
            return;
          }
        }
        error.value = '尚未观察到原操作，请继续核对，不要重新创建。';
        return;
      }
      const action = pending.value;
      if (action.accountId !== intent.accountId)
        throw new Error('账号身份不符');
      const detail = await getBootstrapCommand(
        intent.workspaceId,
        action.commandId,
      );
      if (!current(version)) return;
      commandStatus.value = detail.command.status;
      const task = detail.jobs?.find(
        (value) =>
          value.accountId === intent.accountId &&
          value.commandId === action.commandId,
      );
      if (task || action.jobId) {
        await trackJob(intent, action.commandId, task?.jobId || action.jobId!);
        return;
      }
      if (['succeeded', 'failed', 'canceled'].includes(commandStatus.value)) {
        pending.value = null;
        message.value = `原操作状态：${commandStatus.value}，不会再次执行。`;
        remember(null);
      } else remember({ ...intent, commandId: action.commandId });
    });
  }

  async function submit() {
    const intent = original.value;
    const action = pending.value;
    if (!intent || !action) return;
    const enteredSecret = secret.value;
    await run(async (version) => {
      const detail = await getBootstrapCommand(
        intent.workspaceId,
        action.commandId,
      );
      if (!current(version)) return;
      const status = detail.command.status;
      commandStatus.value = status;
      const task = detail.jobs?.find(
        (value) =>
          value.accountId === intent.accountId &&
          value.commandId === action.commandId,
      );
      if (task) {
        await trackJob(intent, action.commandId, task.jobId);
        return;
      }
      if (
        status !== 'succeeded' &&
        status !== 'failed' &&
        status !== 'canceled'
      ) {
        if (intent.kind === 'credential' && !enteredSecret.trim()) {
          error.value = '请填写本次 Secret。';
          return;
        }
        if (
          status === 'awaitingConfirmation' ||
          status === 'pendingConfirmation'
        ) {
          await confirmBootstrapCommand(intent.workspaceId, action.commandId);
        } else if (status !== 'approved') throw new Error('确认不可用');
        if (!current(version)) return;
        if (intent.kind === 'credential') {
          const result = await executeBootstrapCredential(
            intent.workspaceId,
            action.commandId,
            enteredSecret,
          );
          if (!current(version)) return;
          if (
            result.accountId !== intent.accountId ||
            result.workspaceId !== intent.workspaceId
          )
            throw new Error('凭据身份不符');
          message.value = '凭据已保存，请重新读取账号版本后准备连接检查。';
        } else {
          const result = await executeBootstrapConnection(
            intent.workspaceId,
            action.commandId,
          );
          if (!current(version)) return;
          if (result.accountId !== intent.accountId)
            throw new Error('连接身份不符');
          if (result.jobId) {
            message.value = '原连接任务已提交，不代表发布授权。';
            await trackJob(intent, action.commandId, result.jobId);
            return;
          }
          if (!['succeeded', 'failed', 'canceled'].includes(result.status))
            throw new Error('连接结果尚未核实');
        }
      } else message.value = `原操作状态：${status}，不会再次执行。`;
      remember(null);
      pending.value = null;
      const updated = await getBootstrapConnection(
        intent.workspaceId,
        intent.accountId,
      );
      if (current(version)) state.value = updated;
    });
  }

  async function reject() {
    const intent = original.value;
    const action = pending.value;
    if (!intent || !action) return;
    await run(async (version) => {
      const detail = await getBootstrapCommand(
        intent.workspaceId,
        action.commandId,
      );
      if (!current(version)) return;
      commandStatus.value = detail.command.status;
      if (canReject.value) {
        const result = await cancelBootstrapCommand(
          intent.workspaceId,
          action.commandId,
        );
        if (!current(version)) return;
        commandStatus.value = result.command.status;
      }
      if (commandStatus.value !== 'canceled') {
        error.value = '原操作不在待确认状态，请核对原操作或任务。';
        return;
      }
      pending.value = null;
      remember(null);
      message.value = '本次操作已取消。';
    });
  }

  watch(
    [scene, rule],
    () => {
      epoch += 1;
      pause();
      busy.value = false;
      accounts.value = [];
      state.value = null;
      pending.value = null;
      original.value = null;
      job.value = null;
      trackingPaused.value = false;
      commandStatus.value = '';
      secret.value = '';
      error.value = '';
      message.value = '';
      try {
        const value = JSON.parse(
          window.sessionStorage.getItem(storageKey()) || 'null',
        ) as OriginalIntent | null;
        if (
          value &&
          ['credential', 'connection'].includes(value.kind) &&
          typeof value.idempotencyKey === 'string' &&
          /^[1-9]\d*$/.test(value.accountId) &&
          /^[1-9]\d*$/.test(value.workspaceId)
        ) {
          original.value = value;
          workspaceId.value = value.workspaceId;
          accountId.value = value.accountId;
        }
      } catch {
        /* 不把损坏定位当成授权。 */
      }
    },
    { immediate: true },
  );

  watch([workspaceId, accountId], () => {
    epoch += 1;
    pause();
    busy.value = false;
    state.value = null;
    secret.value = '';
  });
  onScopeDispose(() => {
    disposed = true;
    pause();
    epoch += 1;
    secret.value = '';
  });
  return {
    workspaceId,
    accountId,
    query,
    accounts,
    page,
    total,
    state,
    pending,
    original,
    secret,
    busy,
    error,
    message,
    job,
    canReject,
    trackingPaused,
    resumeTracking,
    reject,
    loadAccounts,
    reloadState,
    prepare,
    recover,
    submit,
  };
}
