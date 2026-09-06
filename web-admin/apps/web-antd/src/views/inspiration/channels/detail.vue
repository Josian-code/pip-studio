<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import { Page } from '@vben/common-ui';
import {
  Button,
  Descriptions,
  DescriptionsItem,
  Empty,
  Grid as AntGrid,
  Input,
  Modal,
  Skeleton,
  Space,
  Tag,
  Tooltip,
  message,
} from 'ant-design-vue';
import { ArrowLeft, Pencil, Play, RefreshCw, Wrench } from 'lucide-vue-next';
import { useVbenVxeGrid } from '#/adapter/vxe-table';
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type {
  AdminChannel,
  AdminChannelItem,
  AdminChannelRepair,
  AdminRun,
} from '#/features/inspiration/api';
import {
  listAdminChannelItems,
  listAdminChannelInstances,
  listAdminChannelRepairs,
  listAdminRuns,
} from '#/features/inspiration/api';
import {
  formatAdminTime,
  formatAdminText,
  formatAdminRawHeat,
  formatCount,
  labelOf,
  runResultNote,
} from '#/features/inspiration/model';
import { useAdminChannelDetailRuntime } from '#/features/inspiration/model/runtime/useAdminChannelDetailRuntime';
import {
  channelOperationState,
  channelOperationReason,
  channelSchedule,
} from '#/features/inspiration/model/channel-diagnosis';
import {
  channelContentUseOptions,
  channelHelp,
  channelSubscriptionLabel,
  channelUpdateOptions,
  repairActionLabel,
  repairStatusLabel,
} from '#/features/inspiration/model/channel-presentation';
import ChannelEditor from './components/channel-editor.vue';
import ChannelFieldLabel from './components/channel-field-label.vue';
import ChannelRepairDetail from './components/channel-repair-detail.vue';

const {
  channel,
  channelId,
  subscription,
  config,
  activeItemTotal,
  summaryError,
  loading,
  error,
  load,
  route,
  router,
  capability,
  canCollect,
  canEdit,
  canRecover,
  editorOpen,
  editorError,
  editorLoading,
  openEdit,
  submitChannel,
  taskAction,
  taskResultAction,
  taskOpen,
  taskLoading,
  taskError,
  taskResultError,
  taskReason,
  taskDetail,
  taskActive,
  taskResultOpen,
  repairJobId,
  repairRevision,
  openTask,
  checkAndRepair,
  confirmTask,
  taskLabel,
  openRun,
  openItem,
} = useAdminChannelDetailRuntime();
const repairId = ref<number | null>(null);
const historyOpen = ref(false);
const batchSection = ref<HTMLElement>();
const screens = AntGrid.useBreakpoint();
const detailColumns = computed(() =>
  screens.value.lg ? 3 : screens.value.sm ? 2 : 1,
);
const executable = computed(
  () => channel.value?.entryType === 'executable_channel',
);
const isHotlist = computed(() => Boolean(channel.value?.hotlistEnabled));
const operationState = computed(() =>
  channel.value ? channelOperationState(channel.value) : null,
);
const nextCollection = computed(() =>
  channel.value
    ? channelSchedule(channel.value) ||
      formatAdminTime(channel.value.nextCollectTime)
    : '-',
);
const metrics = computed(() => [
  {
    label: '最新采集成功时间',
    value: executable.value
      ? formatAdminTime(channel.value?.lastSuccessTime)
      : '不适用',
  },
  { label: '下次采集时间', value: nextCollection.value },
  {
    label: isHotlist.value ? '热点数' : '内容数',
    value: executable.value ? formatCount(activeItemTotal.value) : '不适用',
    help: '当前有效的渠道内容数量，不包含已下榜、陈旧或过期记录。下方记录列表可查看全部保留内容。',
  },
  {
    label: '订阅人数',
    value: subscription.value
      ? formatCount(subscription.value.subscriptionCount)
      : '-',
    help: '按当前有效订阅关系统计，不包含热榜收藏。同一用户在不同工作区的订阅分别计数，不是历史累计人数。',
  },
]);
const pageSizes = [10, 20, 30, 50, 100];
type GridPage = { page: { currentPage: number; pageSize: number } };
const itemColumns = computed<
  NonNullable<VxeTableGridOptions<AdminChannelItem>['columns']>
>(() => [
  { field: 'title', title: '标题', minWidth: 280, slots: { default: 'title' } },
  ...(isHotlist.value
    ? [
        { field: 'currentRankNo', title: '来源排名', minWidth: 100 },
        {
          field: 'currentRawHeatText',
          title: '来源热度',
          minWidth: 120,
          slots: { default: 'rawHeat' },
        },
      ]
    : [
        {
          field: 'author',
          title: '作者',
          minWidth: 120,
          formatter: ({ cellValue }: { cellValue: unknown }) =>
            formatAdminText(cellValue),
        },
      ]),
  {
    field: 'presenceStatus',
    title: '内容状态',
    minWidth: 100,
    slots: { default: 'presence' },
  },
  {
    field: 'publishedTime',
    title: '发布时间',
    minWidth: 170,
    formatter: ({ cellValue }) => formatAdminTime(cellValue),
  },
  {
    field: 'lastSeenTime',
    title: '最近采集',
    minWidth: 170,
    formatter: ({ cellValue }) => formatAdminTime(cellValue),
  },
]);
const [ItemGrid, itemGridApi] = useVbenVxeGrid<AdminChannelItem>({
  formOptions: {
    submitOnEnter: true,
    showCollapseButton: false,
    schema: [
      {
        component: 'Input',
        fieldName: 'keyword',
        label: '搜索内容',
        componentProps: { allowClear: true, placeholder: '标题、摘要、作者' },
      },
      {
        component: 'Select',
        fieldName: 'presenceStatus',
        label: '内容状态',
        componentProps: {
          allowClear: true,
          placeholder: '全部状态',
          options: [
            { label: '有效', value: 'active' },
            { label: '已下榜', value: 'off_board' },
            { label: '陈旧', value: 'stale' },
            { label: '已过期', value: 'expired' },
          ],
        },
      },
    ],
  },
  gridOptions: {
    align: 'left',
    headerAlign: 'left',
    height: 510,
    columns: itemColumns.value,
    cellConfig: { height: 56 },
    pagerConfig: { pageSize: 10, pageSizes },
    rowConfig: { keyField: 'itemId' },
    proxyConfig: {
      ajax: {
        query: async ({ page }: GridPage, filters: Record<string, unknown>) => {
          const result = await listAdminChannelItems(channelId.value, {
            ...filters,
            limit: page.pageSize,
            offset: (page.currentPage - 1) * page.pageSize,
          });
          return { items: result.records, total: result.totalCount };
        },
      },
    },
    toolbarConfig: {
      refresh: true,
      custom: true,
      search: true,
      zoom: true,
      export: false,
    },
  },
});
const [InstanceGrid, instanceGridApi] = useVbenVxeGrid<AdminChannel>({
  gridOptions: {
    align: 'left',
    headerAlign: 'left',
    height: 480,
    columns: [
      {
        field: 'channelName',
        title: '渠道',
        minWidth: 240,
        slots: { default: 'instance' },
      },
      {
        field: 'sourceScope',
        title: '归属',
        minWidth: 140,
        formatter: ({ row }: { row: AdminChannel }) =>
          row.sourceScope === 'workspace' ? '用户渠道' : '系统渠道',
      },
      {
        field: 'lifecycleStatus',
        title: '运行情况',
        minWidth: 140,
        formatter: ({ row }: { row: AdminChannel }) =>
          channelOperationState(row).label,
      },
      {
        field: 'lastSuccessTime',
        title: '最近采集成功',
        minWidth: 180,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          formatAdminTime(cellValue),
      },
    ],
    pagerConfig: { pageSize: 10, pageSizes },
    rowConfig: { keyField: 'channelId' },
    proxyConfig: {
      ajax: {
        query: async ({ page }: GridPage) => {
          const result = await listAdminChannelInstances(channelId.value, {
            limit: page.pageSize,
            offset: (page.currentPage - 1) * page.pageSize,
          });
          return { items: result.records, total: result.totalCount };
        },
      },
    },
    toolbarConfig: { refresh: true, zoom: true },
  },
});
const [RunGrid, runGridApi] = useVbenVxeGrid<AdminRun>({
  formOptions: {
    showCollapseButton: false,
    submitOnEnter: true,
    schema: [
      {
        component: 'Select',
        fieldName: 'status',
        label: '采集结果',
        componentProps: {
          allowClear: true,
          placeholder: '全部结果',
          options: [
            { label: '成功', value: 'succeeded' },
            { label: '部分完成', value: 'partial_failed' },
            { label: '失败', value: 'failed' },
            { label: '跳过', value: 'skipped' },
            { label: '采集中', value: 'running' },
          ],
        },
      },
    ],
  },
  gridOptions: {
    align: 'left',
    headerAlign: 'left',
    height: 480,
    cellConfig: { height: 56 },
    columns: [
      {
        field: 'startedTime',
        title: '采集时间',
        minWidth: 180,
        slots: { default: 'batch' },
      },
      {
        field: 'status',
        title: '结果',
        minWidth: 100,
        slots: { default: 'status' },
      },
      { field: 'validCount', title: '有效内容', minWidth: 100 },
      { field: 'insertedCount', title: '新增', minWidth: 75 },
      { field: 'updatedCount', title: '更新', minWidth: 75 },
      {
        field: 'latencyMillis',
        title: '耗时（秒）',
        minWidth: 100,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          cellValue == null ? '-' : (Number(cellValue) / 1000).toFixed(1),
      },
      {
        field: 'errorMessage',
        title: '结果说明',
        minWidth: 250,
        slots: { default: 'reason' },
      },
    ],
    pagerConfig: { pageSize: 10, pageSizes },
    rowConfig: { keyField: 'recordId' },
    proxyConfig: {
      ajax: {
        query: async ({ page }: GridPage, filters: Record<string, unknown>) => {
          const result = await listAdminRuns({
            ...filters,
            channelId: channelId.value,
            limit: page.pageSize,
            offset: (page.currentPage - 1) * page.pageSize,
          });
          return { items: result.records, total: result.totalCount };
        },
      },
    },
    toolbarConfig: {
      refresh: true,
      custom: true,
      search: true,
      zoom: true,
      export: false,
    },
  },
});
const [RepairGrid, repairGridApi] = useVbenVxeGrid<AdminChannelRepair>({
  gridOptions: {
    align: 'left',
    headerAlign: 'left',
    height: 410,
    cellConfig: { height: 56 },
    columns: [
      {
        field: 'submittedTime',
        title: '检查时间',
        minWidth: 180,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          formatAdminTime(cellValue),
      },
      {
        field: 'action',
        title: '检查方式',
        minWidth: 160,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          repairActionLabel(String(cellValue)),
      },
      {
        field: 'status',
        title: '检查结果',
        minWidth: 140,
        slots: { default: 'status' },
      },
      {
        field: 'finishedTime',
        title: '完成时间',
        minWidth: 180,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          formatAdminTime(cellValue),
      },
      {
        field: 'actionLink',
        title: '操作',
        width: 120,
        slots: { default: 'detail' },
      },
    ],
    pagerConfig: { pageSize: 10, pageSizes },
    rowConfig: { keyField: 'repairId' },
    proxyConfig: {
      ajax: {
        query: async ({ page }: GridPage) => {
          const result = await listAdminChannelRepairs(channelId.value, {
            limit: page.pageSize,
            offset: (page.currentPage - 1) * page.pageSize,
          });
          return { items: result.records, total: result.totalCount };
        },
      },
    },
    toolbarConfig: { refresh: true, zoom: true, export: false },
  },
});
watch(itemColumns, (columns) => itemGridApi.setGridOptions({ columns }), {
  immediate: true,
});
watch(channelId, () => {
  historyOpen.value = false;
  repairId.value = null;
});
watch(taskResultOpen, (open) => {
  if (open) {
    repairId.value = null;
    historyOpen.value = true;
    taskResultOpen.value = false;
  }
});
watch(repairRevision, () => {
  if (executable.value) void repairGridApi.query();
});
watch(taskActive, (active, previous) => {
  if (previous && !active) {
    refreshTables();
    if (taskResultAction.value === 'collect')
      message[taskDetail.value?.status === 'completed' ? 'success' : 'warning'](
        taskDetail.value?.status === 'completed'
          ? '采集完成'
          : '采集未完成，请查看采集批次记录',
      );
  }
});
watch(loading, async (value) => {
  if (!value && route.query.channelView === 'runs') {
    await nextTick();
    batchSection.value?.scrollIntoView({ block: 'start' });
  }
});
function refreshTables() {
  if (!channel.value) return;
  if (executable.value) {
    void itemGridApi.query();
    void runGridApi.query();
    void repairGridApi.query();
  } else void instanceGridApi.query();
}
async function refresh() {
  await load();
  refreshTables();
}
function statusColor(value: unknown) {
  return ['active', 'succeeded', 'completed'].includes(String(value))
    ? 'green'
    : ['failed', 'disabled', 'timeout'].includes(String(value))
      ? 'red'
      : value === 'partial_failed'
        ? 'orange'
        : 'default';
}
function back() {
  const { channelView: _, ...query } = route.query;
  void router.push({ path: '/admin/inspiration/news/channels', query });
}
function openRepair(row: AdminChannelRepair) {
  repairId.value = row.repairId;
  repairJobId.value = null;
  historyOpen.value = true;
}
function verify() {
  historyOpen.value = false;
  openTask('verify_recovery');
}
function editSource() {
  historyOpen.value = false;
  openEdit();
}
function openRepairRun(run: AdminRun) {
  historyOpen.value = false;
  openRun(run);
}
</script>

<template>
  <Page :title="channel?.channelName || '渠道详情'">
    <template #extra>
      <Space wrap>
        <Tooltip title="返回渠道列表"
          ><Button aria-label="返回渠道列表" @click="back"
            ><ArrowLeft :size="16" /></Button
        ></Tooltip>
        <Tooltip title="刷新页面数据"
          ><Button aria-label="刷新页面数据" :loading="loading" @click="refresh"
            ><RefreshCw :size="16" /></Button
        ></Tooltip>
        <Button :disabled="!canEdit()" @click="openEdit"
          ><template #icon><Pencil :size="16" /></template>编辑</Button
        >
        <Button
          v-if="executable"
          :loading="taskLoading && taskAction !== 'collect'"
          :disabled="taskActive || taskLoading"
          @click="checkAndRepair"
        >
          <template #icon><Wrench :size="16" /></template>一键检查修复
        </Button>
        <Button
          v-if="executable"
          type="primary"
          :loading="
            (taskLoading || taskActive) && taskResultAction === 'collect'
          "
          :disabled="!canCollect() || taskActive || taskLoading"
          @click="openTask('collect')"
          ><template #icon><Play :size="16" /></template>立即采集</Button
        >
      </Space>
    </template>
    <div class="flex min-w-0 flex-col gap-4">
      <p
        v-if="
          error || summaryError || (taskError && !taskOpen) || taskResultError
        "
        role="alert"
        class="text-sm text-red-600"
      >
        {{ error || summaryError || taskError || taskResultError }}
      </p>
      <Skeleton v-if="loading && !channel" active />
      <Empty v-else-if="!channel" description="没有找到该渠道" />
      <template v-if="channel">
        <section
          aria-label="渠道数据"
          class="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4"
        >
          <div
            v-for="metric in metrics"
            :key="metric.label"
            class="min-w-0 rounded-md border bg-background px-4 py-4"
          >
            <div class="text-xs text-muted-foreground">
              <ChannelFieldLabel
                v-if="metric.help"
                :label="metric.label"
                :help="metric.help"
              /><span v-else>{{ metric.label }}</span>
            </div>
            <div class="mt-3 break-words text-base font-medium">
              {{ metric.value }}
            </div>
          </div>
        </section>
        <section aria-label="渠道资料" class="min-w-0 bg-background p-5">
          <h2 class="mb-4 text-sm font-semibold">基本资料</h2>
          <Descriptions :column="detailColumns">
            <DescriptionsItem label="渠道名称">{{
              channel.channelName
            }}</DescriptionsItem>
            <DescriptionsItem label="所属平台">{{
              channel.platformName || '未归属平台'
            }}</DescriptionsItem>
            <DescriptionsItem>
              <template #label>
                <ChannelFieldLabel
                  label="渠道类型"
                  help="当前渠道配置的采集方式：RSS 为订阅源，HTML 为网页解析，JSON 为接口数据，Adapter 为专用适配器。"
                />
              </template>
              {{ labelOf(channel.collectMode, '未记录') }}
            </DescriptionsItem>
            <DescriptionsItem label="渠道用途">{{
              capability()
            }}</DescriptionsItem>
            <DescriptionsItem label="灵感类型">{{
              labelOf(channel.recommendedInspirationType)
            }}</DescriptionsItem>
            <DescriptionsItem label="渠道归属">{{
              channel.sourceScope === 'system' ? '系统渠道' : '用户渠道'
            }}</DescriptionsItem>
            <DescriptionsItem label="运行情况" :span="detailColumns"
              ><Tooltip :title="channelOperationReason(channel)"
                ><Tag :color="operationState?.color">{{
                  operationState?.label
                }}</Tag></Tooltip
              ></DescriptionsItem
            >
            <DescriptionsItem
              v-if="operationState?.value === 'abnormal'"
              label="处理说明"
              :span="detailColumns"
            >
              {{ channelOperationReason(channel) }}
            </DescriptionsItem>
            <DescriptionsItem label="来源地址" :span="detailColumns"
              ><span class="break-all">{{
                config?.sourceUrlSummary ||
                (!executable ? '由模板参数生成' : '未配置')
              }}</span></DescriptionsItem
            >
            <DescriptionsItem
              v-if="channel.homeUrl"
              label="渠道主页"
              :span="detailColumns"
              ><span class="break-all">{{
                channel.homeUrl
              }}</span></DescriptionsItem
            >
            <DescriptionsItem
              v-if="channel.channelDescription"
              label="渠道描述"
              :span="detailColumns"
              ><span class="whitespace-pre-wrap break-words">{{
                channel.channelDescription
              }}</span></DescriptionsItem
            >
          </Descriptions>
          <h2 class="mb-4 mt-3 border-t pt-5 text-sm font-semibold">
            运营与更新
          </h2>
          <Descriptions :column="detailColumns">
            <DescriptionsItem v-if="channel.hotlistEnabled">
              <template #label
                ><ChannelFieldLabel
                  label="热榜目录显示"
                  :help="channelHelp.hotlistCatalog"
              /></template>
              {{ channel.hotlistDiscoverable ? '显示' : '不显示' }}
            </DescriptionsItem>
            <DescriptionsItem v-if="channel.subscriptionEnabled">
              <template #label
                ><ChannelFieldLabel
                  label="订阅目录显示"
                  :help="channelHelp.subscriptionCatalog"
              /></template>
              {{ channel.subscriptionDiscoverable ? '显示' : '不显示' }}
            </DescriptionsItem>
            <DescriptionsItem v-if="executable">
              <template #label
                ><ChannelFieldLabel
                  :label="channelSubscriptionLabel(channel)"
                  :help="channelHelp.followable"
              /></template>
              {{ channel.followable ? '已开启' : '已关闭' }}
            </DescriptionsItem>
            <DescriptionsItem v-if="executable">
              <template #label
                ><ChannelFieldLabel label="更新方式" :help="channelHelp.policy"
              /></template>
              {{
                channelUpdateOptions.find(
                  (option) => option.value === channel?.collectPolicy,
                )?.label || '-'
              }}
            </DescriptionsItem>
            <DescriptionsItem
              v-if="executable && channel.collectPolicy !== 'manual'"
            >
              <template #label
                ><ChannelFieldLabel
                  label="更新间隔"
                  :help="channelHelp.interval"
              /></template>
              {{ channel.refreshIntervalSeconds }} 秒
            </DescriptionsItem>
            <DescriptionsItem>
              <template #label
                ><ChannelFieldLabel
                  label="内容使用状态"
                  :help="channelHelp.compliance"
              /></template>
              {{
                channelContentUseOptions.find(
                  (option) => option.value === channel?.complianceStatus,
                )?.label || '-'
              }}
            </DescriptionsItem>
          </Descriptions>
        </section>
        <section
          v-if="!executable"
          aria-label="已生成渠道"
          class="min-w-0 bg-background p-4"
        >
          <InstanceGrid
            :key="`instances-${channelId}`"
            class="h-auto min-w-0 shrink-0"
            table-title="已生成渠道"
          >
            <template #instance="{ row }"
              ><Button
                type="link"
                class="max-w-full truncate p-0"
                :title="row.channelName"
                @click="
                  router.push(
                    `/admin/inspiration/news/channels/${row.channelId}`,
                  )
                "
                >{{ row.channelName }}</Button
              ></template
            >
          </InstanceGrid>
        </section>
        <template v-else>
          <section aria-label="内容记录" class="min-w-0 bg-background p-4">
            <ItemGrid
              :key="`items-${channelId}`"
              class="h-auto min-w-0 shrink-0"
              :table-title="isHotlist ? '热点记录' : '内容记录'"
            >
              <template #title="{ row }"
                ><Button
                  class="h-auto! max-w-full justify-start! p-0! text-left!"
                  type="link"
                  :title="row.title"
                  @click="openItem(row)"
                  ><span class="block truncate">{{ row.title }}</span></Button
                ></template
              >
              <template #rawHeat="{ row }">{{
                formatAdminRawHeat(row.currentRawHeatText, row.currentRawHeatValue)
              }}</template>
              <template #presence="{ row }"
                ><Tag :color="statusColor(row.presenceStatus)">{{
                  labelOf(row.presenceStatus)
                }}</Tag></template
              >
            </ItemGrid>
          </section>
          <section
            ref="batchSection"
            aria-label="采集批次记录"
            class="min-w-0 bg-background p-4"
          >
            <RunGrid
              :key="`runs-${channelId}`"
              class="h-auto min-w-0 shrink-0"
              table-title="采集批次记录"
            >
              <template #empty
                ><p class="py-8 text-muted-foreground">
                  暂无采集记录
                </p></template
              >
              <template #batch="{ row }"
                ><Button
                  type="link"
                  class="h-auto! justify-start! p-0! text-left!"
                  @click="openRun(row)"
                  >{{ formatAdminTime(row.startedTime) }}</Button
                ></template
              >
              <template #status="{ row }"
                ><Tag :color="statusColor(row.status)">{{
                  labelOf(row.status)
                }}</Tag></template
              >
              <template #reason="{ row }"
                ><Tooltip :title="runResultNote(row)"
                  ><span>{{ runResultNote(row, '-') }}</span></Tooltip
                ></template
              >
            </RunGrid>
          </section>
          <section aria-label="检查修复记录" class="min-w-0 bg-background p-4">
            <RepairGrid
              :key="`repairs-${channelId}`"
              class="h-auto min-w-0 shrink-0"
              table-title="检查修复记录"
            >
              <template #empty
                ><p class="py-8 text-muted-foreground">
                  暂无检查修复记录
                </p></template
              >
              <template #status="{ row }"
                ><Tag :color="statusColor(row.status)">{{
                  repairStatusLabel(row.status)
                }}</Tag></template
              >
              <template #detail="{ row }"
                ><Button
                  type="link"
                  class="h-auto! justify-start! p-0! text-left!"
                  @click="openRepair(row)"
                  >查看详情</Button
                ></template
              >
            </RepairGrid>
          </section>
        </template>
      </template>
    </div>
    <ChannelEditor
      v-model:open="editorOpen"
      :channel="channel"
      :error="editorError"
      :loading="editorLoading"
      @submit="submitChannel"
    />
    <ChannelRepairDetail
      v-model:open="historyOpen"
      :channel="channel"
      :config="config"
      :repair-id="repairId"
      :job-id="repairJobId"
      :can-verify="canRecover(true)"
      :action-disabled="taskActive || taskLoading"
      @changed="refresh"
      @verify="verify"
      @edit="editSource"
      @run="openRepairRun"
    />
    <Modal
      v-model:open="taskOpen"
      :confirm-loading="taskLoading"
      :mask-closable="!taskLoading"
      :title="taskLabel(taskAction)"
      ok-text="确认执行"
      @ok="confirmTask"
    >
      <p>{{ channel?.channelName }}</p>
      <p v-if="taskAction === 'validate_enable'">
        检查通过后恢复采集与服务，并解除暂停、停用、内容使用及人工限制；失败保持原状态。目录显示设置和已有订阅不变。
      </p>
      <p v-else-if="taskAction === 'verify_recovery'">
        重新采集验证 IT 处理结果，成功后进入恢复观察；失败仍待 IT 处理。
      </p>
      <Input.TextArea
        v-if="taskAction === 'verify_recovery'"
        v-model:value="taskReason"
        aria-label="IT 检查与处理记录"
        placeholder="填写已定位的问题和实际处理措施"
        :rows="3"
        :maxlength="500"
        show-count
      />
      <p v-if="taskError" role="alert" class="mt-3 text-red-600">
        {{ taskError }}
      </p>
    </Modal>
  </Page>
</template>
