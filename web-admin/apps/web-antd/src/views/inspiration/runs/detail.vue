<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Page } from '@vben/common-ui';
import {
  Button,
  Descriptions,
  DescriptionsItem,
  Empty,
  Grid as AntGrid,
  Modal,
  Skeleton,
  Space,
  Tag,
} from 'ant-design-vue';
import { ArrowLeft, RefreshCw } from 'lucide-vue-next';
import { useVbenVxeGrid } from '#/adapter/vxe-table';
import type { AdminRunItem } from '#/features/inspiration/api';
import { listAdminRunItems } from '#/features/inspiration/api';
import {
  formatAdminTime,
  formatAdminRawHeat,
  formatAdminReason,
  formatCount,
  labelOf,
  runResultNote,
} from '#/features/inspiration/model';
import { useAdminRunDetailRuntime } from '#/features/inspiration/model/runtime/useAdminRunDetailRuntime';

const {
  error,
  goBack,
  load,
  loading,
  openHotspot,
  openItem,
  recordId,
  run,
  statusColor,
} = useAdminRunDetailRuntime();
const selected = ref<AdminRunItem | null>(null);
const screens = AntGrid.useBreakpoint();
const detailColumns = computed(() =>
  screens.value.xl ? 3 : screens.value.sm ? 2 : 1,
);
const observationColumns = computed(() => (screens.value.sm ? 2 : 1));
const metrics = computed(() => {
  try {
    return JSON.stringify(
      JSON.parse(selected.value?.metricJson || '{}'),
      null,
      2,
    );
  } catch {
    return '{}';
  }
});
const [Grid, gridApi] = useVbenVxeGrid<AdminRunItem>({
  formOptions: {
    submitOnEnter: true,
    schema: [
      {
        fieldName: 'keyword',
        component: 'Input',
        label: '条目',
        componentProps: { allowClear: true, placeholder: '标题、摘要、标识' },
      },
      {
        fieldName: 'hitInRecord',
        component: 'Select',
        label: '本批次命中',
        componentProps: {
          allowClear: true,
          options: [
            { label: '是', value: 'true' },
            { label: '否', value: 'false' },
          ],
        },
      },
    ],
  },
  gridOptions: {
    align: 'left',
    headerAlign: 'left',
    columns: [
      {
        field: 'itemTitle',
        title: '条目（当前标题）',
        minWidth: 260,
        align: 'left',
        slots: { default: 'title' },
      },
      {
        field: 'hitInRecord',
        visible: false,
        title: '本批次命中',
        minWidth: 110,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          cellValue ? '是' : '否',
      },
      { field: 'rankNo', title: '原始排名', minWidth: 95 },
      {
        field: 'rawHeatText',
        title: '原始热度',
        minWidth: 120,
        slots: { default: 'rawHeat' },
      },
      { field: 'heatScore', title: '观测热度', minWidth: 95, visible: false },
      { field: 'heatRankNo', title: '热度排名', minWidth: 95, visible: false },
      {
        field: 'observationStatus',
        title: '观测状态',
        minWidth: 110,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          labelOf(cellValue),
      },
      {
        field: 'capturedTime',
        title: '观测时间',
        minWidth: 168,
        formatter: ({ cellValue }: { cellValue: unknown }) =>
          formatAdminTime(cellValue),
      },
      {
        title: '操作',
        minWidth: 130,
        fixed: 'right',
        slots: { default: 'action' },
      },
    ],
    height: 560,
    cellConfig: { height: 60 },
    rowConfig: { keyField: 'observationId' },
    pagerConfig: { pageSize: 10, pageSizes: [10, 20, 30, 50, 100] },
    toolbarConfig: {
      refresh: true,
      search: true,
      zoom: true,
      custom: true,
      export: false,
    },
    proxyConfig: {
      ajax: {
        query: async (
          { page }: { page: { currentPage: number; pageSize: number } },
          filters: Record<string, unknown>,
        ) => {
          const result = await listAdminRunItems(recordId.value, {
            keyword: String(filters.keyword || ''),
            hitInRecord: filters.hitInRecord
              ? filters.hitInRecord === 'true'
              : undefined,
            limit: page.pageSize,
            offset: (page.currentPage - 1) * page.pageSize,
          });
          return { items: result.records, total: result.totalCount };
        },
      },
    },
  },
});
async function refresh() {
  await load();
  if (run.value) await gridApi.query();
}
watch(
  recordId,
  () => {
    selected.value = null;
    void load();
  },
  { immediate: true },
);
</script>

<template>
  <Page :title="`${run?.channelName || '渠道'} · 采集记录`">
    <template #extra
      ><Space
        ><Button type="link" @click="goBack"
          ><template #icon><ArrowLeft :size="16" /></template>返回</Button
        ><Button :loading="loading" @click="refresh"
          ><template #icon><RefreshCw :size="16" /></template>刷新</Button
        ></Space
      ></template
    >
    <div class="flex min-w-0 flex-col gap-4">
      <p v-if="error" role="alert" class="text-sm text-red-600">{{ error }}</p>
      <Skeleton v-if="loading && !run" active />
      <Empty v-else-if="!run" description="没有找到该采集批次" />
      <template v-if="run">
        <section class="bg-background p-6">
          <div class="mb-4 flex flex-wrap items-center gap-3">
            <h2 class="m-0 text-base font-semibold">本次采集结果</h2>
            <Tag :color="statusColor(run.status)">{{
              labelOf(run.status)
            }}</Tag>
          </div>
          <p
            v-if="runResultNote(run)"
            class="mb-4 max-w-3xl whitespace-pre-wrap break-words text-sm"
          >
            {{ runResultNote(run) }}
          </p>
          <Descriptions
            :column="detailColumns"
            :label-style="{ width: '112px' }"
          >
            <DescriptionsItem label="开始时间">{{
              formatAdminTime(run.startedTime)
            }}</DescriptionsItem>
            <DescriptionsItem label="完成时间">{{
              formatAdminTime(run.finishedTime)
            }}</DescriptionsItem>
            <DescriptionsItem label="耗时"
              >{{ formatCount(run.latencyMillis) }} ms</DescriptionsItem
            >
            <DescriptionsItem label="有效内容">{{
              formatCount(run.validCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="新增内容">{{
              formatCount(run.insertedCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="更新内容">{{
              formatCount(run.updatedCount)
            }}</DescriptionsItem>
          </Descriptions>
        </section>
        <Grid
          :key="recordId"
          class="h-auto min-w-0 shrink-0"
          table-title="本次采集内容"
        >
          <template #title="{ row }"
            ><Button
              type="link"
              class="h-auto! max-w-full justify-start! p-0! text-left!"
              :disabled="!row.channelItemId"
              @click="openItem(row)"
              ><span class="truncate">{{
                row.itemTitle || '未命名条目'
              }}</span></Button
            ></template
          >
          <template #rawHeat="{ row }">{{
            formatAdminRawHeat(row.rawHeatText, row.rawHeatValue)
          }}</template>
          <template #action="{ row }"
            ><Space
              ><Button type="link" class="p-0!" @click="selected = row"
                >观测</Button
              ><Button
                v-if="row.hotspotItemId"
                type="link"
                class="p-0!"
                @click="openHotspot(row)"
                >热点</Button
              ></Space
            ></template
          >
        </Grid>
      </template>
    </div>
    <Modal
      :body-style="{
        maxHeight: '70vh',
        overflowY: 'auto',
        overflowWrap: 'anywhere',
      }"
      :open="Boolean(selected)"
      title="批次观测"
      width="760px"
      :footer="null"
      @cancel="selected = null"
    >
      <Descriptions
        v-if="selected"
        :column="observationColumns"
        :label-style="{ width: '112px' }"
      >
        <DescriptionsItem label="观测时间" :span="observationColumns">{{
          formatAdminTime(selected.capturedTime)
        }}</DescriptionsItem>
        <DescriptionsItem label="热度">{{
          selected.heatScore ?? '-'
        }}</DescriptionsItem>
        <DescriptionsItem label="可信度">{{
          selected.heatConfidence ?? '-'
        }}</DescriptionsItem>
        <DescriptionsItem label="渠道覆盖">{{
          selected.channelCoverageCount ?? '-'
        }}</DescriptionsItem>
        <DescriptionsItem label="平台覆盖">{{
          selected.platformCoverageCount ?? '-'
        }}</DescriptionsItem>
        <DescriptionsItem label="趋势">{{
          labelOf(selected.trendStatus)
        }}</DescriptionsItem>
        <DescriptionsItem label="连续未命中">{{
          selected.missCount ?? 0
        }}</DescriptionsItem>
        <DescriptionsItem label="热度依据" :span="observationColumns">{{
          formatAdminReason(selected.heatReason, '') ||
          labelOf(selected.heatSource, '未提供')
        }}</DescriptionsItem>
        <DescriptionsItem label="观测原因" :span="observationColumns">{{
          formatAdminReason(selected.observationReason)
        }}</DescriptionsItem>
      </Descriptions>
      <details class="mt-4 border-t pt-4">
        <summary class="cursor-pointer text-sm font-medium">原始指标</summary>
        <pre
          class="mt-3 max-h-72 overflow-auto whitespace-pre-wrap break-all text-xs"
          >{{ metrics }}</pre
        >
      </details>
    </Modal>
  </Page>
</template>
