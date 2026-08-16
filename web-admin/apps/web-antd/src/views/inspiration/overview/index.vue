<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AdminDependency,
  AdminIssue,
} from '#/features/inspiration/api';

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
  Statistic,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';
import { ArrowRight, Clock3, RefreshCw } from 'lucide-vue-next';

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
  changeStructure,
  collectionScope,
  collectionScopeLabel,
  collectionScopeOptions,
  dependencies,
  dependencySummary,
  dependencyTagColor,
  error,
  governanceIssues,
  governanceIssueTotal,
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

const governanceIssueColumns: TableColumnsType<AdminIssue> = [
  {
    dataIndex: 'objectName',
    key: 'objectName',
    title: '对象',
    width: 180,
  },
  { dataIndex: 'issueType', key: 'issueType', title: '待办', width: 140 },
  {
    dataIndex: 'reasonSummary',
    key: 'reasonSummary',
    title: '说明',
    width: 260,
  },
  { align: 'right', key: 'action', title: '操作', width: 80 },
];

const dependencyColumns: TableColumnsType<AdminDependency> = [
  {
    dataIndex: 'dependencyName',
    fixed: 'left',
    key: 'dependencyName',
    title: '扩展服务',
    width: 190,
  },
  { dataIndex: 'enabled', key: 'enabled', title: '开关', width: 90 },
  { dataIndex: 'status', key: 'status', title: '健康状态', width: 130 },
  {
    dataIndex: 'affectedCapability',
    key: 'affectedCapability',
    title: '影响能力',
    width: 220,
  },
  {
    dataIndex: 'fallbackCapability',
    key: 'fallbackCapability',
    title: '降级路径',
    width: 220,
  },
  {
    dataIndex: 'responseTimeMillis',
    key: 'responseTimeMillis',
    title: '响应时间',
    width: 120,
  },
  {
    dataIndex: 'checkedTime',
    key: 'checkedTime',
    title: '检查时间',
    width: 170,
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

function summaryTagColor(tone: unknown) {
  if (tone === 'good') return 'green';
  if (tone === 'warning') return 'orange';
  if (tone === 'positive') return 'blue';
  return undefined;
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

    <section aria-label="核心状态摘要" class="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
      <Card v-for="item in summaryCards" :key="item.key" class="h-full">
        <Skeleton
          v-if="loading"
          active
          :paragraph="{ rows: 2 }"
          :title="{ width: '45%' }"
        />
        <template v-else>
          <div class="mb-4 flex items-center gap-3">
            <span
              class="grid size-9 shrink-0 place-items-center rounded-lg"
              :class="summaryIconClass(item.tone)"
            >
              <component :is="item.icon" class="size-4" />
            </span>
            <strong class="min-w-0 flex-1 text-sm font-medium">
              {{ item.label }}
            </strong>
            <Tag :color="summaryTagColor(item.cornerTone)">
              {{ item.corner }}
            </Tag>
          </div>

          <Statistic :title="item.unit" :value="item.value" />

          <div class="mt-4 grid grid-cols-2 divide-x divide-border border-t pt-3">
            <div
              v-for="metric in item.sideMetrics"
              :key="metric.label"
              class="px-3 first:pl-0 last:pr-0"
            >
              <div class="text-xs text-muted-foreground">{{ metric.label }}</div>
              <div class="mt-1 text-sm font-semibold">{{ metric.value }}</div>
            </div>
          </div>
        </template>
      </Card>
    </section>

    <section aria-label="待处理问题" class="grid gap-4 2xl:grid-cols-[minmax(0,1.35fr)_minmax(420px,0.65fr)]">
      <Card>
        <template #title>
          <div class="flex items-center gap-2">
            <span>当前运行异常</span>
            <Tag :color="runtimeIssueTotal ? 'red' : 'green'">
              {{ formatCount(runtimeIssueTotal) }} 项
            </Tag>
          </div>
        </template>
        <template #extra>
          <span class="text-xs text-muted-foreground">
            只展示影响持续采集或活跃订阅的问题
          </span>
        </template>

        <Table
          :columns="runtimeIssueColumns"
          :data-source="runtimeIssues"
          :loading="loading"
          :locale="{ emptyText: '当前没有运行异常' }"
          :pagination="false"
          :row-key="issueRowKey"
          :scroll="{ x: 1000 }"
          size="small"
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
              <div>{{ record.reasonSummary || record.reasonCode || '未提供原因' }}</div>
              <div
                v-if="record.affectedUserCount || record.affectedWorkspaceCount"
                class="text-xs text-muted-foreground"
              >
                影响订阅 {{ formatCount(record.affectedUserCount || 0) }}，工作区
                {{ formatCount(record.affectedWorkspaceCount || 0) }}
              </div>
            </template>
            <template v-else-if="column.key === 'lastDetectedTime'">
              {{ formatAdminTime(record.lastDetectedTime || record.firstDetectedTime) }}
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

      <Card>
        <template #title>
          <div class="flex items-center gap-2">
            <span>治理待办</span>
            <Tag color="orange">{{ formatCount(governanceIssueTotal) }} 项</Tag>
          </div>
        </template>
        <template #extra>
          <Button
            size="small"
            type="link"
            @click="router.push('/admin/inspiration/news/channels')"
          >
            进入渠道管理
            <template #icon><ArrowRight class="size-4" /></template>
          </Button>
        </template>

        <Table
          :columns="governanceIssueColumns"
          :data-source="governanceIssues"
          :loading="loading"
          :pagination="false"
          :row-key="issueRowKey"
          :scroll="{ x: 660 }"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'objectName'">
              <div class="font-medium">
                {{ record.objectName || record.objectKey || '未命名对象' }}
              </div>
              <div class="text-xs text-muted-foreground">
                {{ record.platformName || labelOf(record.objectType) }}
              </div>
            </template>
            <template v-else-if="column.key === 'issueType'">
              <Tag color="orange">{{ labelOf(record.issueType) }}</Tag>
            </template>
            <template v-else-if="column.key === 'reasonSummary'">
              {{ record.reasonSummary || record.reasonCode || '待处理' }}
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
            <Empty :image="simpleEmptyImage" description="当前没有治理待办" />
          </template>
        </Table>
      </Card>
    </section>

    <section aria-label="采集和渠道结构" class="grid gap-4 xl:grid-cols-[minmax(0,1.45fr)_minmax(380px,0.55fr)]">
      <Card>
        <template #title>
          <div>
            <div class="font-medium">采集运行</div>
            <div class="mt-1 text-xs font-normal text-muted-foreground">
              {{ collectionScopeLabel }} ·
              {{ range === '7d' ? '最近7天，每6小时汇总' : '最近24小时，每30分钟汇总' }}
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

        <div class="mb-2 grid grid-cols-1 divide-y border-b sm:grid-cols-3 sm:divide-x sm:divide-y-0">
          <div v-for="item in trendSummary" :key="item.title" class="px-4 py-3 first:pl-0 last:pr-0">
            <Statistic :title="item.title" :value="item.value" />
          </div>
        </div>

        <Skeleton v-if="loading" active :paragraph="{ rows: 8 }" />
        <OverviewTrendChart
          v-else-if="overview && overview.trend.length > 0"
          :overview="overview"
        />
        <Empty
          v-else
          :image="simpleEmptyImage"
          description="当前时间范围内没有采集运行记录"
        />
      </Card>

      <Card>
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

    <Card>
      <template #title>
        <div>
          <div class="font-medium">扩展服务状态</div>
          <div class="mt-1 text-xs font-normal text-muted-foreground">
            是否开启与健康状态分开显示，避免把“已配置”误判为“运行正常”
          </div>
        </div>
      </template>
      <template #extra>
        <div class="flex items-center gap-3 text-xs text-muted-foreground">
          <span>正常 {{ dependencySummary.healthy }}</span>
          <span>异常 {{ dependencySummary.degraded }}</span>
          <span>关闭 {{ dependencySummary.disabled }}</span>
          <Button
            size="small"
            type="link"
            @click="router.push('/admin/inspiration/news/settings')"
          >
            查看配置
          </Button>
        </div>
      </template>

      <Table
        :columns="dependencyColumns"
        :data-source="dependencies"
        :loading="loading"
        :pagination="false"
        row-key="dependencyKey"
        :scroll="{ x: 1200 }"
        size="small"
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
          <template v-else-if="column.key === 'affectedCapability'">
            {{ record.affectedCapability || '未声明' }}
          </template>
          <template v-else-if="column.key === 'fallbackCapability'">
            {{ record.fallbackCapability || '无降级路径' }}
          </template>
          <template v-else-if="column.key === 'responseTimeMillis'">
            <span v-if="record.responseTimeMillis != null" class="inline-flex items-center gap-1">
              <Clock3 class="size-3.5" />
              {{ record.responseTimeMillis }} ms
            </span>
            <span v-else>未记录</span>
          </template>
          <template v-else-if="column.key === 'checkedTime'">
            {{ formatAdminTime(record.checkedTime) }}
          </template>
        </template>
        <template #emptyText>
          <Empty :image="simpleEmptyImage" description="暂无扩展服务状态" />
        </template>
      </Table>

      <div class="mt-3 text-right text-xs text-muted-foreground">
        统计时间 {{ formatAdminTime(overview?.asOfTime) }}
      </div>
    </Card>
  </Page>
</template>
