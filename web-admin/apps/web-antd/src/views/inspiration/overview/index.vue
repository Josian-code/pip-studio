<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AdminDependency, AdminIssue } from '#/features/inspiration/api';

import { computed } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Empty,
  Segmented,
  Select,
  Skeleton,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';
import { Clock3, RefreshCw } from 'lucide-vue-next';

import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminOverviewRuntime } from '#/features/inspiration/model/runtime/useAdminOverviewRuntime';

import OverviewStructureChart from './overview-structure-chart.vue';
import OverviewTrendChart from './overview-trend-chart.vue';

const {
  changeCollectionScope,
  changeRange,
  changeRuntimeIssuePage,
  changeStructure,
  collectionScope,
  collectionScopeLabel,
  collectionScopeOptions,
  dependencies,
  dependencyTagColor,
  error,
  issueTagColor,
  load,
  loading,
  openIssue,
  overview,
  range,
  rangeOptions,
  refreshing,
  router,
  runtimeIssues,
  runtimeIssuePage,
  runtimeIssuePageSize,
  runtimeIssueTotal,
  structureDimension,
  structureOptions,
  summaryCards,
  visibleBreakdown,
} = useAdminOverviewRuntime();

const simpleEmptyImage = Empty.PRESENTED_IMAGE_SIMPLE;

const runtimeIssueColumns: TableColumnsType<AdminIssue> = [
  { dataIndex: 'severity', key: 'severity', title: '级别', width: 88 },
  {
    dataIndex: 'objectName',
    key: 'objectName',
    title: '对象',
    width: 190,
  },
  { dataIndex: 'issueType', key: 'issueType', title: '问题', width: 150 },
  {
    dataIndex: 'reasonSummary',
    key: 'reasonSummary',
    title: '影响与原因',
    width: 320,
  },
  {
    dataIndex: 'lastDetectedTime',
    key: 'lastDetectedTime',
    title: '最近发现',
    width: 170,
  },
  { align: 'right', key: 'action', title: '操作', width: 80 },
];

const dependencyColumns: TableColumnsType<AdminDependency> = [
  {
    dataIndex: 'dependencyName',
    key: 'dependencyName',
    title: '扩展服务',
    width: 180,
  },
  { dataIndex: 'enabled', key: 'enabled', title: '开关', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'responseTimeMillis',
    key: 'responseTimeMillis',
    title: '响应时间',
    width: 110,
  },
];

const trendSummary = computed(() => [
  {
    title: range.value === '7d' ? '7天完成调用' : '24小时完成调用',
    value: formatCount(overview.value?.completedRunCount),
  },
  {
    title: '采集成功率',
    value:
      overview.value?.successRate === null ||
      overview.value?.successRate === undefined
        ? '暂无记录'
        : `${Number(overview.value.successRate).toFixed(1)}%`,
  },
  {
    title: '当前调度积压',
    value: formatCount(overview.value?.currentBacklogCount),
  },
]);

function summaryIconClass(tone: string) {
  const classes: Record<string, string> = {
    blue: 'bg-blue-50 text-blue-600 dark:bg-blue-950/40 dark:text-blue-300',
    green:
      'bg-green-50 text-green-600 dark:bg-green-950/40 dark:text-green-300',
    orange:
      'bg-orange-50 text-orange-600 dark:bg-orange-950/40 dark:text-orange-300',
    purple:
      'bg-purple-50 text-purple-600 dark:bg-purple-950/40 dark:text-purple-300',
  };
  return classes[tone] || classes.blue;
}

function summaryStatusClass(tone: unknown) {
  if (tone === 'good') return 'text-green-600 dark:text-green-400';
  if (tone === 'warning') return 'text-orange-600 dark:text-orange-400';
  return 'text-muted-foreground';
}

function issueRowKey(record: AdminIssue) {
  return [
    record.objectType,
    record.objectId ?? record.objectKey ?? record.platformKey ?? 'unknown',
    record.issueType,
  ].join('-');
}

function canOpenIssue(record: Record<string, unknown>) {
  const issue = record as unknown as AdminIssue;
  return Boolean(
    (issue.objectType === 'channel' && issue.objectId) ||
    (issue.objectType === 'platform' && issue.platformKey),
  );
}

function openIssueRecord(record: Record<string, unknown>) {
  openIssue(record as unknown as AdminIssue);
}

function changeRuntimeIssueTable(pagination: { current?: number }) {
  changeRuntimeIssuePage(Number(pagination.current || 1));
}

function showRuntimeIssueTotal(total: number) {
  return `共 ${formatCount(total)} 条`;
}

function dependencyColor(record: Record<string, unknown>) {
  return dependencyTagColor(record as unknown as AdminDependency);
}
</script>

<template>
  <Page
    content-class="space-y-4"
    description="查看热榜与订阅供给、采集运行事实，以及当前需要处理的问题。"
    header-class="flex-wrap gap-4"
    title="运行总览"
  >
    <template #extra>
      <div class="flex flex-wrap items-center justify-end gap-2">
        <Segmented
          :options="rangeOptions"
          :value="range"
          @change="changeRange"
        />
        <Tooltip title="刷新运行总览与依赖状态">
          <Button :loading="refreshing" @click="load(true)">
            <template #icon><RefreshCw class="size-4" /></template>
            刷新
          </Button>
        </Tooltip>
      </div>
    </template>

    <Alert
      v-if="error"
      show-icon
      type="error"
      :description="error"
      message="运行总览加载失败"
    >
      <template #action>
        <Button size="small" @click="load(true)">重新加载</Button>
      </template>
    </Alert>

    <section
      aria-label="核心状态摘要"
      class="grid gap-4 sm:grid-cols-2 xl:grid-cols-4"
    >
      <Card
        v-for="item in summaryCards"
        :key="item.key"
        class="summary-card h-full"
      >
        <Skeleton
          v-if="loading"
          active
          :paragraph="{ rows: 1 }"
          :title="{ width: '45%' }"
        />
        <div v-else class="flex h-full flex-col">
          <div class="flex items-center gap-3">
            <span
              class="grid size-8 shrink-0 place-items-center rounded-md"
              :class="summaryIconClass(item.tone)"
            >
              <component :is="item.icon" class="size-4" />
            </span>
            <strong class="min-w-0 flex-1 text-sm font-semibold">
              {{ item.label }}
            </strong>
            <span
              class="inline-flex shrink-0 items-center gap-1.5 text-xs font-medium"
              :class="summaryStatusClass(item.statusTone)"
            >
              <i class="size-1.5 rounded-full bg-current"></i>
              {{ item.status }}
            </span>
          </div>

          <div class="mt-3 flex items-baseline gap-2">
            <span class="text-3xl font-semibold leading-none tabular-nums">
              {{ item.value }}
            </span>
            <span class="text-xs text-muted-foreground">{{ item.unit }}</span>
          </div>

          <div
            class="mt-auto flex flex-wrap items-center gap-x-5 gap-y-1 pt-3 text-xs"
          >
            <span
              v-for="metric in item.metrics"
              :key="metric.label"
              class="inline-flex items-center gap-1.5 whitespace-nowrap text-muted-foreground"
            >
              {{ metric.label }}
              <strong
                class="font-semibold text-foreground"
                :class="
                  metric.tone === 'orange'
                    ? 'text-orange-600 dark:text-orange-400'
                    : ''
                "
              >
                {{ metric.value }}
              </strong>
            </span>
          </div>
        </div>
      </Card>
    </section>

    <section
      aria-label="采集运行和渠道结构"
      class="grid gap-4 xl:grid-cols-[minmax(0,1.45fr)_minmax(380px,0.55fr)]"
    >
      <Card>
        <template #title>
          <div>
            <div class="font-medium">采集运行</div>
            <div class="mt-1 text-xs font-normal text-muted-foreground">
              {{ collectionScopeLabel }} ·
              {{
                range === '7d'
                  ? '最近7天，每6小时汇总'
                  : '最近24小时，每30分钟汇总'
              }}
            </div>
          </div>
        </template>
        <template #extra>
          <Segmented
            :options="collectionScopeOptions"
            :value="collectionScope"
            @change="changeCollectionScope"
          />
        </template>

        <div class="collection-metrics mb-3 grid sm:grid-cols-3">
          <div
            v-for="item in trendSummary"
            :key="item.title"
            class="collection-metric"
          >
            <span class="text-xs text-muted-foreground">{{ item.title }}</span>
            <strong class="text-lg font-semibold leading-none tabular-nums">
              {{ item.value }}
            </strong>
          </div>
        </div>

        <Skeleton v-if="loading" active :paragraph="{ rows: 8 }" />
        <OverviewTrendChart v-else-if="overview" :overview="overview" />
      </Card>

      <Card class="overview-structure-card h-full">
        <template #title>
          <div>
            <div class="font-medium">渠道供给结构</div>
            <div class="mt-1 text-xs font-normal text-muted-foreground">
              双能力渠道独立归类，不重复计数
            </div>
          </div>
        </template>
        <template #extra>
          <Select
            class="w-32"
            :options="structureOptions"
            :value="structureDimension"
            @change="changeStructure"
          />
        </template>

        <Skeleton v-if="loading" active :paragraph="{ rows: 8 }" />
        <OverviewStructureChart
          v-else-if="overview && visibleBreakdown.length > 0"
          class="min-h-[400px] flex-1"
          :dimension="structureDimension"
          :items="visibleBreakdown"
          :total="overview.channelCount"
        />
        <Empty
          v-else
          :image="simpleEmptyImage"
          description="暂无渠道结构数据"
        />
      </Card>
    </section>

    <section
      aria-label="运行异常和扩展服务"
      class="grid gap-4 xl:grid-cols-[minmax(0,1.2fr)_minmax(440px,0.8fr)]"
    >
      <Card class="overview-status-card h-full">
        <template #title>
          <div>
            <div class="font-medium">当前运行异常</div>
            <div class="mt-1 text-xs font-normal text-muted-foreground">
              只展示影响持续采集或活跃订阅的问题
            </div>
          </div>
        </template>
        <template #extra>
          <Button
            size="small"
            type="link"
            @click="
              router.push({
                path: '/admin/inspiration/news/channels',
                query: { issueStatus: 'abnormal' },
              })
            "
          >
            查看更多
          </Button>
        </template>

        <Table
          class="overview-status-table flex-1"
          :columns="runtimeIssueColumns"
          :data-source="runtimeIssues"
          :loading="loading || refreshing"
          :locale="{ emptyText: '当前没有运行异常' }"
          :pagination="{
            current: runtimeIssuePage,
            pageSize: runtimeIssuePageSize,
            showLessItems: true,
            showSizeChanger: false,
            showTotal: showRuntimeIssueTotal,
            total: runtimeIssueTotal,
          }"
          :row-key="issueRowKey"
          :scroll="{ x: 1000 }"
          size="small"
          @change="changeRuntimeIssueTable"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'severity'">
              <Tag :color="issueTagColor(record.severity)">
                {{ labelOf(record.severity) }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'objectName'">
              <div class="font-medium">
                {{ record.objectName || record.objectKey || '未命名对象' }}
              </div>
              <div class="text-xs text-muted-foreground">
                {{ record.platformName || labelOf(record.objectType) }}
              </div>
            </template>
            <template v-else-if="column.key === 'issueType'">
              {{ labelOf(record.issueType) }}
            </template>
            <template v-else-if="column.key === 'reasonSummary'">
              <div>
                {{ record.reasonSummary || record.reasonCode || '未提供原因' }}
              </div>
              <div
                v-if="record.affectedUserCount || record.affectedWorkspaceCount"
                class="text-xs text-muted-foreground"
              >
                影响订阅
                {{ formatCount(record.affectedUserCount || 0) }}，工作区
                {{ formatCount(record.affectedWorkspaceCount || 0) }}
              </div>
            </template>
            <template v-else-if="column.key === 'lastDetectedTime'">
              {{
                formatAdminTime(
                  record.lastDetectedTime || record.firstDetectedTime,
                )
              }}
            </template>
            <template v-else-if="column.key === 'action'">
              <Button
                :disabled="!canOpenIssue(record)"
                size="small"
                type="link"
                @click="openIssueRecord(record)"
              >
                查看
              </Button>
            </template>
          </template>
          <template #emptyText>
            <Empty :image="simpleEmptyImage" description="当前没有运行异常" />
          </template>
        </Table>
      </Card>

      <Card class="overview-status-card h-full">
        <template #title>
          <div>
            <div class="font-medium">扩展服务状态</div>
            <div class="mt-1 text-xs font-normal text-muted-foreground">
              查看采集扩展能力是否可用
            </div>
          </div>
        </template>
        <template #extra>
          <Button
            size="small"
            type="link"
            @click="router.push('/admin/inspiration/news/settings')"
          >
            查看配置
          </Button>
        </template>

        <Table
          class="overview-status-table flex-1"
          :columns="dependencyColumns"
          :data-source="dependencies"
          :loading="loading"
          :pagination="false"
          row-key="dependencyKey"
          size="small"
          table-layout="fixed"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'dependencyName'">
              <div class="font-medium">{{ record.dependencyName }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.dependencyKey }}
              </div>
            </template>
            <template v-else-if="column.key === 'enabled'">
              <Tag :color="record.enabled ? 'blue' : undefined">
                {{ record.enabled ? '已开启' : '已关闭' }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag :color="dependencyColor(record)">
                {{ record.enabled ? labelOf(record.status) : '不探测' }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'responseTimeMillis'">
              <span
                v-if="record.responseTimeMillis != null"
                class="inline-flex items-center gap-1"
              >
                <Clock3 class="size-3.5" />
                {{ record.responseTimeMillis }} ms
              </span>
              <span v-else>未记录</span>
            </template>
          </template>
          <template #emptyText>
            <Empty :image="simpleEmptyImage" description="暂无扩展服务状态" />
          </template>
        </Table>
        <div aria-hidden="true" class="overview-pagination-spacer"></div>
      </Card>
    </section>
  </Page>
</template>

<style scoped>
:deep(.summary-card .ant-card-body) {
  min-height: 132px;
  padding: 18px;
}

.collection-metrics {
  overflow: hidden;
  background: hsl(var(--muted) / 18%);
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
}

.collection-metric {
  display: flex;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
  min-height: 54px;
  padding: 10px 14px;
}

.collection-metric + .collection-metric {
  border-top: 1px solid hsl(var(--border));
}

@media (min-width: 640px) {
  .collection-metric + .collection-metric {
    border-top: 0;
    border-left: 1px solid hsl(var(--border));
  }
}

.overview-structure-card {
  display: flex;
  flex-direction: column;
}

:deep(.overview-structure-card .ant-card-body) {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
}

.overview-status-card {
  display: flex;
  flex-direction: column;
}

:deep(.overview-status-card .ant-card-head) {
  min-height: 65px;
}

:deep(.overview-status-card .ant-card-body) {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
}

:deep(.overview-status-table) {
  display: flex;
  flex: 1;
  flex-direction: column;
  width: 100%;
  min-height: 0;
}

:deep(.overview-status-table .ant-spin-nested-loading),
:deep(.overview-status-table .ant-spin-container),
:deep(.overview-status-table .ant-table) {
  display: flex;
  flex: 1;
  flex-direction: column;
  width: 100%;
}

:deep(.overview-status-table .ant-table-container) {
  flex: 1;
}

.overview-pagination-spacer {
  flex: none;
  height: 64px;
}
</style>
