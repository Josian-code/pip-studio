import { onScopeDispose, ref, watch } from "vue";
import { deletePlatformAccountRecord, getPlatformAccountIdentity, saveWorkspaceDefaultAccount } from "../../api";
import type { PlatformAccountIdentity, PlatformAccountSummary } from "../../api";

/** 默认与删除是显式空间操作；读取详情、选择和开始创作均不进入此流程。 */
export function useAccountDirectoryActions(options: {
  workspaceId: () => string;
  defaultAccountId: () => string | null;
  canManage: () => boolean;
  onChanged: () => void;
}) {
  const pendingDefault = ref<{ workspaceId: string; accountId: string | null; expectedDefaultAccountId: string | null; name: string } | null>(null);
  const pendingDelete = ref<{ workspaceId: string; account: PlatformAccountSummary; identity: PlatformAccountIdentity | null } | null>(null);
  const replacementDefaultAccountId = ref("");
  const loading = ref(false);
  const busy = ref(false);
  const error = ref("");
  let generation = 0;
  let controller: AbortController | null = null;
  const current = (workspaceId: string, active: number) => generation === active && options.workspaceId() === workspaceId;

  function openDefault(account: PlatformAccountSummary | null) {
    if (!options.canManage() || busy.value || !options.workspaceId()) return;
    if (account && account.workspaceId !== options.workspaceId()) return;
    error.value = "";
    pendingDefault.value = { workspaceId: options.workspaceId(), accountId: account?.id ?? null,
      expectedDefaultAccountId: options.defaultAccountId(), name: account?.name || "清除空间默认" };
  }
  async function confirmDefault() {
    const action = pendingDefault.value;
    if (!action || action.workspaceId !== options.workspaceId() || busy.value || !options.canManage()) return false;
    const active = generation;
    busy.value = true; error.value = "";
    try {
      await saveWorkspaceDefaultAccount({ workspaceId: action.workspaceId, accountId: action.accountId, expectedDefaultAccountId: action.expectedDefaultAccountId });
      if (!current(action.workspaceId, active)) return false;
      pendingDefault.value = null;
      options.onChanged();
      return true;
    } catch (cause) {
      if (current(action.workspaceId, active)) error.value = cause instanceof Error ? cause.message : "空间默认保存失败，请重新核对。";
      return false;
    } finally { if (current(action.workspaceId, active)) busy.value = false; }
  }
  async function readDeleteIdentity() {
    const action = pendingDelete.value;
    if (!action || action.workspaceId !== options.workspaceId() || busy.value || !options.canManage()) return;
    const active = ++generation;
    controller?.abort(); controller = new AbortController();
    loading.value = true; error.value = "";
    try {
      const identity = await getPlatformAccountIdentity({ workspaceId: action.workspaceId, accountId: action.account.id }, controller.signal);
      if (identity.id !== action.account.id || identity.workspaceId !== action.workspaceId) throw new Error("删除目标已变化，请重新核对。");
      if (current(action.workspaceId, active) && pendingDelete.value?.account.id === identity.id) pendingDelete.value.identity = identity;
    } catch (cause) {
      if (current(action.workspaceId, active)) error.value = cause instanceof Error ? cause.message : "删除目标读取失败，请重试。";
    } finally { if (current(action.workspaceId, active)) loading.value = false; }
  }
  function openDelete(account: PlatformAccountSummary) {
    if (!options.canManage() || busy.value || !options.workspaceId()) return;
    if (account.workspaceId !== options.workspaceId()) return;
    pendingDelete.value = { workspaceId: options.workspaceId(), account, identity: null };
    replacementDefaultAccountId.value = "";
    void readDeleteIdentity();
  }
  async function confirmDelete() {
    const action = pendingDelete.value;
    if (!action?.identity || action.workspaceId !== options.workspaceId() || busy.value || loading.value || !options.canManage()) return false;
    const active = generation;
    busy.value = true; error.value = "";
    try {
      await deletePlatformAccountRecord({ workspaceId: action.workspaceId, accountId: action.account.id,
        expectedVersion: action.identity.version,
        replacementDefaultAccountId: action.identity.workspaceDefault ? replacementDefaultAccountId.value || null : null });
      if (!current(action.workspaceId, active)) return false;
      pendingDelete.value = null;
      options.onChanged();
      return true;
    } catch (cause) {
      if (current(action.workspaceId, active)) error.value = cause instanceof Error ? cause.message : "账号删除失败，请重新核对。";
      return false;
    } finally { if (current(action.workspaceId, active)) busy.value = false; }
  }
  function close() {
    if (busy.value) return;
    generation++; controller?.abort();
    pendingDefault.value = null; pendingDelete.value = null; loading.value = false; error.value = "";
  }
  watch(options.workspaceId, () => { generation++; controller?.abort(); pendingDefault.value = null; pendingDelete.value = null; busy.value = false; loading.value = false; error.value = ""; });
  onScopeDispose(() => { generation++; controller?.abort(); });
  return { pendingDefault, pendingDelete, replacementDefaultAccountId, loading, busy, error,
    openDefault, confirmDefault, openDelete, readDeleteIdentity, confirmDelete, close };
}
