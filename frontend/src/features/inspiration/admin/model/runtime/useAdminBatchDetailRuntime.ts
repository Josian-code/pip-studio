import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useRoute, useRouter } from "vue-router";

import type { AppDataTableColumn } from "@/shared/ui";
import {
  cancelAdminExecutionTask,
  listAdminBatchResults,
  retryAdminExecutionTask,
  type AdminBatchResultItem,
  type AdminBatchResultPage,
} from "../../api";

export function useAdminBatchDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const jobId = computed(() => String(route.params["jobId"] || ""));
  const detail = ref<AdminBatchResultPage | null>(null);
  const rows = ref<AdminBatchResultItem[]>([]);
  const total = ref(0);
  const offset = ref(0);
  const limit = ref(30);
  const status = ref("");
  const reasonCode = ref("");
  const channelKey = ref("");
  const loading = ref(true);
  const error = ref("");
  const actionLoading = ref(false);
  let requestId = 0;
  let pollTimer: number | undefined;

  const columns: AppDataTableColumn[] = [
    { key: "channel", title: "渠道", minWidth: 230 },
    { key: "status", title: "结果", width: 110 },
    { key: "reasonCode", title: "原因码", minWidth: 190 },
    { key: "message", title: "结果说明", minWidth: 260 },
    { key: "action", title: "操作", width: 90, align: "right" },
  ];

  const statusOptions = [
    { label: "全部结果", value: "" },
    { label: "成功", value: "succeeded" },
    { label: "失败", value: "failed" },
    { label: "跳过", value: "skipped" },
    { label: "冲突", value: "conflict" },
    { label: "已取消", value: "cancelled" },
  ];

  const active = computed(
    () =>
      ["queued", "running", "pending"].includes(String(detail.value?.jobStatus || "").toLowerCase()) ||
      detail.value?.artifactStatus === "pending",
  );
  const canRetry = computed(
    () => !active.value && Number(detail.value?.failed || 0) + Number(detail.value?.conflicted || 0) > 0,
  );

  function statusColor(value: unknown) {
    const current = String(value || "").toLowerCase();
    if (["succeeded", "completed", "ready"].includes(current)) return "green";
    if (["failed", "missing", "timeout"].includes(current)) return "red";
    if (["conflict", "cancelled", "canceled", "skipped", "partial"].includes(current)) return "orange";
    return "blue";
  }

  async function load(silent = false) {
    const currentRequest = ++requestId;
    if (!silent) loading.value = true;
    error.value = "";
    try {
      const result = await listAdminBatchResults(jobId.value, {
        limit: limit.value,
        offset: offset.value,
        ...(status.value ? { status: status.value } : {}),
        ...(reasonCode.value.trim() ? { reasonCode: reasonCode.value.trim() } : {}),
        ...(channelKey.value.trim() ? { channelKey: channelKey.value.trim() } : {}),
      });
      if (currentRequest !== requestId) return;
      detail.value = result;
      rows.value = result.records || [];
      total.value = result.totalCount || 0;
    } catch (reason) {
      if (currentRequest !== requestId) return;
      error.value = reason instanceof Error ? reason.message : "批量任务详情加载失败";
    } finally {
      if (currentRequest === requestId && !silent) loading.value = false;
    }
  }

  function search() {
    offset.value = 0;
    void load();
  }

  function changePage(nextOffset: number) {
    offset.value = nextOffset;
    void load();
  }

  function openChannel(row: AdminBatchResultItem) {
    if (row.channelId) void router.push(`/admin/inspiration/news/channels/${row.channelId}`);
  }

  function goBack() {
    void router.push("/admin/inspiration/news/channels");
  }

  async function cancelJob() {
    if (!jobId.value || !active.value || actionLoading.value) return;
    actionLoading.value = true;
    error.value = "";
    try {
      await cancelAdminExecutionTask(jobId.value);
      await load(true);
    } catch (reason) {
      error.value = reason instanceof Error ? reason.message : "取消任务失败";
    } finally {
      actionLoading.value = false;
    }
  }

  async function retryJob() {
    if (!jobId.value || !canRetry.value || actionLoading.value) return;
    actionLoading.value = true;
    error.value = "";
    try {
      const result = await retryAdminExecutionTask(jobId.value);
      const nextJobId = result.task?.jobId || result.task?.id;
      if (!nextJobId) throw new Error(result.message || "重试任务未返回 Job ID");
      await router.replace(`/admin/inspiration/news/batches/${nextJobId}`);
      offset.value = 0;
      detail.value = null;
      rows.value = [];
      await load();
    } catch (reason) {
      error.value = reason instanceof Error ? reason.message : "重试任务失败";
    } finally {
      actionLoading.value = false;
    }
  }

  function startPolling() {
    if (pollTimer) window.clearInterval(pollTimer);
    pollTimer = window.setInterval(() => {
      if (document.visibilityState === "visible" && active.value) void load(true);
    }, 3000);
  }

  onMounted(() => {
    void load();
    startPolling();
  });

  onBeforeUnmount(() => {
    requestId++;
    if (pollTimer) window.clearInterval(pollTimer);
  });

  return {
    jobId,
    detail,
    rows,
    total,
    offset,
    limit,
    status,
    reasonCode,
    channelKey,
    loading,
    error,
    actionLoading,
    columns,
    statusOptions,
    active,
    canRetry,
    statusColor,
    load,
    search,
    changePage,
    openChannel,
    goBack,
    cancelJob,
    retryJob,
  };
}
