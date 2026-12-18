<script setup lang="ts">
import type {
  AdminChannel,
  AdminChannelUpdatePayload,
} from '#/features/inspiration/api';
import { reactive, ref } from 'vue';
import { Page } from '@vben/common-ui';
import { useDebounceFn } from '@vueuse/core';
import { Alert, Avatar, Button, Checkbox, Dropdown, Input, Menu, MenuItem, Modal, Space, Tag, Tooltip, message } from 'ant-design-vue';
import { ChevronDown, Pencil, Plus, RotateCcw } from 'lucide-vue-next';
import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { listAdminPlatforms, submitAdminChannelTask } from '#/features/inspiration/api';
import { useAdminChannelRecovery } from '#/features/inspiration/model/runtime/useAdminChannelRecovery';
import { channelRepairAction } from '#/features/inspiration/model/channel-repair-action';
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
  openEdit: editChannel,
  platformKey,
  rows,
  submitChannel,
  total,
  updateUrl,
} = useAdminChannelListRuntime();
const recovery = reactive(useAdminChannelRecovery());
const platformSearch = ref('');
const disableOnOpen = ref(false);
function openEdit(row: AdminChannel) {
  disableOnOpen.value = false;
  editChannel(row);
}
function openDisable(row: AdminChannel) {
  disableOnOpen.value = true;
  editChannel(row);
}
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
        width: 208,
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
type RowTask = ReturnType<typeof channelRepairAction> | 'collect';
const pending = ref<{ row: AdminChannel; action: RowTask }>();
const submitting = ref(false);
const reason = ref('');
function startTask(row: AdminChannel, action: RowTask) {
  if (pending.value || submitting.value) return;
  reason.value = '';
  pending.value = { row, action };
  if (action !== 'verify_recovery' && action !== 'validate_enable') void submitTask();
}
async function submitTask() {
  const task = pending.value;
  if (!task || submitting.value) return;
  if (task.action === 'verify_recovery' && !reason.value.trim()) {
    message.warning('请填写 IT 检查与处理记录');
    return;
  }
  submitting.value = true;
  try {
    const result = await submitAdminChannelTask({
      channelId: task.row.channelId, action: task.action,
      idempotencyKey: globalThis.crypto?.randomUUID?.() || `admin-${Date.now()}-${Math.random()}`,
      reason: reason.value.trim() || undefined,
    });
    if (!result.accepted || !result.jobId) throw new Error(result.message || '操作未能开始');
    message.success(result.alreadyActive ? '已有操作正在处理中' : '操作已受理，可在详情查看进度');
    pending.value = undefined;
    await gridApi.query();
  } catch (failure) {
    message.error(failure instanceof Error ? failure.message : '渠道操作失败');
    if (!['verify_recovery', 'validate_enable'].includes(task.action)) pending.value = undefined;
  } finally {
    submitting.value = false;
  }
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
          <Button
            v-if="recovery.progress?.jobId && !recovery.progress.active"
            type="link"
            @click="recovery.viewProgress"
          >上次恢复结果</Button>
          <Button
            class="mr-2"
            :loading="recovery.checking"
            :disabled="recovery.submitting"
            @click="recovery.start"
          >
            <template #icon><RotateCcw :size="16" /></template>
            {{ recovery.progress?.active ? '查看恢复进度' : recovery.statusError ? '重试查询恢复状态' : '一键恢复' }}
          </Button>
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
            <Dropdown v-if="canEdit(row)" :trigger="['click']">
              <Button type="link" size="small" class="p-0!" :disabled="submitting" @click.stop>
                更多操作<ChevronDown :size="13" />
              </Button>
              <template #overlay>
                <Menu>
                  <MenuItem key="enable" :disabled="row.entryType !== 'executable_channel' || row.lifecycleStatus === 'active'" @click="startTask(row, 'validate_enable')">启用</MenuItem>
                  <MenuItem key="disable" :disabled="row.lifecycleStatus === 'disabled'" @click="openDisable(row)">停用</MenuItem>
                  <MenuItem key="repair" :disabled="row.entryType !== 'executable_channel' || row.recoveryStatus === 'repairing'" @click="startTask(row, channelRepairAction(row))">一键修复</MenuItem>
                  <MenuItem key="collect" :disabled="row.entryType !== 'executable_channel' || row.recoveryStatus === 'repairing'" @click="startTask(row, 'collect')">立即采集</MenuItem>
                </Menu>
              </template>
            </Dropdown>
          </Space>
        </template>
        <template #empty
          ><div class="py-8 text-sm text-muted-foreground">
            当前筛选没有渠道
          </div></template
        >
      </Grid>
    </Page>
    <Modal :open="!!pending && ['validate_enable', 'verify_recovery'].includes(pending.action)"
      :title="pending?.row.channelName" :confirm-loading="submitting" :closable="!submitting"
      ok-text="确认检查" @ok="submitTask" @cancel="!submitting && (pending = undefined)">
      <p v-if="pending?.action === 'validate_enable'">完整采集通过后启用渠道，并解除原有运营限制。</p>
      <Input.TextArea v-else v-model:value="reason" placeholder="请填写 IT 检查与处理记录" />
    </Modal>
    <Modal
      :open="recovery.open"
      title="一键恢复渠道"
      :confirm-loading="recovery.submitting"
      :closable="!recovery.submitting"
      :cancel-button-props="{ disabled: recovery.submitting }"
      :ok-button-props="{ disabled: !recovery.canSubmit }"
      :ok-text="recovery.preview?.eligibleCount ? `恢复 ${recovery.preview.eligibleCount} 个渠道` : '确认恢复'"
      @cancel="recovery.close"
      @ok="recovery.submit"
    >
      <Space class="w-full" direction="vertical" :size="14">
        <div>检查所有平台的异常渠道，包含热榜、订阅和双能力渠道，不受当前列表筛选或分页限制。暂停、停用和受限渠道保持原状。</div>
        <Checkbox
          v-if="recovery.preview?.pendingItCount"
          v-model:checked="recovery.verifyIt"
          :disabled="recovery.submitting"
          @change="recovery.refresh"
        >一并验证已完成 IT 处理的 {{ recovery.preview.pendingItCount }} 个渠道</Checkbox>
        <Input.TextArea
          v-if="recovery.verifyIt"
          v-model:value="recovery.reason"
          placeholder="请填写本次 IT 检查与处理记录"
          :maxlength="500"
          :disabled="recovery.submitting"
        />
        <div v-if="recovery.loading">正在核对渠道…</div>
        <Alert
          v-if="recovery.error"
          show-icon
          type="error"
          :message="recovery.error"
        >
          <template #action><Button size="small" @click="recovery.refresh">重新预览</Button></template>
        </Alert>
        <Alert
          v-else-if="recovery.preview"
          show-icon
          :type="recovery.preview.eligibleCount ? 'warning' : 'info'"
          :message="recovery.preview.eligibleCount
            ? `可恢复 ${recovery.preview.eligibleCount} 个渠道，跳过 ${recovery.preview.blockedCount || 0} 个`
            : '当前范围没有可恢复的渠道'"
          :description="recovery.preview.eligibleCount
            ? '系统将逐个重新采集，通过后恢复调度。请先确认代理和来源已恢复。'
            : '待 IT 处理的渠道需要填写处理记录，配置或凭据异常的渠道请先修正设置。'"
        />
      </Space>
    </Modal>
    <ChannelCreator
      :open="editorOpen && !editorChannel"
      @update:open="editorOpen = $event"
      @created="gridApi.reload()"
    />
    <ChannelEditor
      :disable-on-open="disableOnOpen"
      :open="editorOpen && Boolean(editorChannel)"
      :channel="editorChannel"
      :error="editorError"
      :loading="editorLoading"
      @update:open="editorOpen = $event"
      @submit="handleSubmitChannel"
    />
  </div>
</template>
