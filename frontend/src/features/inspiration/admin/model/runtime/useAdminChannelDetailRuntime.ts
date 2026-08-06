import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  cancelAdminExecutionTask,
  getAdminChannel,
  getAdminExecutionTask,
  getAdminSubscriptionSummary,
  listAdminChannelItems,
  listAdminRuns,
  previewAdminChannelChange,
  retryAdminExecutionTask,
  submitAdminChannelTask,
  updateAdminChannel,
  type AdminChangePreview,
  type AdminChannel,
  type AdminChannelCreatePayload,
  type AdminChannelItem,
  type AdminChannelUpdatePayload,
  type AdminExecutionTask,
  type AdminRun,
  type AdminSubscriptionSummary,
} from "../../api";
import type { AppDataTableColumn } from "@/shared/ui";

export function useAdminChannelDetailRuntime() {
const route = useRoute();
const router = useRouter();
const channelId = computed(() => String(route.params["channelId"] || ""));
const channel = ref<AdminChannel | null>(null);
const subscription = ref<AdminSubscriptionSummary | null>(null);
const items = ref<AdminChannelItem[]>([]);
const itemTotal = ref(0);
const runs = ref<AdminRun[]>([]);
const loading = ref(true);
const error = ref("");
const editorOpen = ref(false);
const editorError = ref("");
const editorLoading = ref(false);
const previewOpen = ref(false);
const previewLoading = ref(false);
const previewError = ref("");
const preview = ref<AdminChangePreview | null>(null);
const pendingPayload = ref<AdminChannelUpdatePayload | null>(null);
const taskOpen = ref(false);
const taskAction = ref<"collect" | "validate" | "recover">("collect");
const taskLoading = ref(false);
const taskError = ref("");
const taskNotice = ref("");
const taskJobId = ref<number | null>(null);
const taskDetail = ref<AdminExecutionTask | null>(null);
const taskActionLoading = ref(false);
let taskPollTimer: number | undefined;
let taskRequestId = 0;
const itemOffset = ref(0);
const itemLimit = 30;
const itemColumns: AppDataTableColumn[] = [
  { key: "title", title: "内容", minWidth: 280 },
  { key: "publishedTime", title: "发布时间", width: 160 },
  { key: "currentRankNo", title: "原始排名", width: 90, align: "right" },
  { key: "heatScore", title: "热度分", width: 90, align: "right" },
  { key: "presenceStatus", title: "存在状态", width: 110 },
  { key: "lastSeenTime", title: "最近看到", width: 160 },
];
const runColumns: AppDataTableColumn[] = [
  { key: "startedTime", title: "开始时间", width: 160 },
  { key: "status", title: "结果", width: 100 },
  { key: "fetchedCount", title: "抓取", width: 80, align: "right" },
  { key: "normalizedCount", title: "有效", width: 80, align: "right" },
  { key: "errorCode", title: "错误", minWidth: 160 },
  { key: "action", title: "操作", width: 80, align: "right" },
];

interface TaskResultSummary {
  errorCode?: unknown;
  failedCount?: unknown;
  itemCount?: unknown;
  refreshedCount?: unknown;
  validationStatus?: unknown;
}

const taskActive = computed(() => ["queued", "running"].includes(String(taskDetail.value?.status || "").toLowerCase()));
const taskCanRetry = computed(() => ["failed", "timeout", "canceled", "cancelled"].includes(String(taskDetail.value?.status || "").toLowerCase()));
const taskOutput = computed<TaskResultSummary>(() => {
  try {
    return JSON.parse(taskDetail.value?.outputJson || "{}") as TaskResultSummary;
  } catch {
    return {};
  }
});

async function load() {
  loading.value = true;
  error.value = "";
  try {
    const [channelResult, subscriptionResult, itemResult, runResult] = await Promise.all([
      getAdminChannel(channelId.value),
      getAdminSubscriptionSummary(channelId.value),
      listAdminChannelItems(channelId.value, { limit: itemLimit, offset: itemOffset.value }),
      listAdminRuns({ channelId: channelId.value, limit: 8, offset: 0 }),
    ]);
    channel.value = channelResult;
    subscription.value = subscriptionResult;
    items.value = itemResult.records || [];
    itemTotal.value = itemResult.totalCount || 0;
    runs.value = runResult.records || [];
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "渠道详情加载失败";
  } finally {
    loading.value = false;
  }
}

function capability() { if (channel.value?.hotlistEnabled && channel.value?.subscriptionEnabled) return "双能力"; if (channel.value?.hotlistEnabled) return "仅热榜"; if (channel.value?.subscriptionEnabled) return "仅订阅"; return "未启用"; }
function changeItemPage(nextOffset: number) { itemOffset.value = nextOffset; void load(); }

function openRun(run: AdminRun) {
  if (run.recordId) {
    void router.push(`/admin/inspiration/news/runs/${run.recordId}`);
  }
}

function openItem(item: AdminChannelItem) {
  if (!item.itemId) return;
  void router.push(`/admin/inspiration/news/channels/${encodeURIComponent(channelId.value)}/items/${item.itemId}`);
}

function openEdit() {
  editorError.value = "";
  editorOpen.value = true;
}

function taskLabel(action: "collect" | "validate" | "recover") {
  return action === "validate" ? "联网验证" : action === "recover" ? "恢复采集" : "立即采集";
}

function taskTarget() {
  return `${taskLabel(taskAction.value)}：${channel.value?.channelName || channelId.value}`;
}

function canCollect() {
  return Boolean(channel.value?.collectable);
}

function canValidate() {
  return Boolean(channel.value && channel.value.entryType === "executable_channel" && channel.value.complianceStatus !== "blocked");
}

function canRecover() {
  return Boolean(channel.value?.manualRequired && channel.value.lifecycleStatus === "restricted");
}

function openTask(action: "collect" | "validate" | "recover") {
  taskAction.value = action;
  taskError.value = "";
  taskOpen.value = true;
}

function openTaskDetail() {
  if (!taskJobId.value) return;
  void router.push({ path: "/tasks/detail", query: { jobId: String(taskJobId.value) } });
}

function taskStatusColor(value: unknown) {
  const current = String(value || "").toLowerCase();
  if (["completed", "succeeded"].includes(current)) return "green";
  if (["failed", "timeout"].includes(current)) return "red";
  if (["canceled", "cancelled"].includes(current)) return "orange";
  return "blue";
}

function openLatestRun() {
  const latest = runs.value.find((run) => run.recordId);
  if (latest) openRun(latest);
}

async function loadTask(silent = false) {
  if (!taskJobId.value) return;
  const currentRequest = ++taskRequestId;
  if (!silent) taskActionLoading.value = true;
  try {
    const result = await getAdminExecutionTask(taskJobId.value);
    if (currentRequest !== taskRequestId) return;
    const wasActive = taskActive.value;
    taskDetail.value = result.task || null;
    taskNotice.value = taskDetail.value?.message || taskNotice.value;
    if (wasActive && !taskActive.value && !editorOpen.value && !previewOpen.value) {
      await load();
    }
  } catch (reason) {
    if (currentRequest === taskRequestId) {
      taskError.value = reason instanceof Error ? reason.message : "任务状态加载失败";
    }
  } finally {
    if (currentRequest === taskRequestId && !silent) taskActionLoading.value = false;
  }
}

function startTaskPolling() {
  if (taskPollTimer) window.clearInterval(taskPollTimer);
  taskPollTimer = window.setInterval(() => {
    if (document.visibilityState === "visible" && taskActive.value) void loadTask(true);
  }, 3000);
}

async function cancelTask() {
  if (!taskJobId.value || !taskActive.value || taskActionLoading.value) return;
  taskActionLoading.value = true;
  taskError.value = "";
  try {
    await cancelAdminExecutionTask(taskJobId.value);
    await loadTask(true);
  } catch (reason) {
    taskError.value = reason instanceof Error ? reason.message : "取消任务失败";
  } finally {
    taskActionLoading.value = false;
  }
}

async function retryTask() {
  if (!taskJobId.value || !taskCanRetry.value || taskActionLoading.value) return;
  taskActionLoading.value = true;
  taskError.value = "";
  try {
    const result = await retryAdminExecutionTask(taskJobId.value);
    const nextJobId = result.task?.jobId || result.task?.id;
    if (!nextJobId) throw new Error(result.message || "重试任务未返回 Job ID");
    taskJobId.value = Number(nextJobId);
    taskDetail.value = result.task || null;
    taskNotice.value = result.message || "重试任务已提交";
    await loadTask(true);
  } catch (reason) {
    taskError.value = reason instanceof Error ? reason.message : "重试任务失败";
  } finally {
    taskActionLoading.value = false;
  }
}

function newIdempotencyKey() {
  return globalThis.crypto?.randomUUID?.() || `admin-${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

async function confirmTask() {
  if (!channel.value) return;
  taskLoading.value = true;
  taskError.value = "";
  try {
    const result = await submitAdminChannelTask({
      channelId: channel.value.channelId,
      action: taskAction.value,
      idempotencyKey: newIdempotencyKey(),
      ...(taskAction.value === "recover" ? { reason: "管理员在资讯后台确认恢复采集" } : {}),
    });
    taskOpen.value = false;
    taskJobId.value = result.jobId ?? null;
    taskNotice.value = result.alreadyActive ? `已有任务正在处理：Job ${result.jobId ?? "未知"}` : `${taskLabel(taskAction.value)}任务已受理：Job ${result.jobId ?? "未知"}`;
    taskDetail.value = result.jobId ? {
      id: result.jobId,
      jobId: result.jobId,
      commandId: result.commandId ?? null,
      status: result.jobStatus ?? null,
      message: result.message ?? null,
    } : null;
    await loadTask(true);
    await load();
  } catch (reason) {
    taskError.value = reason instanceof Error ? reason.message : `${taskLabel(taskAction.value)}任务受理失败`;
  } finally {
    taskLoading.value = false;
  }
}

async function submitChannel(payload: AdminChannelCreatePayload | AdminChannelUpdatePayload) {
  editorError.value = "";
  editorLoading.value = true;
  try {
    const updatePayload = payload as AdminChannelUpdatePayload;
    pendingPayload.value = updatePayload;
    previewError.value = "";
    previewOpen.value = true;
    previewLoading.value = true;
    preview.value = await previewAdminChannelChange(updatePayload);
  } catch (reason) {
    const message = reason instanceof Error ? reason.message : "渠道变更预览失败";
    if (previewOpen.value) previewError.value = message;
    else editorError.value = message;
  } finally {
    editorLoading.value = false;
    previewLoading.value = false;
  }
}

function cancelPreview() {
  if (previewLoading.value) return;
  previewOpen.value = false;
  preview.value = null;
  pendingPayload.value = null;
}

async function confirmPreview() {
  if (!preview.value || !pendingPayload.value) return;
  previewLoading.value = true;
  previewError.value = "";
  try {
    channel.value = await updateAdminChannel({ ...pendingPayload.value, previewToken: preview.value.previewToken });
    cancelPreview();
    editorOpen.value = false;
    await load();
  } catch (reason) {
    previewError.value = reason instanceof Error ? reason.message : "渠道更新失败";
  } finally {
    previewLoading.value = false;
  }
}

onMounted(() => {
  void load();
  startTaskPolling();
});

onBeforeUnmount(() => {
  taskRequestId++;
  if (taskPollTimer) window.clearInterval(taskPollTimer);
});
  return {
    route,
    router,
    channelId,
    channel,
    subscription,
    items,
    itemTotal,
    runs,
    loading,
    error,
    editorOpen,
    editorError,
    editorLoading,
    previewOpen,
    previewLoading,
    previewError,
    preview,
    pendingPayload,
    taskOpen,
    taskAction,
    taskLoading,
    taskError,
    taskNotice,
    taskJobId,
    taskDetail,
    taskActionLoading,
    taskRequestId,
    itemOffset,
    itemLimit,
    taskActive,
    taskCanRetry,
    taskOutput,
    load,
    capability,
    changeItemPage,
    openRun,
    openItem,
    openEdit,
    taskLabel,
    taskTarget,
    canCollect,
    canValidate,
    canRecover,
    openTask,
    openTaskDetail,
    taskStatusColor,
    openLatestRun,
    loadTask,
    startTaskPolling,
    cancelTask,
    retryTask,
    newIdempotencyKey,
    confirmTask,
    submitChannel,
    cancelPreview,
    confirmPreview,
    itemColumns,
    runColumns,
  };
}
