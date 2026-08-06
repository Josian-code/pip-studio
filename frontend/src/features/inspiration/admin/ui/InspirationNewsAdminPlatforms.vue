<script setup lang="ts">
import { Pencil, Plus, RefreshCw, Search } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppDataTable, AppInput, AppPagination, AppSelect, AppTag } from "@/shared/ui";
import { formatAdminTime, formatCount, labelOf } from "../model";
import { useAdminPlatformListRuntime } from "../model/runtime/useAdminPlatformListRuntime";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminPlatformEditor from "./InspirationNewsAdminPlatformEditor.vue";

const {
  rows,
  total,
  loading,
  error,
  editorOpen,
  editorError,
  editorLoading,
  editorPlatform,
  previewOpen,
  previewLoading,
  previewError,
  preview,
  columns,
  keyword,
  status,
  region,
  collectMode,
  platformType,
  capabilityFilter,
  sourceScope,
  catalogVisibility,
  issueStatus,
  logoStatus,
  limit,
  offset,
  statusOptions,
  regionOptions,
  modeOptions,
  platformTypeOptions,
  capabilityOptions,
  sourceScopeOptions,
  catalogVisibilityOptions,
  issueStatusOptions,
  logoStatusLabels,
  logoStatusOptions,
  pageSizes,
  hasFilters,
  load,
  search,
  changePage,
  changeLimit,
  openPlatform,
  openCreate,
  openEdit,
  submitPlatform,
  cancelPreview,
  confirmPreview,
} = useAdminPlatformListRuntime();
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div><h2>平台管理</h2><p>平台是用户入口，业务能力和运行状态由所属渠道聚合。</p></div>
      <div class="admin-toolbar-actions"><AppButton :icon="Plus" type="primary" @click="openCreate">新增平台</AppButton><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div>
    </div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <AppCard class="admin-filter-card">
      <div class="admin-filter-grid">
        <AppInput v-model:value="keyword" placeholder="搜索平台名称、Key" @keyup.enter="search"><template #prefix><Search class="size-4 text-studio-faint" /></template></AppInput>
        <AppSelect :value="status" :options="statusOptions" @update:value="status = String($event || '')" />
        <AppSelect :value="region" :options="regionOptions" @update:value="region = String($event || '')" />
        <AppSelect :value="collectMode" :options="modeOptions" @update:value="collectMode = String($event || '')" />
        <AppSelect :value="platformType" :options="platformTypeOptions" @update:value="platformType = String($event || '')" />
        <AppSelect :value="capabilityFilter" :options="capabilityOptions" @update:value="capabilityFilter = String($event || '')" />
        <AppSelect :value="sourceScope" :options="sourceScopeOptions" @update:value="sourceScope = String($event || '')" />
        <AppSelect :value="catalogVisibility" :options="catalogVisibilityOptions" @update:value="catalogVisibility = String($event || '')" />
        <AppSelect :value="issueStatus" :options="issueStatusOptions" @update:value="issueStatus = String($event || '')" />
        <AppSelect :value="logoStatus" :options="logoStatusOptions" @update:value="logoStatus = String($event || '')" />
        <AppButton type="primary" @click="search">查询</AppButton>
        <AppButton v-if="hasFilters" @click="keyword = ''; status = ''; region = ''; collectMode = ''; platformType = ''; capabilityFilter = ''; sourceScope = ''; catalogVisibility = ''; issueStatus = ''; logoStatus = ''; search()">清空筛选</AppButton>
      </div>
    </AppCard>

    <AppCard :loading="loading">
      <AppDataTable :columns="columns" :rows="rows" row-key="platformId" empty-text="当前筛选没有平台">
        <template #cell-platformName="{ record }"><button class="admin-link-button" @click="openPlatform(record)"><strong>{{ record.platformName }}</strong><small>{{ record.platformKey }} · {{ record.region || "未设置区域" }}</small></button></template>
        <template #cell-lifecycleStatus="{ record }"><AppTag :color="record.lifecycleStatus === 'active' ? 'green' : record.lifecycleStatus === 'disabled' ? 'red' : 'orange'">{{ labelOf(record.lifecycleStatus) }}</AppTag></template>
        <template #cell-channelCount="{ record }">{{ formatCount(record.channelCount) }}</template>
        <template #cell-availableHotlistChannelCount="{ record }">{{ formatCount(record.availableHotlistChannelCount) }}</template>
        <template #cell-availableSubscriptionChannelCount="{ record }">{{ formatCount(record.availableSubscriptionChannelCount) }}</template>
        <template #cell-logoStatus="{ record }"><AppTag :color="record.logoStatus === 'brand_logo' ? 'green' : record.logoStatus === 'missing_logo' ? 'red' : 'orange'">{{ logoStatusLabels[record.logoStatus || ''] || "未知" }}</AppTag></template>
        <template #cell-healthStatus="{ record }"><AppTag :color="record.healthStatus === 'healthy' ? 'green' : record.healthStatus === 'unknown' ? 'blue' : 'orange'">{{ labelOf(record.healthStatus) }}</AppTag></template>
        <template #cell-lastSuccessTime="{ record }">{{ formatAdminTime(record.lastSuccessTime) }}</template>
        <template #cell-action="{ record }"><div class="admin-row-actions"><AppButton type="link" size="small" :icon="Pencil" @click="openEdit(record)">编辑</AppButton><AppButton type="link" size="small" @click="openPlatform(record)">详情</AppButton></div></template>
      </AppDataTable>
      <div class="admin-list-footer"><AppSelect :value="limit" :options="pageSizes" size="small" @update:value="changeLimit" /><AppPagination :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" /></div>
    </AppCard>

    <InspirationNewsAdminPlatformEditor
      :open="editorOpen"
      :platform="editorPlatform"
      :loading="editorLoading"
      :error="editorError"
      @update:open="editorOpen = $event"
      @submit="submitPlatform"
    />
    <InspirationNewsAdminChangePreview
      :open="previewOpen"
      :preview="preview"
      :error="previewError"
      :confirm-loading="previewLoading"
      title="确认平台变更"
      @update:open="previewOpen = $event"
      @cancel="cancelPreview"
      @confirm="confirmPreview"
    />
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions, .admin-row-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-filter-card { padding: 14px 16px; }
.admin-filter-grid { display: grid; grid-template-columns: minmax(220px, 1.4fr) repeat(4, minmax(140px, 0.75fr)) auto auto; gap: 10px; align-items: center; }
.admin-link-button { display: grid; gap: 3px; padding: 0; border: 0; background: transparent; color: #2563eb; text-align: left; cursor: pointer; }
.admin-link-button small { color: #8b909b; font-size: 12px; }
.admin-list-footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding-top: 14px; }
@media (max-width: 1100px) { .admin-filter-grid { grid-template-columns: repeat(3, minmax(150px, 1fr)); } }
@media (max-width: 720px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-filter-grid { grid-template-columns: 1fr; } .admin-list-footer { align-items: stretch; flex-direction: column; } }
</style>
