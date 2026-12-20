import { computed, ref, shallowRef } from "vue";
import { defineStore } from "pinia";
import type { RequestError } from "@/shared/api/request";
import { getTaskOverview, type TaskOverview, type TaskReference } from "../../api/task-feed.api";

/** 活动期间每 5 秒校准，空闲每分钟检查一次，失败最多退避到一分钟。 */
const ACTIVE_INTERVAL_MS = 5_000;
const IDLE_INTERVAL_MS = 60_000;
/** 登录态、工作空间读取和任务归属业务码，撤权时不能保留旧快照。 */
const ACCESS_ERRORS = new Set([10002, 11001, 12001, 22011, 22021]);

export function isTaskAccessError(error: unknown) {
  const value = error as RequestError | undefined;
  return ACCESS_ERRORS.has(Number(value?.code)) || value?.status === 401 || value?.status === 403;
}

/** 工作台只有一个摘要请求和计时器。速览开关与任务详情 SSE 的生命周期相互独立。 */
export const useTaskFeedStore = defineStore("task-feed", () => {
  const workspaceId = ref("");
  const memberKey = ref("");
  const overview = shallowRef<TaskOverview | null>(null);
  const error = ref("");
  const loading = ref(false);
  const open = ref(false);
  const selectedJobId = ref("");
  const visible = ref(true);
  const denied = ref(false);
  const refreshKey = ref(0);
  const historyPath = ref("");
  const historyScroll = ref(0);
  const cursors = ref<string[]>([]);
  const revision = computed(() => overview.value?.revision ?? "");
  const counts = computed(() => overview.value?.counts);
  const references = computed(() => {
    const byId = new Map<string, TaskReference>();
    for (const item of overview.value?.related ?? []) {
      const keys = [item.itemId && "item:" + item.itemId, item.commandId && "command:" + item.commandId];
      for (const key of keys) {
        if (key && (!byId.has(key) || (item.bucket === "attention" && byId.get(key)?.bucket !== "attention"))) {
          byId.set(key, item);
        }
      }
    }
    return byId;
  });

  /** 最近创作按原 Command 定位，作品按内容 ID 定位。禁止使用旧文章或草稿编号猜测。 */
  function related(itemId: unknown, commandId?: string | null) {
    if (commandId) return references.value.get("command:" + commandId);
    return itemId ? references.value.get("item:" + String(itemId)) : undefined;
  }

  let controller: AbortController | null = null;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let failures = 0;
  let pending = false;
  let baseline = true;

  function cancelRead() {
    clearTimeout(timer);
    controller?.abort();
    controller = null;
    loading.value = false;
    pending = false;
    baseline = true;
  }

  function closePanel() {
    open.value = false;
    selectedJobId.value = "";
  }

  /** 身份、权限或空间变化先清除旧数据，再从服务端建立新基线。 */
  function bind(workspace: string, identity: string) {
    if (workspace === workspaceId.value && identity === memberKey.value) return;
    cancelRead();
    closePanel();
    overview.value = null;
    historyPath.value = "";
    historyScroll.value = 0;
    cursors.value = [];
    error.value = "";
    failures = 0;
    denied.value = false;
    workspaceId.value = workspace;
    memberKey.value = identity;
    if (workspace && identity) void refresh();
  }

  function setVisible(value: boolean) {
    visible.value = value;
    if (!value) cancelRead();
    else void refresh();
  }

  /** 查询失败保留快照，权限错误立即失效。多个受理信号只补一次读取。 */
  async function refresh() {
    if (!workspaceId.value || !memberKey.value || !visible.value) return;
    if (controller) {
      pending = true;
      return;
    }
    clearTimeout(timer);
    const current = new AbortController();
    controller = current;
    loading.value = true;
    try {
      const snapshot = await getTaskOverview(
        workspaceId.value,
        baseline ? undefined : overview.value?.asOf,
        current.signal
      );
      if (controller !== current || current.signal.aborted) return;
      if (snapshot.workspaceId !== workspaceId.value) throw new Error("任务空间已变化");
      if (overview.value && snapshot.asOf < overview.value.asOf) return;
      if (error.value) refreshKey.value++;
      overview.value = baseline ? { ...snapshot, changes: [] } : snapshot;
      denied.value = false;
      baseline = false;
      failures = 0;
      error.value = "";
    } catch (cause) {
      if (controller !== current || current.signal.aborted) return;
      if (isTaskAccessError(cause)) {
        denied.value = true;
        overview.value = null;
        selectedJobId.value = "";
      }
      error.value = denied.value ? "当前空间的任务已不可访问" : "任务更新中断";
      baseline = true;
      failures++;
    } finally {
      if (controller === current) {
        controller = null;
        loading.value = false;
        const delay = failures
          ? Math.min(IDLE_INTERVAL_MS, ACTIVE_INTERVAL_MS * 2 ** (failures - 1))
          : overview.value?.inFlight
            ? ACTIVE_INTERVAL_MS
            : IDLE_INTERVAL_MS;
        if (pending) {
          pending = false;
          void refresh();
        } else if (visible.value) timer = setTimeout(refresh, delay);
      }
    }
  }

  function showPanel(jobId = "") {
    selectedJobId.value = jobId;
    open.value = true;
    void refresh();
  }

  /** 业务页取得 Job 或人工核对成功时即时刷新，不乐观补数量。 */
  function changed(workspace: string) {
    if (workspace !== workspaceId.value) return;
    refreshKey.value++;
    void refresh();
  }

  return {
    workspaceId,
    memberKey,
    overview,
    loading,
    error,
    denied,
    open,
    selectedJobId,
    visible,
    counts,
    revision,
    historyPath,
    historyScroll,
    cursors,
    refreshKey,
    refresh,
    bind,
    setVisible,
    related,
    changed,
    showPanel,
    closePanel,
  };
});
