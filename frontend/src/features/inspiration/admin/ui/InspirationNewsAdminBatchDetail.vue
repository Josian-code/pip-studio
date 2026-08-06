<script setup lang="ts">
import { ArrowLeft, RefreshCw, RotateCcw, XCircle } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppDataTable, AppInput, AppPagination, AppSelect, AppTag } from "@/shared/ui";
import { formatAdminTime, formatCount, labelOf } from "../model";
import { useAdminBatchDetailRuntime } from "../model/runtime/useAdminBatchDetailRuntime";

const {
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
} = useAdminBatchDetailRuntime();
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
