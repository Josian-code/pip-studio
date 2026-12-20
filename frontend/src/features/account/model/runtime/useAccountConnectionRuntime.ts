import { computed, onScopeDispose, ref, shallowRef, watch } from "vue";
import { useTimeoutPoll } from "@vueuse/core";
import {
  getStudioSessionStorageItem, setStudioSessionStorageItem, removeStudioSessionStorageItem, scopedStudioStorageKey,
} from "@/shared/lib/storage";
import { getJobDetail } from "@/features/execution";
import { useTaskFeedStore } from "@/features/execution/task";
import type { JobResponse } from "@/features/execution";
import { buildCommandIdempotencyKey, cancelCommand, confirmCommand, getCommandDetail } from "@/features/execution/command";
import {
  executeAccountConnection,
  executeAccountCredential,
  executeCredentialMaintenance,
  getAccountConnectionState,
  getAccountConnectionOptions,
  recoverAccountConnection,
  recoverAccountCredential,
  prepareAccountConnection,
  prepareAccountCredential,
  prepareCredentialMaintenance,
} from "../../api";
import type { AccountConnectionState, AccountConnectionOption, AccountConnectionProductDescription, AccountConnectionConfirmationTarget, AccountSnapshotQuery } from "../../api";

/** 只记录本页已提交任务，查询间隔与最长自动跟踪期限，单位：毫秒。 */
const JOB_POLL_INTERVAL_MS = 2500;
const JOB_POLL_WINDOW_MS = 120_000;
/** 单次物理分页容量，不扫描用户全部平台或账号。 */
const CONNECTION_OPTION_PAGE_SIZE = 20;
/** 存储 API 的秘密最大字符数；后端仍独立校验。 */
export const ACCOUNT_SECRET_MAX_LENGTH = 4096;
/** 仅本页当前任务的终态；不会把 Job 成功映射为已发布。 */
const TERMINAL_JOB_STATUSES = new Set(["completed", "failed", "canceled"]);

export type ConnectionAction = "replace" | "verify" | "refresh" | "disconnect" | "migrate" | "rotate";

/** 动作影响在明确确认前呈现，不用笼统的“保存”代替授权。 */
export const CONNECTION_ACTIONS = {
  replace: { title: "配置连接凭据", description: "为下方账号标识保存本次凭据，旧连接验证将失效。不会修改平台端凭据，也不会自动发送内容。", confirm: "确认保存" },
  verify: { title: "检查连接", description: "使用已保存的凭据向对应平台核实连接。成功只表示凭据检查有效，不代表已获得发布权限。", confirm: "确认检查" },
  refresh: { title: "重新检查连接", description: "重新向对应平台核实当前凭据，不承诺刷新平台 Token，也不会发送内容。", confirm: "确认检查" },
  disconnect: { title: "断开连接", description: "仅在 Pip Studio 停用本账号连接，不撤销平台端授权，也不能撤回已经发出的请求。", confirm: "确认断开" },
  migrate: { title: "迁移凭据存储", description: "将当前历史凭据转换为加密存储。不改变平台端 Secret，也不检查连接或授予发布权限。", confirm: "确认迁移" },
  rotate: { title: "更新存储加密", description: "使用当前部署密钥重新加密已保存的凭据。不更换平台 Secret，也不改变平台授权。", confirm: "确认更新" },
} as const;

interface PendingAction {
  kind: ConnectionAction;
  query: AccountSnapshotQuery;
  commandId: string;
  externalIdentity: string;
  target: AccountConnectionConfirmationTarget | null;
  productDescription: AccountConnectionProductDescription | null;
  sceneName: string | null;
}

interface ConnectionRuntimeOptions {
  target: () => AccountSnapshotQuery | null;
  disabled: () => boolean;
  reportedIdentity: () => string;
  onChanged?: (() => void) | undefined;
  parametersManaged?: (() => boolean) | undefined;
}

interface RecoveryLocation {
  kind: ConnectionAction;
  idempotencyKey: string;
  query: AccountSnapshotQuery;
  commandId?: string;
  jobId?: string;
}

function recoveryKey(query: AccountSnapshotQuery) {
  return scopedStudioStorageKey("connection-intent", query);
}

/**
 * 账号连接局部流程。秘密只留在短生命周期弹框内，不进入 Pinia、浏览器存储或确认 JSON。
 * 所有异步步骤绑定账号和空间，离开后不继续发起确认后的下一阶段。
 */
export function useAccountConnectionRuntime(options: ConnectionRuntimeOptions) {
  const taskFeed = useTaskFeedStore();
  const state = shallowRef<AccountConnectionState | null>(null);
  const pending = shallowRef<PendingAction | null>(null);
  const confirmationOpen = ref(false);
  const commandStatus = ref("");
  const loading = ref(false);
  const busy = ref(false);
  const error = ref("");
  const actionError = ref("");
  const secret = ref("");
  const job = shallowRef<JobResponse | null>(null);
  const trackingPaused = ref(false);
  const connectionOptions = shallowRef<AccountConnectionOption[]>([]);
  const selectedSceneKey = ref<string | undefined>();
  const optionPage = ref(0);
  const optionCount = ref(0);
  const optionsLoading = ref(false);
  const optionsError = ref("");
  const recovery = shallowRef<RecoveryLocation | null>(null);
  const resultUnknown = ref(false);
  let generation = 0;
  let readRequest = 0;
  let readController: AbortController | null = null;
  let optionsRequest = 0;
  let optionsController: AbortController | null = null;
  let pollStartedAt = 0;
  let disposed = false;

  const sameTarget = (query: AccountSnapshotQuery, expectedGeneration = generation) => {
    const current = options.target();
    return !disposed && expectedGeneration === generation
      && current?.workspaceId === query.workspaceId && current.accountId === query.accountId;
  };
  const jobRunning = computed(() => Boolean(job.value && !TERMINAL_JOB_STATUSES.has(job.value.status || "")));
  const canReject = computed(() => commandStatus.value === "awaitingConfirmation" || commandStatus.value === "pendingConfirmation");
  const identityChanged = computed(() => Boolean(state.value
    && options.reportedIdentity().trim() !== state.value.account.externalAccountId));
  const inputDisabled = computed(() => options.disabled() || identityChanged.value);
  const actionsDisabled = computed(() => inputDisabled.value || busy.value || loading.value);
  const identityLocked = computed(() => !state.value || state.value.account.credentialConfigured);
  const selectedOption = computed(() => connectionOptions.value.find((value) => value.sceneKey === selectedSceneKey.value));
  const selectionNeeded = computed(() => !options.parametersManaged?.() && connectionAvailable.value && Boolean(state.value?.bindingSelectionRequired
    || connectionOptions.value.some((value) => value.protocolKey)));
  const showSelection = computed(() => selectionNeeded.value && optionGroups.value.length > 1);
  const usableSelection = computed(() => Boolean(selectedOption.value?.available && selectedOption.value.ruleBundleId && selectedOption.value.ruleHash));
  const productDescription = computed(() => options.parametersManaged?.() ? state.value?.productDescription || null : selectedOption.value?.available
    ? selectedOption.value.productDescription : state.value?.productDescription || null);
  const connectionAvailable = computed(() => options.parametersManaged?.() ? Boolean(state.value?.connectionSupported)
    : Boolean(state.value?.connectionSupported || optionGroups.value.length));
  const probeOperation = computed(() => {
    const supported = productDescription.value?.supportedOperations || [];
    if (state.value?.verifiedAt && supported.includes("refresh")) return "refresh" as const;
    return supported.includes("verify") ? "verify" as const : null;
  });
  const canProbe = computed(() => Boolean(probeOperation.value && (selectionNeeded.value ? usableSelection.value : state.value?.connectionSupported) && state.value?.credential.canReadEncrypted
    && state.value.account.authStatus !== "revoked" && !jobRunning.value));
  const canReplace = computed(() => Boolean(productDescription.value && (selectionNeeded.value ? usableSelection.value && selectedOption.value?.manualSecretSupported
    : state.value?.manualSecretSupported) && state.value?.account.externalAccountId));
  const canDisconnect = computed(() => Boolean(state.value?.account.credentialConfigured && state.value.account.authStatus !== "revoked"));
  const hasMoreOptions = computed(() => optionPage.value * CONNECTION_OPTION_PAGE_SIZE < optionCount.value);
  const optionGroups = computed(() => {
    const groups = new Map<string, { value: string; label: string }>();
    for (const item of connectionOptions.value) {
      if (!item.available || !item.productDescription) continue;
      const key = item.bindingHash || `fixed:${item.connectionStrategyKey}`;
      if (!groups.has(key)) groups.set(key, { value: item.sceneKey,
        label: item.sceneName ? `${item.productDescription.displayName} · ${item.sceneName}` : item.productDescription.displayName });
    }
    return [...groups.values()];
  });

  function matchesConfirmationTarget(left: AccountConnectionConfirmationTarget | AccountConnectionOption | null,
    right: AccountConnectionConfirmationTarget | null) {
    return !left || !right ? left === right : left.sceneKey === right.sceneKey
      && left.ruleBundleId === right.ruleBundleId && left.ruleHash === right.ruleHash
      && left.connectionStrategyKey === right.connectionStrategyKey && left.protocolKey === right.protocolKey
      && left.protocolContractVersion === right.protocolContractVersion && left.endpointProfileKey === right.endpointProfileKey;
  }

  function metadataForTarget(target: AccountConnectionConfirmationTarget | null) {
    const original = connectionOptions.value.find((value) => value.available && matchesConfirmationTarget(value, target));
    return { productDescription: original?.productDescription || null, sceneName: original?.sceneName || null };
  }

  function requireOriginalCommand(detail: Awaited<ReturnType<typeof getCommandDetail>>, query: AccountSnapshotQuery, commandId: string) {
    const command = detail.command;
    if (!command || String(command.commandId) !== commandId
      || command.workspaceId != null && String(command.workspaceId) !== query.workspaceId
      || command.activePlatformAccountId != null && String(command.activePlatformAccountId) !== query.accountId) {
      throw new Error("原操作目标不匹配");
    }
  }

  async function loadOptions(reset = false) {
    const query = options.target();
    if (!query || disposed || optionsLoading.value && !reset) return;
    const currentGeneration = generation;
    const request = ++optionsRequest;
    optionsController?.abort();
    optionsController = new AbortController();
    const page = reset ? 1 : optionPage.value + 1;
    if (reset) selectedSceneKey.value = undefined;
    optionsLoading.value = true;
    optionsError.value = "";
    try {
      const result = await getAccountConnectionOptions({ ...query, page, size: CONNECTION_OPTION_PAGE_SIZE }, optionsController.signal);
      if (!sameTarget(query, currentGeneration) || request !== optionsRequest) return;
      connectionOptions.value = reset ? result.records : [...connectionOptions.value, ...result.records];
      optionCount.value = result.totalCount;
      optionPage.value = page;
      if (!selectedSceneKey.value && optionGroups.value.length === 1) selectedSceneKey.value = optionGroups.value[0]!.value;
    } catch {
      if (sameTarget(query, currentGeneration) && request === optionsRequest) optionsError.value = "连接方案暂时无法读取，请重试。";
    } finally {
      if (sameTarget(query, currentGeneration) && request === optionsRequest) optionsLoading.value = false;
    }
  }

  async function reload() {
    const query = options.target();
    if (!query || disposed) return;
    const currentGeneration = generation;
    const request = ++readRequest;
    readController?.abort();
    readController = new AbortController();
    loading.value = true;
    error.value = "";
    try {
      const result = await getAccountConnectionState(query, readController.signal);
      if (sameTarget(query, currentGeneration) && request === readRequest) {
        state.value = result;
        await loadOptions(true);
      }
    } catch {
      if (sameTarget(query, currentGeneration) && request === readRequest) {
        state.value = null;
        error.value = "连接状态读取失败，请重试。";
      }
    } finally {
      if (sameTarget(query, currentGeneration) && request === readRequest) loading.value = false;
    }
  }

  const { pause, resume } = useTimeoutPoll(async () => {
    const query = options.target();
    const currentJob = job.value;
    if (!query || !currentJob || !jobRunning.value || disposed) {
      pause();
      return;
    }
    const currentGeneration = generation;
    try {
      const result = await getJobDetail({ workspaceId: query.workspaceId, jobId: currentJob.jobId });
      if (!sameTarget(query, currentGeneration) || job.value?.jobId !== currentJob.jobId) return;
      if (!result.job || String(result.job.accountId) !== query.accountId
        || String(result.job.workspaceId) !== query.workspaceId
        || String(result.job.commandId) !== String(currentJob.commandId)
        || String(result.job.jobId) !== currentJob.jobId) throw new Error("任务目标不匹配");
      if (result.job.status !== currentJob.status) taskFeed.changed(String(query.workspaceId));
      job.value = result.job;
      if (!jobRunning.value) {
        pause();
        trackingPaused.value = false;
        clearRecovery();
        await reload();
        if (sameTarget(query, currentGeneration)) options.onChanged?.();
      } else if (Date.now() - pollStartedAt >= JOB_POLL_WINDOW_MS) {
        pause();
        trackingPaused.value = true;
      }
    } catch {
      if (sameTarget(query, currentGeneration)) {
        pause();
        trackingPaused.value = true;
        error.value = "任务结果暂时无法读取，任务可能仍在执行。";
      }
    }
  }, JOB_POLL_INTERVAL_MS, { immediate: false });

  function resumeTracking() {
    if (!jobRunning.value) return;
    error.value = "";
    trackingPaused.value = false;
    pollStartedAt = Date.now();
    resume();
  }

  function remember(location: RecoveryLocation) {
    recovery.value = location;
    setStudioSessionStorageItem(recoveryKey(location.query), JSON.stringify(location));
  }

  function rememberCommand(commandId: string) {
    const location = recovery.value;
    if (location) remember({ ...location, commandId });
  }

  function trackJob(query: AccountSnapshotQuery, commandId: string, jobId: string, status?: string) {
    if (recovery.value) remember({ ...recovery.value, commandId, jobId });
    taskFeed.changed(String(query.workspaceId));
    job.value = { jobId, commandId, workspaceId: query.workspaceId, accountId: query.accountId, status: status || "queued" };
    pending.value = null;
    confirmationOpen.value = false;
    if (jobRunning.value) resumeTracking();
    else {
      clearRecovery();
      void reload();
    }
  }

  async function begin(kind: ConnectionAction) {
    const query = options.target();
    const snapshot = state.value;
    if (!query || !snapshot || actionsDisabled.value) return;
    if (pending.value && !recovery.value) {
      confirmationOpen.value = true;
      return;
    }
    if (recovery.value) {
      await recoverOperation();
      return;
    }
    if ((kind === "replace" && !canReplace.value)
      || ((kind === "verify" || kind === "refresh")
        && (!canProbe.value || !productDescription.value?.supportedOperations.includes(kind)))
      || (kind === "disconnect" && !canDisconnect.value)) {
      error.value = "当前连接方式尚不满足此操作条件，请先检查连接方案和凭据状态。";
      return;
    }
    const selection = options.parametersManaged?.() ? undefined : selectedOption.value;
    const selectsBinding = kind === "replace" || kind === "verify" || kind === "refresh";
    const actionDescription = selectsBinding ? productDescription.value : snapshot.productDescription;
    const actionSceneName = selectsBinding ? selection?.sceneName || null : null;
    if (selectsBinding && selectionNeeded.value && !usableSelection.value) {
      error.value = "请先选择本次连接方案。";
      return;
    }
    const currentGeneration = generation;
    busy.value = true;
    error.value = "";
    actionError.value = "";
    secret.value = "";
    try {
      const payload = {
        ...query,
        expectedIdentityVersion: snapshot.account.identityVersion,
        expectedAuthVersion: snapshot.account.authVersion,
        expectedCredentialVersion: snapshot.credential.credentialVersion,
        idempotencyKey: buildCommandIdempotencyKey("account"),
        ...(selectsBinding && selection?.ruleBundleId && selection.ruleHash ? {
          sceneKey: selection.sceneKey, ruleBundleId: selection.ruleBundleId, expectedRuleHash: selection.ruleHash,
        } : {}),
      };
      if (kind !== "migrate" && kind !== "rotate") {
        const location: RecoveryLocation = { kind, idempotencyKey: payload.idempotencyKey, query };
        remember(location);
      }
      let commandId: string;
      let externalIdentity = snapshot.account.externalAccountId;
      let confirmationTarget: AccountConnectionConfirmationTarget | null = null;
      if (kind === "replace") {
        const confirmation = await prepareAccountCredential(payload);
        commandId = confirmation.commandId;
        externalIdentity = confirmation.externalIdentity;
        confirmationTarget = confirmation.target;
      } else if (kind === "migrate" || kind === "rotate") {
        if (payload.expectedCredentialVersion == null) throw new Error("没有可维护的凭据");
        const confirmation = await prepareCredentialMaintenance({
          ...payload, expectedCredentialVersion: payload.expectedCredentialVersion, operation: kind,
        });
        commandId = confirmation.commandId;
      } else {
        const confirmation = await prepareAccountConnection({ ...payload, operation: kind });
        commandId = confirmation.commandId;
        confirmationTarget = confirmation.target;
      }
      if (sameTarget(query, currentGeneration)) {
        rememberCommand(commandId);
        pending.value = { kind, query, commandId, externalIdentity, target: confirmationTarget,
          productDescription: actionDescription, sceneName: actionSceneName };
        commandStatus.value = "awaitingConfirmation";
        confirmationOpen.value = true;
      }
    } catch (failure) {
      if (sameTarget(query, currentGeneration)) {
        error.value = failure instanceof Error ? failure.message : "操作准备失败，请刷新后重试。";
      }
    } finally {
      if (sameTarget(query, currentGeneration)) busy.value = false;
    }
  }

  function close() {
    if (busy.value) return;
    confirmationOpen.value = false;
    secret.value = "";
    actionError.value = "";
    // 关闭只是离开弹框；取消必须等服务端拒绝原确认，不清除尚未核对的意图。
  }

  function clearRecovery() {
    const location = recovery.value;
    if (location) removeStudioSessionStorageItem(recoveryKey(location.query));
    recovery.value = null;
    resultUnknown.value = false;
  }

  async function recoverOperation() {
    const location = recovery.value;
    if (!location || busy.value || !sameTarget(location.query)) return;
    const currentGeneration = generation;
    const originalPending = pending.value;
    busy.value = true;
    error.value = "";
    try {
      const query = { workspaceId: location.query.workspaceId, idempotencyKey: location.idempotencyKey };
      if (location.kind === "migrate" || location.kind === "rotate") {
        if (pending.value) confirmationOpen.value = true;
        return;
      }
      const result = location.kind === "replace" ? (await recoverAccountCredential(query)).credential
        : (await recoverAccountConnection(query)).connection;
      if (!sameTarget(location.query, currentGeneration)) return;
      if (result && (result.accountId !== location.query.accountId
        || location.commandId && result.commandId !== location.commandId
        || "operation" in result && result.operation !== location.kind)) {
        error.value = "原操作目标不一致，请继续核对；不会执行其他操作。";
        return;
      }
      if (!result) {
        if (location.commandId) {
          const detail = await getCommandDetail({ workspaceId: location.query.workspaceId, commandId: location.commandId });
          if (!sameTarget(location.query, currentGeneration)) return;
          requireOriginalCommand(detail, location.query, location.commandId);
          const originalJob = detail.jobs?.find((value) => String(value.accountId) === location.query.accountId
            && String(value.workspaceId) === location.query.workspaceId
            && String(value.commandId) === location.commandId);
          if (originalJob) {
            trackJob(location.query, location.commandId, String(originalJob.jobId), originalJob.status);
            return;
          }
        }
        error.value = "尚未观察到原操作，请继续核对；不会创建第二次操作。";
        return;
      }
      remember({ ...location, commandId: result.commandId });
      const detail = await getCommandDetail({ workspaceId: location.query.workspaceId, commandId: result.commandId });
      if (!sameTarget(location.query, currentGeneration)) return;
      requireOriginalCommand(detail, location.query, result.commandId);
      commandStatus.value = detail.command?.status || "";
      const originalJob = detail.jobs?.find((value) => String(value.accountId) === location.query.accountId
        && String(value.workspaceId) === location.query.workspaceId
        && String(value.commandId) === result.commandId);
      const originalJobId = "jobId" in result ? result.jobId : null;
      if (originalJob || originalJobId) {
        trackJob(location.query, result.commandId, String(originalJob?.jobId || originalJobId), originalJob?.status);
        return;
      }
      if (["succeeded", "failed", "canceled"].includes(commandStatus.value)) {
        pending.value = null;
        confirmationOpen.value = false;
        clearRecovery();
        await reload();
        return;
      }
      const originalMetadata = originalPending?.commandId === result.commandId
        && matchesConfirmationTarget(originalPending.target, result.target || null)
        ? { productDescription: originalPending.productDescription, sceneName: originalPending.sceneName }
        : metadataForTarget(result.target || null);
      pending.value = { kind: location.kind, query: location.query, commandId: result.commandId,
        externalIdentity: "externalIdentity" in result ? result.externalIdentity : state.value?.account.externalAccountId || "",
        target: result.target || null, ...originalMetadata };
      resultUnknown.value = true;
      confirmationOpen.value = true;
    } catch {
      if (sameTarget(location.query, currentGeneration)) error.value = "原操作暂时无法核对，请稍后继续。";
    } finally {
      if (sameTarget(location.query, currentGeneration)) busy.value = false;
    }
  }

  async function reject() {
    const action = pending.value;
    if (!action || busy.value || !sameTarget(action.query)) return;
    const currentGeneration = generation;
    busy.value = true;
    secret.value = "";
    try {
      const query = { workspaceId: action.query.workspaceId, commandId: action.commandId };
      const detail = await getCommandDetail(query);
      if (!sameTarget(action.query, currentGeneration)) return;
      requireOriginalCommand(detail, action.query, action.commandId);
      commandStatus.value = detail.command?.status || "";
      if (canReject.value) {
        const canceled = await cancelCommand(query);
        if (!sameTarget(action.query, currentGeneration)) return;
        requireOriginalCommand(canceled, action.query, action.commandId);
        commandStatus.value = canceled.command?.status || "";
      }
      if (commandStatus.value !== "canceled") {
        actionError.value = "原操作已不在待确认状态，请核对原操作或任务。";
        return;
      }
      pending.value = null;
      confirmationOpen.value = false;
      clearRecovery();
      await reload();
    } catch {
      if (sameTarget(action.query, currentGeneration)) {
        actionError.value = "取消结果尚未核实，请核对原操作。";
        resultUnknown.value = true;
      }
    } finally {
      if (sameTarget(action.query, currentGeneration)) busy.value = false;
    }
  }

  async function submit() {
    const action = pending.value;
    if (!action || busy.value || inputDisabled.value || !sameTarget(action.query)) return;
    const currentGeneration = generation;
    const current = () => sameTarget(action.query, currentGeneration) && pending.value === action;
    busy.value = true;
    actionError.value = "";
    try {
      // 先回查，确认响应丢失后可以恢复同一个 Command，不生成第二次替换意图。
      const query = { workspaceId: action.query.workspaceId, commandId: action.commandId };
      const detail = await getCommandDetail(query);
      if (!current() || inputDisabled.value) return;
      requireOriginalCommand(detail, action.query, action.commandId);
      const status = detail.command?.status;
      commandStatus.value = status || "";
      const originalJob = detail.jobs?.find((value) => String(value.accountId) === action.query.accountId
        && String(value.workspaceId) === action.query.workspaceId
        && String(value.commandId) === action.commandId);
      if (originalJob) {
        trackJob(action.query, action.commandId, String(originalJob.jobId), originalJob.status);
        return;
      }
      if (status === "succeeded") {
        pending.value = null;
        confirmationOpen.value = false;
        clearRecovery();
        await reload();
        if (sameTarget(action.query, currentGeneration)) options.onChanged?.();
        return;
      }
      if (status === "failed" || status === "canceled") {
        pending.value = null;
        confirmationOpen.value = false;
        clearRecovery();
        await reload();
        error.value = "原操作已结束，请核对状态后重新操作。";
        return;
      }
      if (action.kind === "replace" && !secret.value.trim()) {
        actionError.value = "请填写本次要保存的 Secret。";
        return;
      }
      if (status === "awaitingConfirmation" || status === "pendingConfirmation") {
        await confirmCommand({ ...query, decision: "confirmed", decisionJson: "{}" });
      } else if (status !== "approved" && status !== "succeeded") {
        throw new Error("确认状态无法执行，请核对原操作。");
      }
      if (!current() || inputDisabled.value) return;
      if (action.kind === "replace") {
        await executeAccountCredential({ ...query, secret: secret.value });
      } else if (action.kind === "migrate" || action.kind === "rotate") {
        await executeCredentialMaintenance(query);
      } else {
        const result = await executeAccountConnection(query);
        if (!current()) return;
        if (result.jobId) {
          trackJob(action.query, action.commandId, result.jobId, result.status);
          secret.value = "";
          return;
        }
      }
      if (!current()) return;
      pending.value = null;
      confirmationOpen.value = false;
      clearRecovery();
      secret.value = "";
      await reload();
      if (sameTarget(action.query, currentGeneration)) options.onChanged?.();
    } catch {
      if (current()) {
        // 不展示来自秘密写请求的原始异常；重试仍使用同一 Command，秘密需重新输入。
        actionError.value = "未能确认操作结果，请重试同一操作以核对原确认和任务。";
        resultUnknown.value = true;
      }
    } finally {
      if (sameTarget(action.query, currentGeneration)) {
        secret.value = "";
        busy.value = false;
      }
    }
  }

  watch(options.target, () => {
    generation += 1;
    readRequest += 1;
    readController?.abort();
    optionsRequest += 1;
    optionsController?.abort();
    pause();
    state.value = null;
    pending.value = null;
    confirmationOpen.value = false;
    commandStatus.value = "";
    job.value = null;
    secret.value = "";
    actionError.value = "";
    error.value = "";
    busy.value = false;
    loading.value = false;
    trackingPaused.value = false;
    connectionOptions.value = [];
    selectedSceneKey.value = undefined;
    optionPage.value = 0;
    optionCount.value = 0;
    optionsLoading.value = false;
    optionsError.value = "";
    resultUnknown.value = false;
    const query = options.target();
    recovery.value = null;
    if (query) {
      try {
        const value = JSON.parse(getStudioSessionStorageItem(recoveryKey(query)) || "null") as RecoveryLocation | null;
        if (value && ["replace", "verify", "refresh", "disconnect"].includes(value.kind)
          && typeof value.idempotencyKey === "string" && value.query?.workspaceId === query.workspaceId
          && value.query.accountId === query.accountId) recovery.value = value;
      } catch { /* 损坏的定位不作为业务授权或新操作依据。 */ }
    }
    void reload();
  }, { immediate: true });

  onScopeDispose(() => {
    disposed = true;
    generation += 1;
    readController?.abort();
    optionsController?.abort();
    pause();
    pending.value = null;
    secret.value = "";
  });

  return {
    state, pending, loading, busy, error, actionError, secret, job, trackingPaused,
    actionsDisabled, inputDisabled, identityChanged, identityLocked, canProbe, canReplace, canDisconnect,
    productDescription, connectionAvailable, probeOperation,
    begin, close, reject, submit, reload, resumeTracking, confirmationOpen, canReject,
    selectedSceneKey, optionGroups, selectionNeeded, showSelection, optionsLoading, optionsError, hasMoreOptions, loadOptions,
    recovery, recoverOperation,
  };
}
