<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { ArrowLeft, RefreshCw, RotateCcw, XCircle } from "lucide-vue-next";
import { useRoute, useRouter } from "vue-router";
import { AppAlert, AppButton, AppCard, AppDataTable, AppInput, AppPagination, AppSelect, AppTag, type AppDataTableColumn } from "@/shared/ui";
import {
  cancelAdminExecutionTask,
  listAdminBatchResults,
  retryAdminExecutionTask,
  type AdminBatchResultItem,
  type AdminBatchResultPage,
} from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";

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

const active = computed(() => ["queued", "running", "pending"].includes(String(detail.value?.jobStatus || "").toLowerCase())
  || detail.value?.artifactStatus === "pending");
const canRetry = computed(() => !active.value && Number(detail.value?.failed || 0) + Number(detail.value?.conflicted || 0) > 0);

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
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div>
        <AppButton type="link" size="small" :icon="ArrowLeft" @click="goBack">返回渠道管理</AppButton>
        <h2>批量治理任务</h2>
        <p>Job {{ jobId }} · 任务状态与逐渠道结果分开显示</p>
      </div>
      <div class="admin-toolbar-actions">
        <AppButton v-if="active" :icon="XCircle" :loading="actionLoading" @click="cancelJob">取消任务</AppButton>
        <AppButton v-if="canRetry" :icon="RotateCcw" :loading="actionLoading" @click="retryJob">重试失败项</AppButton>
        <AppButton :icon="RefreshCw" :loading="loading" @click="load()">刷新</AppButton>
      </div>
    </div>

    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />
    <AppAlert v-else-if="detail?.artifactStatus === 'pending'" type="info" show-icon full-width message="任务正在执行，结果会在当前页面自动更新。" />
    <AppAlert v-else-if="detail?.artifactStatus === 'missing'" type="warning" show-icon full-width message="任务已经结束，但没有生成结果清单，请查看任务消息和审计记录。" />

    <div class="batch-summary-grid">
      <AppCard title="执行状态" :loading="loading">
        <dl class="admin-detail-list">
          <div><dt>治理动作</dt><dd>{{ labelOf(detail?.action) }}</dd></div>
          <div><dt>Command</dt><dd><AppTag :color="statusColor(detail?.commandStatus)">{{ labelOf(detail?.commandStatus) }}</AppTag><span v-if="detail?.commandId"> #{{ detail.commandId }}</span></dd></div>
          <div><dt>Job</dt><dd><AppTag :color="statusColor(detail?.jobStatus)">{{ labelOf(detail?.jobStatus) }}</AppTag></dd></div>
          <div><dt>结果清单</dt><dd><AppTag :color="statusColor(detail?.artifactStatus)">{{ labelOf(detail?.artifactStatus) }}</AppTag></dd></div>
          <div><dt>任务消息</dt><dd>{{ detail?.jobMessage || "未记录" }}</dd></div>
          <div><dt>结果时间</dt><dd>{{ formatAdminTime(detail?.artifactTime) }}</dd></div>
        </dl>
      </AppCard>

      <AppCard title="结果统计" :loading="loading">
        <div class="batch-metrics">
          <div><span>总数</span><strong>{{ formatCount(detail?.total) }}</strong></div>
          <div><span>成功</span><strong class="metric-success">{{ formatCount(detail?.succeeded) }}</strong></div>
          <div><span>失败</span><strong class="metric-danger">{{ formatCount(detail?.failed) }}</strong></div>
          <div><span>跳过</span><strong>{{ formatCount(detail?.skipped) }}</strong></div>
          <div><span>冲突</span><strong>{{ formatCount(detail?.conflicted) }}</strong></div>
          <div><span>取消</span><strong>{{ formatCount(detail?.cancelled) }}</strong></div>
        </div>
      </AppCard>
    </div>

    <AppCard class="batch-result-card" title="逐渠道结果" :loading="loading">
      <div class="batch-result-filters">
        <AppSelect :value="status" :options="statusOptions" @update:value="status = String($event || '')" />
        <AppInput v-model:value="reasonCode" placeholder="原因码" @keyup.enter="search" />
        <AppInput v-model:value="channelKey" placeholder="渠道名称或 Channel Key" @keyup.enter="search" />
        <AppButton type="primary" @click="search">查询</AppButton>
      </div>
      <AppDataTable :columns="columns" :rows="rows" row-key="channelId" empty-text="当前筛选没有结果">
        <template #cell-channel="{ record }"><strong>{{ record.channelKey || `渠道 ${record.channelId || '-'}` }}</strong><small class="admin-cell-subtitle">ID {{ record.channelId || "未记录" }}</small></template>
        <template #cell-status="{ record }"><AppTag :color="statusColor(record.status)">{{ labelOf(record.status) }}</AppTag></template>
        <template #cell-reasonCode="{ record }"><code>{{ record.reasonCode || "-" }}</code></template>
        <template #cell-message="{ record }">{{ record.message || "-" }}</template>
        <template #cell-action="{ record }"><AppButton v-if="record.channelId" type="link" size="small" @click="openChannel(record)">渠道详情</AppButton><span v-else>-</span></template>
      </AppDataTable>
      <div class="admin-list-footer">
        <span>共 {{ formatCount(total) }} 条结果 · {{ detail?.paginationMode === "artifact_rows" ? "数据库物理分页" : "兼容旧任务" }}</span>
        <AppPagination :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" />
      </div>
    </AppCard>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 6px 0 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.batch-summary-grid { display: grid; grid-template-columns: minmax(0, .9fr) minmax(0, 1.1fr); gap: 20px; }
.admin-detail-list { display: grid; gap: 0; margin: 0; }
.admin-detail-list div { display: flex; justify-content: space-between; gap: 18px; padding: 10px 0; border-bottom: 1px solid #eceef2; }
.admin-detail-list div:first-child { padding-top: 0; }
.admin-detail-list div:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-detail-list dt { color: #7e838e; font-size: 13px; }
.admin-detail-list dd { max-width: 72%; margin: 0; color: #242831; font-size: 13px; text-align: right; }
.batch-metrics { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
.batch-metrics div { display: grid; gap: 5px; padding: 13px; border: 1px solid #e5e7eb; border-radius: 7px; background: #fafbfc; }
.batch-metrics span { color: #777c86; font-size: 12px; }
.batch-metrics strong { color: #252931; font-size: 22px; line-height: 28px; }
.batch-metrics .metric-success { color: #15803d; }
.batch-metrics .metric-danger { color: #dc2626; }
.batch-result-filters { display: grid; grid-template-columns: 160px minmax(180px, .8fr) minmax(240px, 1.2fr) auto; gap: 10px; margin-bottom: 14px; }
.admin-cell-subtitle { display: block; margin-top: 3px; color: #8b909b; font-size: 12px; }
.admin-list-footer { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-top: 14px; color: #7c818c; font-size: 12px; }
code { color: #4b5563; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }
@media (max-width: 900px) { .batch-summary-grid { grid-template-columns: 1fr; } .batch-result-filters { grid-template-columns: 1fr 1fr; } }
@media (max-width: 640px) { .admin-page-toolbar, .admin-list-footer { display: block; } .admin-page-toolbar button, .admin-list-footer > :last-child { margin-top: 12px; } .batch-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); } .batch-result-filters { grid-template-columns: 1fr; } }
</style>
