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

import PlatformEditorDrawer from './platform-editor-drawer.vue';

const {
  catalogVisibilityOptions,
  closeEditor,
  editorError,
  editorLoading,
  editorOpen,
  editorPlatform,
  initialFilters,
  initialPage,
  initialPageSize,
  accessRegionOptions,
  healthStatusOptions,
  nsfwOptions,
  openCreate,
  openEdit,
  openPlatform,
  platformTypeOptions,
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
    componentProps: selectProps(accessRegionOptions),
    defaultValue: initialFilters.accessRegion,
    fieldName: 'accessRegion',
    label: '平台归属',
  },
  {
    component: 'Select',
    componentProps: selectProps(nsfwOptions),
    defaultValue: initialFilters.nsfw,
    fieldName: 'nsfw',
    label: 'NSFW 状态',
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
    componentProps: selectProps(catalogVisibilityOptions),
    defaultValue: initialFilters.catalogVisibility,
    fieldName: 'catalogVisibility',
    label: '前台显示',
  },
  {
    component: 'Select',
    componentProps: selectProps(healthStatusOptions),
    defaultValue: initialFilters.healthStatus,
    fieldName: 'healthStatus',
    label: '采集运行',
  },
];

const gridOptions: VxeTableGridOptions<AdminPlatform> = {
  columns: [
    {
      align: 'left',
      field: 'platformName',
      minWidth: 220,
      slots: { default: 'platform' },
      title: '平台',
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
      minWidth: 120,
      slots: { default: 'platformType' },
      title: '平台类型',
    },
    {
      align: 'left',
      field: 'accessRegion',
      minWidth: 120,
      slots: { default: 'accessRegion' },
      title: '平台归属',
    },
    {
      align: 'left',
      field: 'nsfw',
      minWidth: 100,
      slots: { default: 'nsfw' },
      title: 'NSFW',
    },
    {
      align: 'left',
      field: 'configuredHotlistChannelCount',
      minWidth: 150,
      slots: { default: 'hotlistChannels' },
      title: '热榜渠道',
    },
    {
      align: 'left',
      field: 'configuredSubscriptionChannelCount',
      minWidth: 150,
      slots: { default: 'subscriptionChannels' },
      title: '订阅渠道',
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
    risk: '风险',
    blocked: '严重异常',
  };
  const key = String(value || 'unknown');
  return labels[key] || labelOf(key);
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
  if (!editorOpen.value && !editorError.value) {
    message.success(creating ? '平台已创建' : '平台已更新');
    await gridApi.reload();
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

        <template #platform="{ row }">
          <div class="flex min-w-0 items-center gap-3">
            <Avatar
              class="shrink-0"
              shape="square"
              :size="36"
              :src="platformLogoUrl(row.logoUrl) || undefined"
            >
              {{ row.platformName?.slice(0, 1) || 'P' }}
            </Avatar>
            <div class="min-w-0">
              <Button
                class="h-auto min-w-0 max-w-full p-0 text-left"
                type="link"
                @click.stop="openPlatform(row)"
              >
                <span class="block truncate font-medium">
                  {{ row.platformName }}
                </span>
              </Button>
            </div>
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

        <template #accessRegion="{ row }">
          <Tag>{{ labelOf(row.accessRegion, '未设置') }}</Tag>
        </template>

        <template #nsfw="{ row }">
          <Tag :color="row.nsfw ? 'red' : 'default'">
            {{ row.nsfw ? '是' : '否' }}
          </Tag>
        </template>

        <template #hotlistChannels="{ row }">
          <div class="space-y-1 whitespace-nowrap text-sm">
            <div>
              总数
              <strong>{{
                formatCount(row.configuredHotlistChannelCount)
              }}</strong>
            </div>
            <div class="text-xs text-muted-foreground">
              可用
              <strong class="font-semibold text-green-600 dark:text-green-400">
                {{ formatCount(row.availableHotlistChannelCount) }}
              </strong>
              · 异常
              <strong class="font-semibold text-red-600 dark:text-red-400">
                {{ formatCount(row.abnormalHotlistChannelCount ?? 0) }}
              </strong>
            </div>
          </div>
        </template>

        <template #subscriptionChannels="{ row }">
          <div class="space-y-1 whitespace-nowrap text-sm">
            <div>
              总数
              <strong>{{
                formatCount(row.configuredSubscriptionChannelCount)
              }}</strong>
            </div>
            <div class="text-xs text-muted-foreground">
              可用
              <strong class="font-semibold text-green-600 dark:text-green-400">
                {{ formatCount(row.availableSubscriptionChannelCount) }}
              </strong>
              · 异常
              <strong class="font-semibold text-red-600 dark:text-red-400">
                {{ formatCount(row.abnormalSubscriptionChannelCount ?? 0) }}
              </strong>
            </div>
          </div>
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
  </div>
</template>
