<script setup lang="ts">
import { Layers3, Pencil, Plus, RefreshCw, Search } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppDataTable, AppInput, AppModal, AppPagination, AppSelect, AppTag, AppTextarea } from "@/shared/ui";
import { formatAdminTime, formatCount, labelOf } from "../model";
import type { AdminBatchAction } from "../api";
import { useAdminChannelListRuntime } from "../model/runtime/useAdminChannelListRuntime";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminChannelEditor from "./InspirationNewsAdminChannelEditor.vue";
import InspirationNewsAdminPlatformPicker from "./InspirationNewsAdminPlatformPicker.vue";

const {
  rows,
  total,
  loading,
  error,
  editorOpen,
  editorError,
  editorLoading,
  editorChannel,
  previewOpen,
  previewLoading,
  previewError,
  preview,
  columns,
  selectionMode,
  batchOpen,
  batchStage,
  batchAction,
  batchCatalog,
  batchVisible,
  batchFollowable,
  batchPlatformId,
  batchHotlistEnabled,
  batchSubscriptionEnabled,
  batchReason,
  batchLoading,
  batchError,
  batchPreview,
  batchJobId,
  batchNotice,
  keyword,
  platformKey,
  status,
  collectMode,
  capabilityFilter,
  sourceScope,
  entryType,
  inspirationType,
  catalogVisibility,
  followable,
  configStatus,
  complianceStatus,
  manualRequired,
  issueStatus,
  limit,
  offset,
  statusOptions,
  modeOptions,
  capabilityOptions,
  sourceScopeOptions,
  entryTypeOptions,
  inspirationTypeOptions,
  catalogVisibilityOptions,
  yesNoOptions,
  configStatusOptions,
  complianceStatusOptions,
  issueStatusOptions,
  pageSizes,
  hasFilters,
  batchActionOptions,
  catalogOptions,
  booleanOptions,
  selectedRowKeys,
  selectedCount,
  hasSelection,
  batchActionLabel,
  previewEligibleCount,
  batchCanSubmit,
  load,
  search,
  changePage,
  changeLimit,
  openChannel,
  capability,
  clearSelection,
  updateSelectedRows,
  selectAllFiltered,
  openBatch,
  closeBatch,
  previewBatch,
  submitBatch,
  openBatchJob,
  openCreate,
  openEdit,
  submitChannel,
  cancelPreview,
  confirmPreview,
} = useAdminChannelListRuntime();
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar"><div><h2>渠道管理</h2><p>渠道是采集、订阅、目录和状态治理的核心运行对象。</p></div><div class="admin-toolbar-actions"><AppButton :icon="Plus" type="primary" @click="openCreate">新增渠道</AppButton><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div></div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />
    <AppAlert v-if="batchNotice" type="info" show-icon full-width :message="batchNotice">
      <AppButton v-if="batchJobId" type="link" size="small" @click="openBatchJob">查看任务详情</AppButton>
    </AppAlert>
    <AppCard v-if="hasSelection" class="admin-selection-bar">
      <div class="admin-selection-content">
        <strong>已选择 {{ formatCount(selectedCount) }} 条渠道</strong>
        <span v-if="selectionMode === 'filter'">当前为按筛选条件全选，执行前会重新校验命中范围。</span>
        <span v-else>当前只选择了已加载页面中的渠道。</span>
        <div class="admin-selection-actions">
          <AppButton v-if="selectionMode !== 'filter' && total > selectedCount" size="small" @click="selectAllFiltered">按当前筛选全选 {{ formatCount(total) }} 条</AppButton>
          <AppButton size="small" :icon="Layers3" type="primary" @click="openBatch">批量治理</AppButton>
          <AppButton size="small" @click="clearSelection">取消选择</AppButton>
        </div>
      </div>
    </AppCard>
    <AppCard class="admin-filter-card"><div class="admin-filter-grid"><AppInput v-model:value="keyword" placeholder="搜索渠道名称、Key" @keyup.enter="search"><template #prefix><Search class="size-4 text-studio-faint" /></template></AppInput><AppInput v-model:value="platformKey" placeholder="平台 Key" @keyup.enter="search" /><AppSelect :value="status" :options="statusOptions" @update:value="status = String($event || '')" /><AppSelect :value="collectMode" :options="modeOptions" @update:value="collectMode = String($event || '')" /><AppSelect :value="capabilityFilter" :options="capabilityOptions" @update:value="capabilityFilter = String($event || '')" /><AppSelect :value="sourceScope" :options="sourceScopeOptions" @update:value="sourceScope = String($event || '')" /><AppSelect :value="entryType" :options="entryTypeOptions" @update:value="entryType = String($event || '')" /><AppSelect :value="inspirationType" :options="inspirationTypeOptions" @update:value="inspirationType = String($event || '')" /><AppSelect :value="catalogVisibility" :options="catalogVisibilityOptions" @update:value="catalogVisibility = String($event || '')" /><AppSelect :value="followable" :options="yesNoOptions" @update:value="followable = String($event || '')" /><AppSelect :value="configStatus" :options="configStatusOptions" @update:value="configStatus = String($event || '')" /><AppSelect :value="complianceStatus" :options="complianceStatusOptions" @update:value="complianceStatus = String($event || '')" /><AppSelect :value="manualRequired" :options="yesNoOptions" @update:value="manualRequired = String($event || '')" /><AppSelect :value="issueStatus" :options="issueStatusOptions" @update:value="issueStatus = String($event || '')" /><AppButton type="primary" @click="search">查询</AppButton><AppButton v-if="hasFilters" @click="keyword = ''; platformKey = ''; status = ''; collectMode = ''; capabilityFilter = ''; sourceScope = ''; entryType = ''; inspirationType = ''; catalogVisibility = ''; followable = ''; configStatus = ''; complianceStatus = ''; manualRequired = ''; issueStatus = ''; search()">清空筛选</AppButton></div></AppCard>
    <AppCard :loading="loading"><AppDataTable :columns="columns" :rows="rows" row-key="channelId" :selectable="true" :selected-row-keys="selectedRowKeys" empty-text="当前筛选没有渠道" @update:selected-row-keys="updateSelectedRows"><template #cell-channelName="{ record }"><button class="admin-link-button" @click="openChannel(record)"><strong>{{ record.channelName }}</strong><small>{{ record.channelKey }} · {{ labelOf(record.sourceScope) }}</small></button></template><template #cell-platformName="{ record }">{{ record.platformName || "未归属平台" }}<small class="admin-cell-subtitle">{{ record.platformKey || "-" }}</small></template><template #cell-capability="{ record }"><AppTag :color="record.hotlistEnabled && record.subscriptionEnabled ? 'purple' : record.hotlistEnabled ? 'blue' : record.subscriptionEnabled ? 'green' : 'orange'">{{ capability(record) }}</AppTag></template><template #cell-collectMode="{ record }">{{ labelOf(record.collectMode) }}</template><template #cell-lifecycleStatus="{ record }"><AppTag :color="record.lifecycleStatus === 'active' ? 'green' : record.lifecycleStatus === 'disabled' ? 'red' : 'orange'">{{ labelOf(record.lifecycleStatus) }}</AppTag></template><template #cell-collectable="{ record }"><AppTag :color="record.collectable ? 'green' : 'orange'">{{ record.collectable ? '可执行' : '阻断' }}</AppTag><small v-if="!record.collectable" class="admin-cell-subtitle">{{ record.collectBlockReasonCode || "未知原因" }}</small></template><template #cell-lastSuccessTime="{ record }">{{ formatAdminTime(record.lastSuccessTime) }}</template><template #cell-action="{ record }"><div class="admin-row-actions"><AppButton type="link" size="small" :icon="Pencil" @click="openEdit(record)">编辑</AppButton><AppButton type="link" size="small" @click="openChannel(record)">详情</AppButton></div></template></AppDataTable><div class="admin-list-footer"><span class="admin-result-note">共 {{ formatCount(total) }} 条，服务端物理分页</span><AppSelect :value="limit" :options="pageSizes" size="small" @update:value="changeLimit" /><AppPagination :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" /></div></AppCard>

    <InspirationNewsAdminChannelEditor :open="editorOpen" :channel="editorChannel" :loading="editorLoading" :error="editorError" @update:open="editorOpen = $event" @submit="submitChannel" />
    <InspirationNewsAdminChangePreview :open="previewOpen" :preview="preview" :error="previewError" :confirm-loading="previewLoading" title="确认渠道变更" @update:open="previewOpen = $event" @cancel="cancelPreview" @confirm="confirmPreview" />
    <AppModal
      :open="batchOpen"
      :title="batchStage === 'form' ? `批量治理：${batchActionLabel}` : '确认批量治理影响'"
      :description="batchStage === 'form' ? '先选择动作和参数，再生成服务端影响预览。' : '执行只使用服务端冻结的预览快照，阻断对象不会进入任务。'"
      size="lg"
      :confirm-loading="batchLoading"
      :mask-closable="false"
      @update:open="batchOpen = $event"
    >
      <div v-if="batchError" class="mb-4"><AppAlert type="error" show-icon full-width :message="batchError" /></div>
      <div v-if="batchStage === 'form'" class="batch-form-grid">
        <label class="batch-field"><span>治理动作</span><AppSelect :value="batchAction" :options="batchActionOptions" @update:value="batchAction = $event as AdminBatchAction" /></label>
        <label v-if="batchAction === 'set_catalog_visible'" class="batch-field"><span>目录范围</span><AppSelect :value="batchCatalog" :options="catalogOptions" @update:value="batchCatalog = $event as 'hotlist' | 'subscription' | 'both'" /></label>
        <label v-if="batchAction === 'set_catalog_visible'" class="batch-field"><span>是否展示</span><AppSelect :value="batchVisible" :options="booleanOptions" @update:value="batchVisible = Boolean($event)" /></label>
        <label v-if="batchAction === 'set_followable'" class="batch-field"><span>是否允许新关注</span><AppSelect :value="batchFollowable" :options="booleanOptions" @update:value="batchFollowable = Boolean($event)" /></label>
        <label v-if="batchAction === 'change_platform'" class="batch-field"><span>目标平台</span><InspirationNewsAdminPlatformPicker v-model="batchPlatformId" /></label>
        <label v-if="batchAction === 'change_capability'" class="batch-field"><span>热榜能力</span><AppSelect :value="batchHotlistEnabled" :options="booleanOptions" @update:value="batchHotlistEnabled = Boolean($event)" /></label>
        <label v-if="batchAction === 'change_capability'" class="batch-field"><span>订阅能力</span><AppSelect :value="batchSubscriptionEnabled" :options="booleanOptions" @update:value="batchSubscriptionEnabled = Boolean($event)" /></label>
        <div class="batch-selection-summary"><AppTag color="blue">{{ selectionMode === 'filter' ? '按筛选快照' : '明确渠道 ID' }}</AppTag><span>将处理 {{ formatCount(selectedCount) }} 条渠道，当前筛选条件会一并冻结。</span></div>
        <label class="batch-field batch-field-wide"><span>处理原因 <em>必填</em></span><AppTextarea v-model:value="batchReason" :rows="3" placeholder="说明本次批量治理的原因和预期影响" /></label>
      </div>
      <div v-else-if="batchPreview" class="batch-preview-stack">
        <div class="batch-preview-metrics"><div><span>筛选命中</span><strong>{{ formatCount(batchPreview.matchedCount) }}</strong></div><div><span>可执行</span><strong>{{ formatCount(previewEligibleCount) }}</strong></div><div><span>阻断</span><strong>{{ formatCount(batchPreview.blockedCount) }}</strong></div><div><span>已有订阅</span><strong>{{ formatCount(batchPreview.affectedSubscriptionCount) }}</strong></div><div><span>工作区</span><strong>{{ formatCount(batchPreview.affectedWorkspaceCount) }}</strong></div></div>
        <AppAlert v-if="batchPreview.blockedCount" type="warning" show-icon full-width message="部分渠道会被阻断或在执行时跳过，系统不会强行修改这些对象。" />
        <AppAlert v-if="batchPreview.blockingReasonCodes?.length" type="error" show-icon full-width message="预览存在阻断原因，请返回修改筛选或动作参数."><template #default><div class="flex flex-wrap gap-2"><AppTag v-for="code in batchPreview.blockingReasonCodes" :key="code" color="orange">{{ code }}</AppTag></div></template></AppAlert>
        <div class="batch-preview-meta"><span>动作：{{ batchActionLabel }}</span><span>风险：{{ labelOf(batchPreview.riskLevel) }}</span><span>快照有效至：{{ formatAdminTime(batchPreview.expiresTime) }}</span></div>
        <label class="batch-field"><span>处理原因 <em>必填</em></span><AppTextarea v-model:value="batchReason" :rows="3" placeholder="说明本次批量治理的原因和预期影响" /></label>
      </div>
      <template #footer>
        <AppButton :disabled="batchLoading" @click="batchStage === 'preview' ? batchStage = 'form' : closeBatch()">{{ batchStage === 'preview' ? '返回修改' : '取消' }}</AppButton>
        <AppButton v-if="batchStage === 'form'" type="primary" :loading="batchLoading" @click="previewBatch">生成影响预览</AppButton>
        <AppButton v-else type="primary" :disabled="!batchCanSubmit" :loading="batchLoading" @click="submitBatch">确认创建任务</AppButton>
      </template>
    </AppModal>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions, .admin-row-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-selection-bar { padding: 12px 16px; }
.admin-selection-content { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 14px; }
.admin-selection-content > span { color: #737782; font-size: 13px; }
.admin-selection-actions { display: inline-flex; flex-wrap: wrap; gap: 8px; margin-left: auto; }
.admin-filter-card { padding: 14px 16px; }
.admin-filter-grid { display: grid; grid-template-columns: minmax(220px, 1.4fr) repeat(4, minmax(140px, 0.75fr)) auto auto; gap: 10px; align-items: center; }
.admin-link-button { display: grid; gap: 3px; padding: 0; border: 0; background: transparent; color: #2563eb; text-align: left; cursor: pointer; }
.admin-link-button small, .admin-cell-subtitle { color: #8b909b; font-size: 12px; }
.admin-cell-subtitle { display: block; margin-top: 3px; }
.admin-list-footer { display: flex; align-items: center; justify-content: flex-end; gap: 12px; padding-top: 14px; }
.admin-result-note { margin-right: auto; color: #81858f; font-size: 12px; }
.batch-form-grid, .batch-preview-stack { display: grid; gap: 16px; }
.batch-form-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
.batch-field { display: grid; gap: 7px; color: #555b66; font-size: 13px; }
.batch-field-wide, .batch-selection-summary { grid-column: 1 / -1; }
.batch-field em { color: #dc2626; font-style: normal; }
.batch-selection-summary { display: flex; align-items: center; gap: 10px; padding: 11px 13px; border: 1px solid #e5e7eb; border-radius: 8px; background: #fafbfc; color: #6b7280; font-size: 13px; }
.batch-preview-metrics { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 10px; }
.batch-preview-metrics > div { display: grid; gap: 5px; padding: 12px; border: 1px solid #e5e7eb; border-radius: 8px; background: #fafbfc; }
.batch-preview-metrics span { color: #737782; font-size: 12px; }
.batch-preview-metrics strong { color: #20232a; font-size: 20px; line-height: 24px; }
.batch-preview-meta { display: flex; flex-wrap: wrap; gap: 12px 20px; color: #737782; font-size: 12px; }
@media (max-width: 1100px) { .admin-filter-grid { grid-template-columns: repeat(3, minmax(150px, 1fr)); } }
@media (max-width: 900px) { .batch-preview-metrics { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 720px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-filter-grid, .batch-form-grid { grid-template-columns: 1fr; } .admin-list-footer { align-items: stretch; flex-direction: column; } .admin-result-note { margin-right: 0; } .admin-selection-actions { width: 100%; margin-left: 0; } .batch-preview-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
</style>
