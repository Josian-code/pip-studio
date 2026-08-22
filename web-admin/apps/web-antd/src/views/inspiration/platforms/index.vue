<script setup lang="ts">
import type { VbenFormSchema } from '#/adapter/form';
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type {
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '#/features/inspiration/api';
import type { AdminPlatformListFilters } from '#/features/inspiration/model/runtime/useAdminPlatformListRuntime';

import { Page } from '@vben/common-ui';

import { Avatar, Button, Space, Tag, message } from 'ant-design-vue';
import { Pencil, Plus } from 'lucide-vue-next';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminPlatformListRuntime } from '#/features/inspiration/model/runtime/useAdminPlatformListRuntime';
import { getPipAssetUrl } from '#/lib/pip-entry';

import PlatformChangePreviewModal from './platform-change-preview-modal.vue';
import PlatformEditorDrawer from './platform-editor-drawer.vue';

const {
  channelCapabilityOptions,
  channelCollectModeOptions,
  channelIssueOptions,
  channelSourceOptions,
  cancelPreview,
  catalogVisibilityOptions,
  closeEditor,
  confirmPreview,
  editorError,
  editorLoading,
  editorOpen,
  editorPlatform,
  initialFilters,
  initialPage,
  initialPageSize,
  defaultRegionOptions,
  lifecycleStatusOptions,
  logoStatusOptions,
  openCreate,
  openEdit,
  openPlatform,
  pendingPayload,
  platformTypeOptions,
  preview,
  previewError,
  previewLoading,
  previewOpen,
  queryPlatforms,
  submitPlatform,
} = useAdminPlatformListRuntime();

function selectProps(options: Array<{ label: string; value: string }>) {
  return {
    allowClear: true,
    options,
    placeholder: '请选择',
  };
}

const formSchema: VbenFormSchema[] = [
  {
    component: 'Input',
    componentProps: {
      allowClear: true,
      placeholder: '平台名称、Key 或别名',
    },
    defaultValue: initialFilters.keyword,
    fieldName: 'keyword',
    label: '搜索平台',
  },
  {
    component: 'Select',
    componentProps: selectProps(lifecycleStatusOptions),
    defaultValue: initialFilters.lifecycleStatus,
    fieldName: 'lifecycleStatus',
    label: '平台生命周期',
  },
  {
    component: 'Select',
    componentProps: selectProps(defaultRegionOptions),
    defaultValue: initialFilters.defaultRegion,
    fieldName: 'defaultRegion',
    label: '默认区域',
  },
  {
    component: 'Select',
    componentProps: selectProps(platformTypeOptions),
    defaultValue: initialFilters.platformType,
    fieldName: 'platformType',
    label: '平台类型',
  },
  {
    component: 'Select',
    componentProps: selectProps(channelCapabilityOptions),
    defaultValue: initialFilters.capability,
    fieldName: 'capability',
    label: '所属渠道能力',
  },
  {
    component: 'Select',
    componentProps: selectProps(channelCollectModeOptions),
    defaultValue: initialFilters.collectMode,
    fieldName: 'collectMode',
    label: '所属渠道采集方式',
  },
  {
    component: 'Select',
    componentProps: selectProps(channelSourceOptions),
    defaultValue: initialFilters.sourceScope,
    fieldName: 'sourceScope',
    label: '所属渠道来源',
  },
  {
    component: 'Select',
    componentProps: selectProps(catalogVisibilityOptions),
    defaultValue: initialFilters.catalogVisibility,
    fieldName: 'catalogVisibility',
    label: '前台目录入口',
  },
  {
    component: 'Select',
    componentProps: selectProps(channelIssueOptions),
    defaultValue: initialFilters.issueStatus,
    fieldName: 'issueStatus',
    label: '渠道异常情况',
  },
  {
    component: 'Select',
    componentProps: selectProps(logoStatusOptions),
    defaultValue: initialFilters.logoStatus,
    fieldName: 'logoStatus',
    label: 'Logo 状态',
  },
];

const gridOptions: VxeTableGridOptions<AdminPlatform> = {
  columns: [
    {
      align: 'left',
      field: 'platformName',
      minWidth: 210,
      slots: { default: 'platformName' },
      title: '平台名称',
    },
    {
      align: 'left',
      field: 'platformKey',
      minWidth: 170,
      slots: { default: 'platformKey' },
      title: '平台标识',
    },
    {
      align: 'left',
      field: 'platformType',
      slots: { default: 'platformType' },
      title: '平台类型',
      width: 116,
    },
    {
      align: 'left',
      field: 'capability',
      minWidth: 220,
      slots: { default: 'capability' },
      title: '渠道能力',
    },
    {
      align: 'left',
      field: 'channelCount',
      minWidth: 190,
      slots: { default: 'channelCount' },
      title: '渠道概况',
    },
    {
      align: 'left',
      field: 'platformStatus',
      minWidth: 180,
      slots: { default: 'platformStatus' },
      title: '平台状态',
    },
    {
      align: 'left',
      field: 'healthStatus',
      slots: { default: 'healthStatus' },
      minWidth: 190,
      title: '采集运行',
    },
    {
      align: 'left',
      field: 'users',
      minWidth: 170,
      slots: { default: 'users' },
      title: '用户数据',
    },
    {
      align: 'left',
      field: 'action',
      fixed: 'right',
      slots: { default: 'action' },
      title: '操作',
      width: 130,
    },
  ],
  height: 'auto',
  headerAlign: 'left',
  keepSource: true,
  pagerConfig: {
    currentPage: initialPage,
    pageSize: initialPageSize,
    pageSizes: [10, 20, 30, 50, 100],
  },
  proxyConfig: {
    autoLoad: true,
    ajax: {
      query: async ({ page }, formValues) =>
        queryPlatforms(
          page.currentPage,
          page.pageSize,
          formValues as AdminPlatformListFilters,
        ),
    },
  },
  cellConfig: {
    height: 78,
  },
  rowConfig: {
    keyField: 'platformId',
  },
  toolbarConfig: {
    custom: true,
    export: false,
    refresh: true,
    search: true,
    zoom: true,
  },
  virtualYConfig: {
    scrollToTopOnChange: true,
  },
};

const [Grid, gridApi] = useVbenVxeGrid<AdminPlatform>({
  formOptions: {
    collapsed: true,
    schema: formSchema,
    showCollapseButton: true,
    submitOnEnter: true,
  },
  gridOptions,
});

function lifecycleColor(value: unknown) {
  if (value === 'active') return 'green';
  if (value === 'disabled') return 'red';
  if (value === 'restricted') return 'volcano';
  return 'orange';
}

function healthColor(value: unknown) {
  if (value === 'healthy' || value === 'normal') return 'green';
  if (value === 'unknown') return 'blue';
  if (value === 'critical' || value === 'failed') return 'red';
  return 'orange';
}

function healthLabel(value: unknown) {
  const labels: Record<string, string> = {
    abnormal: '异常',
    critical: '严重异常',
    degraded: '降级',
    healthy: '正常',
    normal: '正常',
    unknown: '待采集',
    warning: '需关注',
  };
  const key = String(value || 'unknown');
  return labels[key] || labelOf(key);
}

function capabilityCount(
  label: string,
  configuredValue: null | number | undefined,
  availableValue: null | number | undefined,
) {
  const configured = Number(configuredValue || 0);
  const available = Number(availableValue || 0);
  return available < configured
    ? `${label} ${available}/${configured} 可用`
    : `${label} ${available} 可用`;
}

function platformLogoUrl(value: null | string | undefined) {
  return getPipAssetUrl(value, import.meta.env.BASE_URL);
}

function changeEditorOpen(open: boolean) {
  if (open) editorOpen.value = true;
  else closeEditor();
}

async function handleSubmit(
  payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload,
) {
  const creating = !editorPlatform.value;
  await submitPlatform(payload);
  if (creating && !editorOpen.value && !editorError.value) {
    message.success('平台已创建');
    await gridApi.reload();
  }
}

async function handleConfirmPreview() {
  await confirmPreview();
  if (!previewError.value && !editorOpen.value) {
    previewOpen.value = false;
    preview.value = null;
    pendingPayload.value = null;
    message.success('平台已更新');
    await gridApi.query();
  }
}
</script>

<template>
  <div class="h-full">
    <Page
      auto-content-height
      description="统一维护平台资料、渠道归属和前台展示状态。"
      title="平台管理"
    >
      <Grid table-title="平台列表">
        <template #toolbar-tools>
          <Button type="primary" @click="openCreate">
            <template #icon><Plus :size="16" /></template>
            新增平台
          </Button>
        </template>

        <template #platformName="{ row }">
          <div class="flex min-w-0 items-center gap-3">
            <Avatar
              shape="square"
              :size="36"
              :src="platformLogoUrl(row.logoUrl) || undefined"
            >
              {{ row.platformName?.slice(0, 1) }}
            </Avatar>
            <Button
              class="h-auto min-w-0 max-w-full p-0 text-left"
              type="link"
              @click="openPlatform(row)"
            >
              <span class="block truncate font-medium">{{
                row.platformName
              }}</span>
            </Button>
          </div>
        </template>

        <template #platformKey="{ row }">
          <span class="font-mono text-sm text-muted-foreground">
            {{ row.platformKey }}
          </span>
        </template>

        <template #platformType="{ row }">
          {{ labelOf(row.platformType) }}
        </template>

        <template #capability="{ row }">
          <Space wrap :size="[4, 4]">
            <Tag
              v-if="Number(row.configuredHotlistChannelCount || 0) > 0"
              :color="
                Number(row.availableHotlistChannelCount || 0) > 0
                  ? 'blue'
                  : 'orange'
              "
            >
              {{
                capabilityCount(
                  '热榜',
                  row.configuredHotlistChannelCount,
                  row.availableHotlistChannelCount,
                )
              }}
            </Tag>
            <Tag
              v-if="Number(row.configuredSubscriptionChannelCount || 0) > 0"
              :color="
                Number(row.availableSubscriptionChannelCount || 0) > 0
                  ? 'green'
                  : 'orange'
              "
            >
              {{
                capabilityCount(
                  '订阅',
                  row.configuredSubscriptionChannelCount,
                  row.availableSubscriptionChannelCount,
                )
              }}
            </Tag>
            <Tag
              v-if="
                !Number(row.configuredHotlistChannelCount || 0) &&
                !Number(row.configuredSubscriptionChannelCount || 0)
              "
            >
              未配置渠道能力
            </Tag>
          </Space>
        </template>

        <template #channelCount="{ row }">
          <div class="space-y-1 whitespace-nowrap text-sm">
            <div>
              共
              <strong class="font-semibold">{{
                formatCount(row.channelCount)
              }}</strong>
              个
            </div>
            <div class="text-xs text-muted-foreground">
              可执行 {{ formatCount(row.executableChannelCount) }} · 模板
              {{ formatCount(row.templateChannelCount) }} · 异常
              {{ formatCount(row.abnormalChannelCount) }}
            </div>
          </div>
        </template>

        <template #platformStatus="{ row }">
          <Space wrap :size="[4, 4]">
            <Tag :color="lifecycleColor(row.lifecycleStatus)">
              {{ labelOf(row.lifecycleStatus) }}
            </Tag>
            <Tag :color="row.catalogVisible ? 'blue' : 'default'">
              {{ row.catalogVisible ? '目录可见' : '目录隐藏' }}
            </Tag>
          </Space>
        </template>

        <template #healthStatus="{ row }">
          <div class="space-y-1 whitespace-nowrap">
            <Tag :color="healthColor(row.healthStatus)">
              {{ healthLabel(row.healthStatus) }}
            </Tag>
            <div class="text-xs text-muted-foreground">
              最近成功 {{ formatAdminTime(row.lastSuccessTime) }}
            </div>
          </div>
        </template>

        <template #users="{ row }">
          <div class="flex items-center gap-3 whitespace-nowrap text-sm">
            <span class="text-muted-foreground">
              收藏
              <strong class="ml-1 font-semibold text-foreground">
                {{ formatCount(row.favoriteUserCount) }}
              </strong>
            </span>
            <span class="text-muted-foreground">
              订阅
              <strong class="ml-1 font-semibold text-foreground">
                {{ formatCount(row.subscriptionCount) }}
              </strong>
            </span>
          </div>
        </template>

        <template #action="{ row }">
          <Space :size="4">
            <Button size="small" type="link" @click.stop="openPlatform(row)">
              详情
            </Button>
            <Button size="small" type="link" @click.stop="openEdit(row)">
              <template #icon><Pencil :size="14" /></template>
              编辑
            </Button>
          </Space>
        </template>

        <template #empty>
          <div class="py-8 text-sm text-muted-foreground">当前筛选没有平台</div>
        </template>
      </Grid>
    </Page>

    <PlatformEditorDrawer
      :error="editorError"
      :loading="editorLoading"
      :open="editorOpen"
      :platform="editorPlatform"
      @submit="handleSubmit"
      @update:open="changeEditorOpen"
    />
    <PlatformChangePreviewModal
      :confirm-loading="previewLoading"
      :error="previewError"
      :open="previewOpen"
      :preview="preview"
      @cancel="cancelPreview"
      @confirm="handleConfirmPreview"
    />
  </div>
</template>
