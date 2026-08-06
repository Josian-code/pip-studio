<script setup lang="ts">
import { ArrowLeft, ExternalLink, Pencil, RefreshCw, RotateCcw, ShieldCheck, XCircle } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppConfirmModal, AppDataTable, AppPagination, AppTag } from "@/shared/ui";

import { formatAdminTime, formatCount, labelOf } from "../model";
import { useAdminChannelDetailRuntime } from "../model/runtime/useAdminChannelDetailRuntime";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminChannelEditor from "./InspirationNewsAdminChannelEditor.vue";

const {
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
  taskOpen,
  taskAction,
  taskLoading,
  taskError,
  taskNotice,
  taskJobId,
  taskDetail,
  taskActionLoading,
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
  cancelTask,
  retryTask,
  confirmTask,
  submitChannel,
  cancelPreview,
  confirmPreview,
  itemColumns,
  runColumns,
} = useAdminChannelDetailRuntime();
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
