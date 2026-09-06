<script setup lang="ts">
import type {
  AdminChannel,
  AdminChannelUpdatePayload,
} from '#/features/inspiration/api';
import { ref } from 'vue';
import { Page } from '@vben/common-ui';
import { useDebounceFn } from '@vueuse/core';
import { Alert, Avatar, Button, Space, Tag, Tooltip } from 'ant-design-vue';
import { Pencil, Plus } from 'lucide-vue-next';
import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { listAdminPlatforms } from '#/features/inspiration/api';
import {
  collectModeOptions,
  formatAdminTime,
  labelOf,
} from '#/features/inspiration/model';
import { channelCapabilityLabel } from '#/features/inspiration/model/channel-presentation';
import {
  channelConditionOptions,
  useAdminChannelListRuntime,
} from '#/features/inspiration/model/runtime/useAdminChannelListRuntime';
import {
  channelOperationState,
  channelOperationReason,
  channelSchedule,
} from '#/features/inspiration/model/channel-diagnosis';
import { getPipAssetUrl } from '#/lib/pip-entry';
import ChannelEditor from './components/channel-editor.vue';
import ChannelCreator from './components/channel-creator.vue';

const {
  canEdit,
  capabilityFilter,
  capabilityOptions,
  collectMode,
  condition,
  editorChannel,
  editorError,
  editorLoading,
  editorOpen,
  error,
  keyword,
  limit,
  load,
  offset,
  openChannel,
  openCreate,
  openEdit,
  platformKey,
  rows,
  submitChannel,
  total,
  updateUrl,
} = useAdminChannelListRuntime();
const platformSearch = ref('');
const assetBase = import.meta.env.BASE_URL;
const searchPlatforms = useDebounceFn((value: string) => {
  platformSearch.value = value;
}, 220);
const [Grid, gridApi] = useVbenVxeGrid<AdminChannel>({
  formOptions: {
    collapsed: false,
    showCollapseButton: false,
    submitOnEnter: true,
    handleReset: async () => {
      const filters = {
        keyword: '',
        platformKey: undefined,
        collectMode: undefined,
        capability: undefined,
        condition: undefined,
      };
      await gridApi.formApi.resetForm({ values: filters });
      gridApi.formApi.setLatestSubmissionValues(filters);
      await gridApi.reload(filters);
    },
    schema: [
      {
        component: 'Input',
        fieldName: 'keyword',
        label: '搜索渠道',
        defaultValue: keyword.value,
        componentProps: { allowClear: true, placeholder: '渠道名称或来源地址' },
      },
      {
        component: 'ApiSelect',
        fieldName: 'platformKey',
        label: '所属平台',
        defaultValue: platformKey.value,
        componentProps: () => ({
          allowClear: true,
          api: listAdminPlatforms,
          params: { keyword: platformSearch.value, limit: 20, offset: 0 },
          resultField: 'records',
          labelField: 'platformName',
          valueField: 'platformKey',
          showSearch: true,
          filterOption: false,
          onSearch: searchPlatforms,
          placeholder: '全部平台',
        }),
      },
      {
        component: 'Select',
        fieldName: 'collectMode',
        label: '渠道类型',
        defaultValue: collectMode.value || undefined,
        componentProps: {
          allowClear: true,
          options: collectModeOptions,
          placeholder: '全部类型',
        },
      },
      {
        component: 'Select',
        fieldName: 'capability',
        label: '渠道用途',
        defaultValue: capabilityFilter.value,
        componentProps: {
          allowClear: true,
          options: capabilityOptions,
          placeholder: '全部用途',
        },
      },
      {
        component: 'Select',
        fieldName: 'condition',
        label: '运行情况',
        defaultValue: condition.value,
        componentProps: {
          allowClear: true,
          options: channelConditionOptions,
          placeholder: '全部情况',
        },
      },
    ],
  },
  gridOptions: {
    align: 'left',
    headerAlign: 'left',
    height: 'auto',
    columns: [
      {
        field: 'channelName',
        title: '渠道',
        minWidth: 240,
        slots: { default: 'channel' },
      },
      {
        field: 'collectMode',
        title: '渠道类型',
        minWidth: 110,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          labelOf(cellValue, '未记录'),
      },
      {
        field: 'capability',
        title: '用途',
        minWidth: 110,
        slots: { default: 'capability' },
      },
      {
        field: 'lifecycleStatus',
        title: '运行情况',
        minWidth: 135,
        slots: { default: 'state' },
      },
      {
        field: 'lastSuccessTime',
        title: '最近采集成功',
        minWidth: 175,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          formatAdminTime(cellValue),
      },
      {
        field: 'nextCollectTime',
        title: '下次采集',
        minWidth: 175,
        slots: { default: 'schedule' },
      },
      {
        field: 'subscriptionCount',
        title: '订阅人数',
        minWidth: 105,
        slots: { default: 'subscriptions' },
      },
      {
        field: 'action',
        title: '操作',
        width: 135,
        fixed: 'right',
        align: 'left',
        slots: { default: 'action' },
      },
    ],
    cellConfig: { height: 64 },
    pagerConfig: {
      currentPage: Math.floor(offset.value / limit.value) + 1,
      pageSize: limit.value,
      pageSizes: [10, 20, 30, 50, 100],
    },
    proxyConfig: {
      ajax: {
        query: async (
          { page }: { page: { currentPage: number; pageSize: number } },
          filters: Record<string, unknown>,
        ) => {
          keyword.value = String(filters.keyword || '').trim();
          platformKey.value = String(filters.platformKey || '');
          collectMode.value = String(filters.collectMode || '');
          capabilityFilter.value = String(filters.capability || '');
          condition.value = String(filters.condition || '');
          limit.value = page.pageSize;
          offset.value = (page.currentPage - 1) * page.pageSize;
          updateUrl();
          await load();
          return { items: rows.value, total: total.value };
        },
      },
    },
    rowConfig: { keyField: 'channelId' },
    toolbarConfig: {
      custom: true,
      export: false,
      refresh: true,
      search: true,
      zoom: true,
    },
    virtualYConfig: { scrollToTopOnChange: true },
  },
});
async function handleSubmitChannel(payload: AdminChannelUpdatePayload) {
  await submitChannel(payload);
  if (!editorOpen.value && !editorError.value) await gridApi.query();
}
</script>

<template>
  <div class="h-full">
    <Page auto-content-height title="渠道管理">
      <Alert
        v-if="error"
        class="mb-4"
        :message="error"
        show-icon
        type="error"
      />
      <Grid table-title="渠道列表">
        <template #toolbar-tools>
          <Button type="primary" @click="openCreate"
            ><template #icon><Plus :size="16" /></template>新增渠道</Button
          >
        </template>
        <template #channel="{ row }">
          <div class="flex min-w-0 items-center gap-3">
            <Avatar
              class="shrink-0"
              shape="square"
              :size="32"
              :src="getPipAssetUrl(row.platformLogoUrl, assetBase) || undefined"
            >
              {{ row.platformName?.slice(0, 1) || 'P' }}
            </Avatar>
            <div class="min-w-0">
              <Button
                class="h-auto! min-w-0 max-w-full justify-start! p-0! text-left!"
                type="link"
                :title="row.channelName"
                @click.stop="openChannel(row)"
              >
                <span class="block truncate font-medium">{{
                  row.channelName
                }}</span>
              </Button>
              <div class="truncate text-xs text-muted-foreground">
                {{ row.platformName || '未归属平台' }} ·
                {{ row.sourceScope === 'workspace' ? '用户渠道' : '系统渠道' }}
              </div>
            </div>
          </div>
        </template>
        <template #capability="{ row }">
          {{ channelCapabilityLabel(row) }}
        </template>
        <template #state="{ row }"
          ><Tooltip :title="channelOperationReason(row)"
            ><Tag :color="channelOperationState(row).color">{{
              channelOperationState(row).label
            }}</Tag></Tooltip
          ></template
        >
        <template #schedule="{ row }">{{
          channelSchedule(row) || formatAdminTime(row.nextCollectTime)
        }}</template>
        <template #subscriptions="{ row }">{{
          row.subscriptionCount ?? '-'
        }}</template>
        <template #action="{ row }">
          <Space :size="12">
            <Button
              class="justify-start! p-0! text-left!"
              size="small"
              type="link"
              @click.stop="openChannel(row)"
              >详情</Button
            >
            <Button
              v-if="canEdit(row)"
              class="justify-start! p-0! text-left!"
              size="small"
              type="link"
              @click.stop="openEdit(row)"
            >
              <template #icon><Pencil :size="14" /></template>编辑
            </Button>
          </Space>
        </template>
        <template #empty
          ><div class="py-8 text-sm text-muted-foreground">
            当前筛选没有渠道
          </div></template
        >
      </Grid>
    </Page>
    <ChannelCreator
      :open="editorOpen && !editorChannel"
      @update:open="editorOpen = $event"
      @created="gridApi.reload()"
    />
    <ChannelEditor
      :open="editorOpen && Boolean(editorChannel)"
      :channel="editorChannel"
      :error="editorError"
      :loading="editorLoading"
      @update:open="editorOpen = $event"
      @submit="handleSubmitChannel"
    />
  </div>
</template>
