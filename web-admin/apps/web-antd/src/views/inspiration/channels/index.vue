<script setup lang="ts">
import type { VbenFormSchema } from '#/adapter/form';
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type {
  AdminChannel,
  AdminChannelCreatePayload,
  AdminChannelUpdatePayload,
} from '#/features/inspiration/api';

import { Page } from '@vben/common-ui';

import { Alert, Avatar, Button, Space, Tag, Tooltip } from 'ant-design-vue';
import { Pencil, Plus } from 'lucide-vue-next';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { formatAdminTime, labelOf } from '#/features/inspiration/model';
import { useAdminChannelListRuntime } from '#/features/inspiration/model/runtime/useAdminChannelListRuntime';
import { getPipAssetUrl } from '#/lib/pip-entry';

import ChangePreviewModal from './components/change-preview-modal.vue';
import ChannelEditor from './components/channel-editor.vue';

const {
  cancelPreview,
  capability,
  canEdit,
  capabilityFilter,
  capabilityOptions,
  catalogVisibility,
  catalogVisibilityOptions,
  collectMode,
  complianceStatus,
  complianceStatusOptions,
  configStatus,
  configStatusOptions,
  confirmPreview,
  editorChannel,
  editorError,
  editorLoading,
  editorOpen,
  entryType,
  entryTypeOptions,
  error,
  followable,
  inspirationType,
  inspirationTypeOptions,
  issueStatus,
  issueStatusOptions,
  keyword,
  limit,
  load,
  manualRequired,
  modeOptions,
  offset,
  openChannel,
  openCreate,
  openEdit,
  platformKey,
  preview,
  previewError,
  previewLoading,
  previewOpen,
  rows,
  sourceScope,
  sourceScopeOptions,
  status,
  statusOptions,
  submitChannel,
  total,
  updateUrl,
  yesNoOptions,
} = useAdminChannelListRuntime();

interface AdminChannelListFilters {
  capability?: string;
  catalogVisibility?: string;
  collectMode?: string;
  complianceStatus?: string;
  configStatus?: string;
  entryType?: string;
  followable?: string;
  inspirationType?: string;
  issueStatus?: string;
  keyword?: string;
  manualRequired?: string;
  platformKey?: string;
  sourceScope?: string;
  status?: string;
}

const pageSizes = [10, 20, 30, 50, 100];
const initialPageSize = pageSizes.includes(limit.value) ? limit.value : 30;
const initialPage = Math.floor(offset.value / initialPageSize) + 1;
const initialFilters: AdminChannelListFilters = {
  capability: capabilityFilter.value,
  catalogVisibility: catalogVisibility.value,
  collectMode: collectMode.value,
  complianceStatus: complianceStatus.value,
  configStatus: configStatus.value,
  entryType: entryType.value,
  followable: followable.value,
  inspirationType: inspirationType.value,
  issueStatus: issueStatus.value,
  keyword: keyword.value,
  manualRequired: manualRequired.value,
  platformKey: platformKey.value,
  sourceScope: sourceScope.value,
  status: status.value,
};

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
      placeholder: '渠道名称、Key 或来源地址',
    },
    defaultValue: initialFilters.keyword,
    fieldName: 'keyword',
    label: '搜索渠道',
  },
  {
    component: 'Input',
    componentProps: {
      allowClear: true,
      placeholder: '平台 Key',
    },
    defaultValue: initialFilters.platformKey,
    fieldName: 'platformKey',
    label: '所属平台',
  },
  {
    component: 'Select',
    componentProps: selectProps(capabilityOptions),
    defaultValue: initialFilters.capability,
    fieldName: 'capability',
    label: '渠道能力',
  },
  {
    component: 'Select',
    componentProps: selectProps(statusOptions),
    defaultValue: initialFilters.status,
    fieldName: 'status',
    label: '生命周期',
  },
  {
    component: 'Select',
    componentProps: selectProps(modeOptions),
    defaultValue: initialFilters.collectMode,
    fieldName: 'collectMode',
    label: '采集方式',
  },
  {
    component: 'Select',
    componentProps: selectProps(sourceScopeOptions),
    defaultValue: initialFilters.sourceScope,
    fieldName: 'sourceScope',
    label: '来源作用域',
  },
  {
    component: 'Select',
    componentProps: selectProps(entryTypeOptions),
    defaultValue: initialFilters.entryType,
    fieldName: 'entryType',
    label: '目录类型',
  },
  {
    component: 'Select',
    componentProps: selectProps(inspirationTypeOptions),
    defaultValue: initialFilters.inspirationType,
    fieldName: 'inspirationType',
    label: '灵感类型',
  },
  {
    component: 'Select',
    componentProps: selectProps(catalogVisibilityOptions),
    defaultValue: initialFilters.catalogVisibility,
    fieldName: 'catalogVisibility',
    label: '目录展示',
  },
  {
    component: 'Select',
    componentProps: selectProps(yesNoOptions),
    defaultValue: initialFilters.followable,
    fieldName: 'followable',
    label: '可关注',
  },
  {
    component: 'Select',
    componentProps: selectProps(configStatusOptions),
    defaultValue: initialFilters.configStatus,
    fieldName: 'configStatus',
    label: '配置状态',
  },
  {
    component: 'Select',
    componentProps: selectProps(complianceStatusOptions),
    defaultValue: initialFilters.complianceStatus,
    fieldName: 'complianceStatus',
    label: '合规状态',
  },
  {
    component: 'Select',
    componentProps: selectProps(yesNoOptions),
    defaultValue: initialFilters.manualRequired,
    fieldName: 'manualRequired',
    label: '人工介入',
  },
  {
    component: 'Select',
    componentProps: selectProps(issueStatusOptions),
    defaultValue: initialFilters.issueStatus,
    fieldName: 'issueStatus',
    label: '异常状态',
  },
];

function clean(value: unknown) {
  return String(value || '').trim();
}

function normalizeFilters(
  filters: AdminChannelListFilters,
): Required<AdminChannelListFilters> {
  return {
    capability: clean(filters.capability),
    catalogVisibility: clean(filters.catalogVisibility),
    collectMode: clean(filters.collectMode),
    complianceStatus: clean(filters.complianceStatus),
    configStatus: clean(filters.configStatus),
    entryType: clean(filters.entryType),
    followable: clean(filters.followable),
    inspirationType: clean(filters.inspirationType),
    issueStatus: clean(filters.issueStatus),
    keyword: clean(filters.keyword),
    manualRequired: clean(filters.manualRequired),
    platformKey: clean(filters.platformKey),
    sourceScope: clean(filters.sourceScope),
    status: clean(filters.status),
  };
}

async function queryChannels(
  currentPage: number,
  pageSize: number,
  filters: AdminChannelListFilters,
) {
  const normalized = normalizeFilters(filters);

  keyword.value = normalized.keyword;
  platformKey.value = normalized.platformKey;
  status.value = normalized.status;
  collectMode.value = normalized.collectMode;
  capabilityFilter.value = normalized.capability;
  sourceScope.value = normalized.sourceScope;
  entryType.value = normalized.entryType;
  inspirationType.value = normalized.inspirationType;
  catalogVisibility.value = normalized.catalogVisibility;
  followable.value = normalized.followable;
  configStatus.value = normalized.configStatus;
  complianceStatus.value = normalized.complianceStatus;
  manualRequired.value = normalized.manualRequired;
  issueStatus.value = normalized.issueStatus;
  limit.value = pageSize;
  offset.value = (Math.max(1, currentPage) - 1) * pageSize;
  updateUrl(offset.value);

  await load();
  return {
    items: rows.value,
    total: total.value,
  };
}

const gridOptions: VxeTableGridOptions<AdminChannel> = {
  columns: [
    {
      align: 'left',
      field: 'channelName',
      minWidth: 220,
      slots: { default: 'channel' },
      title: '渠道',
    },
    {
      align: 'left',
      field: 'platformName',
      minWidth: 140,
      slots: { default: 'platform' },
      title: '所属平台',
    },
    {
      align: 'left',
      field: 'recommendedInspirationType',
      minWidth: 120,
      slots: { default: 'inspirationType' },
      title: '灵感类型',
    },
    {
      align: 'left',
      field: 'capability',
      minWidth: 120,
      slots: { default: 'capability' },
      title: '渠道能力',
    },
    {
      align: 'left',
      field: 'collectMode',
      minWidth: 120,
      slots: { default: 'collectMode' },
      title: '采集方式',
    },
    {
      align: 'left',
      field: 'lifecycleStatus',
      minWidth: 120,
      slots: { default: 'lifecycleStatus' },
      title: '生命周期',
    },
    {
      align: 'left',
      field: 'channelDescription',
      minWidth: 320,
      slots: { default: 'channelDescription' },
      title: '渠道描述',
    },
    {
      align: 'left',
      field: 'lastSuccessTime',
      minWidth: 170,
      slots: { default: 'lastSuccessTime' },
      title: '最近成功',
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
  cellConfig: {
    height: 78,
  },
  headerAlign: 'left',
  height: 'auto',
  keepSource: true,
  pagerConfig: {
    currentPage: initialPage,
    pageSize: initialPageSize,
    pageSizes,
  },
  proxyConfig: {
    autoLoad: true,
    ajax: {
      query: async ({ page }, formValues) =>
        queryChannels(
          page.currentPage,
          page.pageSize,
          formValues as AdminChannelListFilters,
        ),
    },
  },
  rowConfig: {
    keyField: 'channelId',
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

const [Grid, gridApi] = useVbenVxeGrid<AdminChannel>({
  formOptions: {
    collapsed: true,
    schema: formSchema,
    showCollapseButton: true,
    submitOnEnter: true,
  },
  gridOptions,
});

function lifecycleColor(value: null | string | undefined) {
  if (value === 'active') return 'green';
  if (value === 'disabled' || value === 'blocked') return 'red';
  if (value === 'candidate') return 'blue';
  return 'orange';
}

function capabilityColor(record: {
  hotlistEnabled?: boolean;
  subscriptionEnabled?: boolean;
}) {
  if (record.hotlistEnabled && record.subscriptionEnabled) return 'purple';
  if (record.hotlistEnabled) return 'blue';
  if (record.subscriptionEnabled) return 'green';
  return 'default';
}

function platformLogoUrl(value: null | string | undefined) {
  return getPipAssetUrl(value, import.meta.env.BASE_URL);
}

async function handleSubmitChannel(
  payload: AdminChannelCreatePayload | AdminChannelUpdatePayload,
) {
  await submitChannel(payload);
  if (!editorOpen.value && !editorError.value) {
    await gridApi.reload();
  }
}

async function handleConfirmPreview() {
  await confirmPreview();
  if (!previewOpen.value && !editorOpen.value && !previewError.value) {
    await gridApi.reload();
  }
}
</script>

<template>
  <div class="h-full">
    <Page
      auto-content-height
      description="统一维护渠道归属、采集能力和运行状态。"
      title="渠道管理"
    >
      <Alert
        v-if="error"
        class="mb-4"
        :message="error"
        show-icon
        type="error"
      />

      <Grid table-title="渠道列表">
        <template #toolbar-tools>
          <Button type="primary" @click="openCreate">
            <template #icon><Plus :size="16" /></template>
            新增渠道
          </Button>
        </template>

        <template #channel="{ row }">
          <div class="flex min-w-0 items-center gap-3">
            <Avatar
              class="shrink-0"
              shape="square"
              :size="36"
              :src="platformLogoUrl(row.platformLogoUrl) || undefined"
            >
              {{ row.platformName?.slice(0, 1) || 'P' }}
            </Avatar>
            <div class="min-w-0">
              <Button
                class="h-auto min-w-0 max-w-full p-0 text-left"
                type="link"
                @click.stop="openChannel(row)"
              >
                <span class="block truncate font-medium">
                  {{ row.channelName }}
                </span>
              </Button>
            </div>
          </div>
        </template>

        <template #platform="{ row }">
          <div class="truncate text-sm font-medium">
            {{ row.platformName || '未归属平台' }}
          </div>
        </template>

        <template #inspirationType="{ row }">
          <span class="text-sm">
            {{ labelOf(row.recommendedInspirationType, '未设置') }}
          </span>
        </template>

        <template #capability="{ row }">
          <Tag :color="capabilityColor(row)">{{ capability(row) }}</Tag>
        </template>

        <template #collectMode="{ row }">
          {{ labelOf(row.collectMode) }}
        </template>

        <template #lifecycleStatus="{ row }">
          <Tag :color="lifecycleColor(row.lifecycleStatus)">
            {{ labelOf(row.lifecycleStatus) }}
          </Tag>
        </template>

        <template #channelDescription="{ row }">
          <Tooltip :title="row.channelDescription || '—'">
            <div class="w-full truncate text-sm text-muted-foreground">
              {{ row.channelDescription || '—' }}
            </div>
          </Tooltip>
        </template>

        <template #lastSuccessTime="{ row }">
          {{ formatAdminTime(row.lastSuccessTime) }}
        </template>

        <template #action="{ row }">
          <Space :size="4">
            <Button size="small" type="link" @click.stop="openChannel(row)">
              详情
            </Button>
            <Button
              v-if="canEdit(row)"
              size="small"
              type="link"
              @click.stop="openEdit(row)"
            >
              <template #icon><Pencil :size="14" /></template>
              编辑
            </Button>
          </Space>
        </template>

        <template #empty>
          <div class="py-8 text-sm text-muted-foreground">当前筛选没有渠道</div>
        </template>
      </Grid>
    </Page>

    <ChannelEditor
      v-model:open="editorOpen"
      :channel="editorChannel"
      :error="editorError"
      :loading="editorLoading"
      @submit="handleSubmitChannel"
    />
    <ChangePreviewModal
      v-model:open="previewOpen"
      :confirm-loading="previewLoading"
      :error="previewError"
      :preview="preview"
      title="确认渠道变更"
      @cancel="cancelPreview"
      @confirm="handleConfirmPreview"
    />
  </div>
</template>
