import { computed, onScopeDispose, ref, shallowRef, watch } from "vue";
import { buildCommandIdempotencyKey, cancelCommand, confirmCommand, getCommandDetail } from "@/features/execution/command";
import {
  getStudioSessionStorageItem, removeStudioSessionStorageItem, scopedStudioStorageKey, setStudioSessionStorageItem,
} from "@/shared/lib/storage";
import type { RequestError } from "@/shared/api/request";
import {
  executeAccountConnectionParameters, getAccountConnectionParameters,
  prepareAccountConnectionParameters, recoverAccountConnectionParameters,
} from "../../api";
import type { AccountConnectionParameters, AccountConnectionParametersConfirmation, AccountSnapshotQuery } from "../../api";

interface RecoveryLocation {
  query: AccountSnapshotQuery;
  idempotencyKey: string;
  commandId?: string;
}
interface RuntimeOptions {
  target: () => AccountSnapshotQuery | null;
  disabled: () => boolean;
  onChanged: () => void;
}
const recoveryKey = (query: AccountSnapshotQuery) => scopedStudioStorageKey("connection-parameters-intent", query);

/** 参数编辑按平台元数据驱动；秘密只留在内存，恢复定位不保存字段值。 */
export function useAccountConnectionParameters(options: RuntimeOptions) {
  const state = shallowRef<AccountConnectionParameters | null>(null);
  const methodKey = ref("");
  const values = ref<Record<string, string>>({});
  const secrets = ref<Record<string, string>>({});
  const pending = shallowRef<AccountConnectionParametersConfirmation | null>(null);
  const recovery = shallowRef<RecoveryLocation | null>(null);
  const confirmationOpen = ref(false);
  const loading = ref(false);
  const busy = ref(false);
  const error = ref("");
  const actionError = ref("");
  const success = ref("");
  const commandStatus = ref("");
  const adoptDefinitionChanges = ref(false);
  let generation = 0;
  let request = 0;
  let controller: AbortController | null = null;
  let disposed = false;
  const currentMethod = computed(() => state.value?.methods.find((item) => item.key === methodKey.value) ?? null);
  const needsDefinitionAdoption = computed(() => Boolean(state.value?.definitionChanged
    && methodKey.value === state.value.selectedMethodKey && !adoptDefinitionChanges.value));
  const method = computed(() => needsDefinitionAdoption.value ? state.value?.adoptedMethod ?? null : currentMethod.value);
  const disabled = computed(() => options.disabled() || busy.value || loading.value);
  const canReject = computed(() => ["awaitingConfirmation", "pendingConfirmation"].includes(commandStatus.value));
  const canPrepare = computed(() => Boolean(method.value && state.value && !disabled.value && !needsDefinitionAdoption.value
    && method.value.fields.filter((field) => !field.secret).every((field) => !ordinaryFieldError(field))));
  const dirty = computed(() => {
    const snapshot = state.value;
    if (!snapshot || !method.value) return false;
    if (adoptDefinitionChanges.value) return true;
    if (methodKey.value !== (snapshot.selectedMethodKey || snapshot.methods[0]?.key || "")) return true;
    if (Object.values(secrets.value).some(Boolean)) return true;
    return method.value.fields.filter((field) => !field.secret)
      .some((field) => (values.value[field.key] ?? "") !== (snapshot.values[field.key] ?? ""));
  });
  const requiresAttention = computed(() => dirty.value || Boolean(pending.value || recovery.value));
  const sameTarget = (query: AccountSnapshotQuery, active = generation) => {
    const current = options.target();
    return !disposed && active === generation && current?.workspaceId === query.workspaceId && current.accountId === query.accountId;
  };

  function requireOriginal(detail: Awaited<ReturnType<typeof getCommandDetail>>, query: AccountSnapshotQuery, commandId: string) {
    const command = detail.command;
    if (!command || String(command.commandId) !== commandId
      || String(command.workspaceId) !== query.workspaceId
      || String(command.activePlatformAccountId) !== query.accountId) throw new Error("原操作目标不匹配");
    commandStatus.value = command.status || "";
  }
  function remember(location: RecoveryLocation) {
    recovery.value = location;
    setStudioSessionStorageItem(recoveryKey(location.query), JSON.stringify(location));
  }
  function clearRecovery() {
    if (recovery.value) removeStudioSessionStorageItem(recoveryKey(recovery.value.query));
    recovery.value = null;
  }
  function applyState(result: AccountConnectionParameters, preserveDraft = false) {
    if (state.value?.definitionHash !== result.definitionHash || !preserveDraft) adoptDefinitionChanges.value = false;
    const accountMethod = (method: AccountConnectionParameters["methods"][number]) => ({
      ...method, fields: method.fields.filter((field) => field.valueOwner !== "systemApplication"),
    });
    result = { ...result, methods: result.methods.map(accountMethod),
      ...(result.adoptedMethod ? { adoptedMethod: accountMethod(result.adoptedMethod) } : {}) };
    state.value = result;
    if (!preserveDraft) {
      methodKey.value = result.selectedMethodKey || result.methods[0]?.key || "";
      values.value = { ...result.values };
    }
  }
  async function reload(preserveDraft = false) {
    const query = options.target();
    if (!query || disposed || busy.value) return;
    const active = generation;
    const read = ++request;
    controller?.abort();
    controller = new AbortController();
    loading.value = true;
    error.value = "";
    try {
      const result = await getAccountConnectionParameters(query, controller.signal);
      if (sameTarget(query, active) && read === request) applyState(result, preserveDraft);
    } catch {
      if (sameTarget(query, active) && read === request) error.value = "连接参数读取失败，请重试。";
    } finally {
      if (sameTarget(query, active) && read === request) loading.value = false;
    }
  }
  function selectMethod(value: unknown) {
    const selected = state.value?.methods.find((item) => item.key === value);
    if (disabled.value || pending.value || recovery.value || !state.value || !selected) return;
    methodKey.value = String(value);
    adoptDefinitionChanges.value = false;
    const externalAccountId = state.value.values["externalAccountId"];
    values.value = methodKey.value === state.value.selectedMethodKey ? { ...state.value.values }
      : externalAccountId !== undefined && selected.fields.some((field) => field.key === "externalAccountId" && !field.secret)
        ? { externalAccountId } : {};
    secrets.value = {};
  }
  function isSecretConfigured(key: string) {
    const snapshot = state.value;
    // 没有历史定义时不能把当前字段类型当作过去已经采用的字段类型。
    const oldDefinition = snapshot?.definitionChanged ? snapshot.adoptedMethod
      : snapshot?.adoptedMethod ?? snapshot?.methods.find((method) => method.key === snapshot.selectedMethodKey);
    return (pending.value?.methodKey ?? method.value?.key) === snapshot?.selectedMethodKey && Boolean(snapshot?.secretConfigured[key])
      && Boolean(oldDefinition?.fields.some((field) => field.key === key && field.secret && field.valueOwner !== "systemApplication"));
  }
  function ordinaryFieldError(field: AccountConnectionParameters["methods"][number]["fields"][number]) {
    const value = values.value[field.key] ?? "";
    if (field.required && !value.trim()) return `请填写${field.label}`;
    if (value.length > field.maxLength) return `${field.label}最长 ${field.maxLength} 个字符`;
    if (value && field.inputType === "select" && !field.options?.some((option) => option.value === value)) return `请重新选择${field.label}`;
    return "";
  }
  function adoptCurrentDefinition() {
    const snapshot = state.value, next = currentMethod.value;
    if (!snapshot || !next || disabled.value || pending.value || recovery.value || !needsDefinitionAdoption.value) return;
    const oldFields = snapshot.adoptedMethod?.fields ?? [];
    const retained = Object.fromEntries(next.fields.filter((field) => !field.secret && field.valueOwner !== "systemApplication")
      .map((field) => {
        const old = oldFields.find((item) => item.key === field.key && !item.secret && item.valueOwner !== "systemApplication");
        const value = old ? values.value[field.key] ?? "" : "";
        return [field.key, field.inputType === "select" && !field.options?.some((option) => option.value === value) ? "" : value];
      }));
    values.value = retained;
    secrets.value = {};
    adoptDefinitionChanges.value = true;
    success.value = "已采用新要求，请补齐参数后保存。";
  }
  async function begin() {
    const query = options.target();
    const snapshot = state.value;
    const selected = method.value;
    if (!query || !snapshot || !selected || disabled.value) return;
    if (recovery.value) { await recoverOperation(); return; }
    if (needsDefinitionAdoption.value) { error.value = "当前方式定义已更新，请先核对并采用新定义。"; return; }
    if (!canPrepare.value) { error.value = "请填写此连接方式的必填参数。"; return; }
    const active = generation;
    const idempotencyKey = buildCommandIdempotencyKey("account");
    remember({ query, idempotencyKey });
    busy.value = true;
    error.value = "";
    success.value = "";
    secrets.value = {};
    try {
      const result = await prepareAccountConnectionParameters({
        ...query,
        expectedAccountVersion: snapshot.accountVersion,
        expectedIdentityVersion: snapshot.identityVersion,
        expectedAuthVersion: snapshot.authVersion,
        expectedCredentialVersion: snapshot.credentialVersion,
        expectedPlatformVersion: snapshot.platformVersion,
        methodKey: selected.key,
        values: Object.fromEntries(selected.fields.filter((field) => !field.secret)
          .map((field) => [field.key, values.value[field.key] ?? ""])),
        idempotencyKey,
        ...(adoptDefinitionChanges.value ? {
          adoptDefinitionChanges: true,
          ...(snapshot.definitionHash ? { expectedMethodDefinitionHash: snapshot.definitionHash } : {}),
        } : {}),
      });
      if (!sameTarget(query, active)) return;
      if (result.workspaceId !== query.workspaceId || result.accountId !== query.accountId) throw new Error("目标不匹配");
      remember({ query, idempotencyKey, commandId: result.commandId });
      pending.value = result;
      commandStatus.value = result.status;
      actionError.value = "";
      confirmationOpen.value = true;
    } catch (cause) {
      if (sameTarget(query, active)) {
        const failure = cause as RequestError;
        // 此Owner的prepare业务校验失败会完整回滚；22002可能指向原有幂等意图，仍需核对。
        const rejected = failure.status != null && failure.status < 500
          && failure.code != null && Number(failure.code) !== 200 && Number(failure.code) !== 22002;
        if (rejected) {
          clearRecovery();
          error.value = failure.message || "连接配置未保存，请核对参数并重新读取最新版本。";
        } else error.value = "连接参数准备结果尚未核实，请核对原操作。";
      }
    } finally {
      if (sameTarget(query, active)) busy.value = false;
    }
  }
  function close() {
    if (busy.value) return;
    confirmationOpen.value = false;
    secrets.value = {};
    actionError.value = "";
  }
  async function finish(query: AccountSnapshotQuery, active: number) {
    const finalStatus = commandStatus.value;
    pending.value = null;
    confirmationOpen.value = false;
    secrets.value = {};
    clearRecovery();
    const result = await getAccountConnectionParameters({ workspaceId: query.workspaceId, accountId: query.accountId });
    if (!sameTarget(query, active)) return;
    applyState(result, finalStatus !== "succeeded");
    actionError.value = "";
    if (finalStatus === "succeeded") success.value = "原配置操作已完成，已重新读取连接配置。";
    else if (finalStatus === "failed") error.value = "原配置操作失败，已重新读取当前参数。请核对后重新保存。";
    else if (finalStatus === "canceled") success.value = "原配置操作已取消，已重新读取当前参数。";
    options.onChanged();
  }
  async function recoverOperation() {
    const location = recovery.value;
    if (!location || disabled.value || !sameTarget(location.query)) return;
    const active = generation;
    busy.value = true;
    error.value = "";
    secrets.value = {};
    try {
      const recovered = await recoverAccountConnectionParameters({
        workspaceId: location.query.workspaceId, idempotencyKey: location.idempotencyKey,
      });
      const result = recovered.observed ? recovered.parameters : null;
      if (!sameTarget(location.query, active)) return;
      if (!result) { error.value = "尚未观察到原操作，请稍后继续核对。"; return; }
      if (result.workspaceId !== location.query.workspaceId || result.accountId !== location.query.accountId
        || location.commandId && result.commandId !== location.commandId) throw new Error("目标不匹配");
      const detail = await getCommandDetail({ workspaceId: result.workspaceId, commandId: result.commandId });
      if (!sameTarget(location.query, active)) return;
      requireOriginal(detail, location.query, result.commandId);
      if (["succeeded", "failed", "canceled"].includes(commandStatus.value)) {
        await finish(location.query, active);
        return;
      }
      remember({ ...location, commandId: result.commandId });
      pending.value = result;
      actionError.value = "";
      confirmationOpen.value = true;
    } catch {
      if (sameTarget(location.query, active)) error.value = "原操作暂时无法核对，请稍后继续。";
    } finally {
      if (sameTarget(location.query, active)) busy.value = false;
    }
  }
  async function submit() {
    const action = pending.value;
    if (!action || disabled.value || !sameTarget(action)) return;
    const active = generation;
    busy.value = true;
    actionError.value = "";
    try {
      const query = { workspaceId: action.workspaceId, commandId: action.commandId };
      const detail = await getCommandDetail(query);
      if (!sameTarget(action, active) || options.disabled()) return;
      requireOriginal(detail, action, action.commandId);
      if (commandStatus.value === "succeeded") { await finish(action, active); return; }
      if (["failed", "canceled"].includes(commandStatus.value)) {
        await finish(action, active);
        return;
      }
      const secretFields = action.fields.filter((field) => field.secret);
      const missing = secretFields.find((field) => field.required && !isSecretConfigured(field.key) && !secrets.value[field.key]?.trim());
      if (missing) { actionError.value = `请填写${missing.label}。`; return; }
      if (canReject.value) await confirmCommand({ ...query, decision: "confirmed", decisionJson: "{}" });
      else if (commandStatus.value !== "approved") throw new Error("确认状态无法执行");
      if (!sameTarget(action, active) || options.disabled()) return;
      const result = await executeAccountConnectionParameters({
        ...query,
        secretValues: Object.fromEntries(secretFields
          .filter((field) => Boolean(secrets.value[field.key]))
          .map((field) => [field.key, secrets.value[field.key]! ])),
      });
      if (!sameTarget(action, active)) return;
      pending.value = null;
      confirmationOpen.value = false;
      clearRecovery();
      applyState(result);
      success.value = "连接配置已保存。";
      options.onChanged();
    } catch (cause) {
      if (sameTarget(action, active)) {
        const failure = cause as RequestError;
        actionError.value = failure.code != null && Number(failure.code) !== 200 && failure.message
          ? failure.message
          : "保存结果尚未核实，请核对原操作。秘密需重新填写。";
      }
    } finally {
      if (sameTarget(action, active)) { secrets.value = {}; busy.value = false; }
    }
  }
  async function reject() {
    const action = pending.value;
    if (!action || disabled.value || !sameTarget(action)) return;
    const active = generation;
    busy.value = true;
    secrets.value = {};
    try {
      const query = { workspaceId: action.workspaceId, commandId: action.commandId };
      const detail = await getCommandDetail(query);
      if (!sameTarget(action, active)) return;
      requireOriginal(detail, action, action.commandId);
      if (canReject.value) {
        const canceled = await cancelCommand(query);
        if (!sameTarget(action, active)) return;
        requireOriginal(canceled, action, action.commandId);
      }
      if (commandStatus.value !== "canceled") { actionError.value = "原操作已不在待确认状态，请核对原操作。"; return; }
      await finish(action, active);
    } catch {
      if (sameTarget(action, active)) actionError.value = "取消结果尚未核实，请核对原操作。";
    } finally {
      if (sameTarget(action, active)) busy.value = false;
    }
  }
  /** 当前页的保存按钮就是确认意图；仍复用准备、确认、执行及原操作恢复。 */
  async function save() {
    const query = options.target();
    if (!query || disabled.value) return false;
    const active = generation;
    if (recovery.value && !pending.value) {
      await recoverOperation();
      return sameTarget(query, active) && !recovery.value && commandStatus.value === "succeeded" && !error.value;
    }
    const fields = pending.value?.fields ?? method.value?.fields ?? [];
    const invalid = fields.find((field) => field.secret && (
      field.required && !isSecretConfigured(field.key) && !secrets.value[field.key]?.trim()
      || (secrets.value[field.key]?.length ?? 0) > field.maxLength));
    if (invalid) { actionError.value = `请正确填写${invalid.label}。`; return false; }
    const secretDraft = { ...secrets.value };
    if (!pending.value) await begin();
    if (!sameTarget(query, active)) return false;
    secrets.value = secretDraft;
    if (!pending.value) return false;
    await submit();
    return sameTarget(query, active) && !pending.value && !recovery.value && !actionError.value && !error.value;
  }
  function discard() {
    if (busy.value) return;
    if (state.value) applyState(state.value);
    close();
  }
  watch(options.target, (query) => {
    generation++;
    request++;
    controller?.abort();
    state.value = null;
    methodKey.value = "";
    values.value = {};
    secrets.value = {};
    pending.value = null;
    recovery.value = null;
    confirmationOpen.value = false;
    loading.value = false;
    busy.value = false;
    error.value = "";
    success.value = "";
    actionError.value = "";
    adoptDefinitionChanges.value = false;
    if (query) {
      try {
        const saved = JSON.parse(getStudioSessionStorageItem(recoveryKey(query)) || "null") as RecoveryLocation | null;
        if (saved && saved.query?.workspaceId === query.workspaceId && saved.query.accountId === query.accountId
          && typeof saved.idempotencyKey === "string") recovery.value = saved;
      } catch { /* 恢复定位不作为授权依据。 */ }
      void reload();
    }
  }, { immediate: true, flush: "sync" });
  onScopeDispose(() => { disposed = true; generation++; controller?.abort(); secrets.value = {}; pending.value = null; });
  return {
    state, method, methodKey, values, secrets, pending, recovery, confirmationOpen, loading, busy,
    error, actionError, success, disabled, canPrepare, canReject, selectMethod, isSecretConfigured,
    reload, begin, close, recoverOperation, submit, reject, save,
    dirty, requiresAttention, discard,
    currentMethod, needsDefinitionAdoption, adoptDefinitionChanges, adoptCurrentDefinition, ordinaryFieldError,
  };
}
