<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { ArrowLeft, ExternalLink, Pencil, RefreshCw, RotateCcw, ShieldCheck, XCircle } from "lucide-vue-next";
import { useRoute, useRouter } from "vue-router";
import { AppAlert, AppButton, AppCard, AppConfirmModal, AppDataTable, AppPagination, AppTag, type AppDataTableColumn } from "@/shared/ui";
import {
  getAdminChannel,
  getAdminExecutionTask,
  getAdminSubscriptionSummary,
  listAdminChannelItems,
  listAdminRuns,
  previewAdminChannelChange,
  retryAdminExecutionTask,
  submitAdminChannelTask,
  cancelAdminExecutionTask,
  updateAdminChannel,
  type AdminChangePreview,
  type AdminChannel,
  type AdminChannelCreatePayload,
  type AdminChannelItem,
  type AdminChannelUpdatePayload,
  type AdminExecutionTask,
  type AdminRun,
  type AdminSubscriptionSummary,
} from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminChannelEditor from "./InspirationNewsAdminChannelEditor.vue";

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
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar"><div><AppButton type="link" size="small" :icon="ArrowLeft" @click="router.push({ path: '/admin/inspiration/news/channels', query: route.query })">返回渠道列表</AppButton><h2>{{ channel?.channelName || `渠道 ${channelId}` }}</h2><p>{{ channel?.platformName || "未归属平台" }} · {{ channel?.channelKey || "" }}</p></div><div class="admin-toolbar-actions"><AppButton :icon="RefreshCw" :disabled="!canCollect()" @click="openTask('collect')">立即采集</AppButton><AppButton :icon="ShieldCheck" :disabled="!canValidate()" @click="openTask('validate')">联网验证</AppButton><AppButton :icon="RotateCcw" :disabled="!canRecover()" @click="openTask('recover')">恢复采集</AppButton><AppButton :icon="Pencil" :disabled="!channel" @click="openEdit">编辑渠道</AppButton><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div></div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />
    <AppAlert v-if="taskError" type="error" show-icon full-width :message="taskError" />
    <AppAlert v-if="taskNotice && !taskDetail" type="info" show-icon full-width :message="taskNotice" />

    <AppCard v-if="taskDetail" title="最近后台任务" :loading="taskActionLoading">
      <div class="task-status-row">
        <div>
          <strong>{{ taskLabel(taskAction) }}</strong>
          <span>Job {{ taskJobId }} · {{ taskDetail.message || taskNotice || "任务状态已更新" }}</span>
        </div>
        <AppTag :color="taskStatusColor(taskDetail.status)">{{ labelOf(taskDetail.status) }}</AppTag>
      </div>
      <dl class="task-result-grid">
        <div><dt>开始时间</dt><dd>{{ formatAdminTime(taskDetail.startedAt) }}</dd></div>
        <div><dt>结束时间</dt><dd>{{ formatAdminTime(taskDetail.finishedAt) }}</dd></div>
        <div v-if="taskOutput.validationStatus"><dt>验证结果</dt><dd>{{ labelOf(taskOutput.validationStatus) }} · {{ formatCount(taskOutput.itemCount) }} 条</dd></div>
        <div v-else><dt>采集结果</dt><dd>有效 {{ formatCount(taskOutput.refreshedCount) }} · 失败 {{ formatCount(taskOutput.failedCount) }}</dd></div>
        <div><dt>结果码</dt><dd>{{ taskOutput.errorCode || taskOutput.validationStatus || taskDetail.status || "未记录" }}</dd></div>
      </dl>
      <div class="task-actions">
        <AppButton :icon="ExternalLink" @click="openTaskDetail">任务详情</AppButton>
        <AppButton v-if="runs.some((run) => run.recordId)" :icon="ExternalLink" @click="openLatestRun">采集记录 / 失败证据</AppButton>
        <AppButton v-if="taskActive" :icon="XCircle" :loading="taskActionLoading" @click="cancelTask">取消任务</AppButton>
        <AppButton v-if="taskCanRetry" :icon="RotateCcw" :loading="taskActionLoading" @click="retryTask">重试任务</AppButton>
      </div>
    </AppCard>

    <div class="admin-detail-grid"><AppCard title="渠道能力与状态" :loading="loading"><dl class="admin-detail-list"><div><dt>能力</dt><dd><AppTag color="blue">{{ capability() }}</AppTag></dd></div><div><dt>来源 / 采集</dt><dd>{{ labelOf(channel?.sourceKind) }} / {{ labelOf(channel?.collectMode) }}</dd></div><div><dt>生命周期</dt><dd><AppTag :color="channel?.lifecycleStatus === 'active' ? 'green' : channel?.lifecycleStatus === 'disabled' ? 'red' : 'orange'">{{ labelOf(channel?.lifecycleStatus) }}</AppTag></dd></div><div><dt>配置状态</dt><dd>{{ labelOf(channel?.configStatus) }}</dd></div><div><dt>采集判定</dt><dd><AppTag :color="channel?.collectable ? 'green' : 'orange'">{{ channel?.collectable ? "可执行" : "不可执行" }}</AppTag></dd></div><div><dt>阻断原因</dt><dd>{{ channel?.collectBlockReasonCode || "none" }}</dd></div><div><dt>下次采集</dt><dd>{{ formatAdminTime(channel?.nextCollectTime) }}</dd></div></dl></AppCard><AppCard title="订阅与 WebSub" :loading="loading"><dl class="admin-detail-list"><div><dt>有效订阅</dt><dd>{{ formatCount(subscription?.subscriptionCount) }}</dd></div><div><dt>工作区数</dt><dd>{{ formatCount(subscription?.workspaceCount) }}</dd></div><div><dt>灵感类型</dt><dd>{{ Object.entries(subscription?.inspirationTypeCounts || {}).map(([key, value]) => `${labelOf(key)} ${value}`).join(' · ') || '暂无统计' }}</dd></div><div><dt>WebSub</dt><dd>{{ labelOf(subscription?.webSubStatus) }}</dd></div><div><dt>验证状态</dt><dd>{{ labelOf(subscription?.webSubVerificationStatus) }}</dd></div><div><dt>最近成功</dt><dd>{{ formatAdminTime(channel?.lastSuccessTime || subscription?.asOfTime) }}</dd></div></dl></AppCard></div>

    <AppCard title="渠道内容事实" :loading="loading"><AppDataTable :columns="itemColumns" :rows="items" row-key="itemId" empty-text="该渠道暂无内容事实"><template #cell-title="{ record }"><button class="admin-item-link" @click="openItem(record)"><strong>{{ record.title }}</strong><small class="admin-cell-subtitle">{{ record.author || record.contentFormat || "" }}</small></button></template><template #cell-publishedTime="{ record }">{{ formatAdminTime(record.publishedTime) }}</template><template #cell-currentRankNo="{ record }">{{ record.currentRankNo ?? "未记录" }}</template><template #cell-heatScore="{ record }">{{ record.heatScore ?? "未知" }}</template><template #cell-presenceStatus="{ record }"><AppTag :color="record.presenceStatus === 'present' ? 'green' : 'orange'">{{ labelOf(record.presenceStatus) }}</AppTag></template><template #cell-lastSeenTime="{ record }">{{ formatAdminTime(record.lastSeenTime) }}</template></AppDataTable><AppPagination class="admin-pagination" :limit="itemLimit" :offset="itemOffset" :total="itemTotal" :loading="loading" @change="changeItemPage" /></AppCard>
    <AppCard title="最近采集记录" :loading="loading"><AppDataTable :columns="runColumns" :rows="runs" row-key="recordId" empty-text="暂无采集记录"><template #cell-startedTime="{ record }">{{ formatAdminTime(record.startedTime) }}</template><template #cell-status="{ record }"><AppTag :color="record.status === 'succeeded' || record.status === 'partial_failed' ? 'green' : record.status === 'failed' || record.status === 'timeout' ? 'red' : 'orange'">{{ labelOf(record.status) }}</AppTag></template><template #cell-errorCode="{ record }">{{ record.errorCode || record.statusReason || "-" }}</template><template #cell-action="{ record }"><AppButton type="link" size="small" @click="openRun(record)">查看</AppButton></template></AppDataTable></AppCard>

    <InspirationNewsAdminChannelEditor :open="editorOpen" :channel="channel" :loading="editorLoading" :error="editorError" @update:open="editorOpen = $event" @submit="submitChannel" />
    <InspirationNewsAdminChangePreview :open="previewOpen" :preview="preview" :error="previewError" :confirm-loading="previewLoading" title="确认渠道变更" @update:open="previewOpen = $event" @cancel="cancelPreview" @confirm="confirmPreview" />
    <AppConfirmModal v-model:open="taskOpen" :title="`确认${taskLabel(taskAction)}`" :target="taskTarget()" target-label="任务" :description="taskAction === 'validate' ? '验证来源访问和解析能力，不写入当前渠道事实。' : taskAction === 'recover' ? '仅对人工介入渠道恢复采集，不会解除合规阻断。' : '创建一个渠道级异步采集任务。'" ok-text="提交任务" tone="normal" :confirm-loading="taskLoading" @confirm="confirmTask" />
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 6px 0 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-detail-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; }
.admin-detail-list { display: grid; gap: 0; margin: 0; }
.admin-detail-list div { display: flex; justify-content: space-between; gap: 18px; padding: 11px 0; border-bottom: 1px solid #eceef2; }
.admin-detail-list div:first-child { padding-top: 0; }
.admin-detail-list div:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-detail-list dt { color: #7e838e; font-size: 13px; }
.admin-detail-list dd { max-width: 70%; margin: 0; color: #242831; font-size: 13px; text-align: right; }
.admin-cell-subtitle { display: block; margin-top: 3px; color: #8b909b; font-size: 12px; }
.admin-item-link { display: block; width: 100%; padding: 0; border: 0; background: transparent; color: #2563eb; text-align: left; cursor: pointer; }
.task-status-row { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.task-status-row > div { display: grid; gap: 4px; }
.task-status-row span { color: #767b85; font-size: 13px; }
.task-result-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin: 16px 0 0; }
.task-result-grid div { min-width: 0; padding: 11px 12px; border: 1px solid #e7e9ed; border-radius: 7px; background: #fafbfc; }
.task-result-grid dt { color: #7e838e; font-size: 12px; }
.task-result-grid dd { overflow: hidden; margin: 5px 0 0; color: #242831; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.task-actions { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 14px; }
.admin-pagination { margin-top: 14px; }
@media (max-width: 900px) { .task-result-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 760px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-detail-grid, .task-result-grid { grid-template-columns: 1fr; } }
</style>
