<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AdminDependency,
  AdminProfile,
  AdminRetention,
} from '../../../features/inspiration/api';

import { computed, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Descriptions,
  DescriptionsItem,
  Empty,
  Skeleton,
  Statistic,
  Table,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';

import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '../../../features/inspiration/model';
import { useAdminSettingsRuntime } from '../../../features/inspiration/model/runtime/useAdminSettingsRuntime';

type SettingsTabKey = 'catalog' | 'dependencies' | 'profiles' | 'retention';

const activeTab = ref<SettingsTabKey>('dependencies');

const {
  batchPolicy,
  catalog,
  dependencies,
  error,
  load,
  loading,
  profiles,
  retention,
} = useAdminSettingsRuntime();

const simpleEmptyImage = Empty.PRESENTED_IMAGE_SIMPLE;

const hasLoadedData = computed(
  () =>
    dependencies.value.length > 0 ||
    retention.value.length > 0 ||
    profiles.value.length > 0 ||
    Boolean(catalog.value) ||
    Boolean(batchPolicy.value),
);

const catalogMetrics = computed(() => {
  const value = catalog.value;
  if (!value) return [];
  return [
    { label: '平台', value: value.platformCount },
    { label: '渠道', value: value.channelCount },
    { label: '热榜渠道', value: value.hotlistChannelCount },
    { label: '订阅渠道', value: value.subscriptionChannelCount },
    { label: '双能力渠道', value: value.dualCapabilityChannelCount },
    { label: '可执行渠道', value: value.executableChannelCount },
    { label: '参数模板', value: value.templateChannelCount },
    { label: '工作区渠道', value: value.workspaceChannelCount },
  ];
});

const dependencyColumns: TableColumnsType<AdminDependency> = [
  {
    dataIndex: 'dependencyName',
    fixed: 'left',
    key: 'dependencyName',
    title: '依赖',
    width: 190,
  },
  { dataIndex: 'enabled', key: 'enabled', title: '开关', width: 90 },
  { dataIndex: 'status', key: 'status', title: '健康状态', width: 140 },
  { dataIndex: 'probeType', key: 'probe', title: '探针', width: 150 },
  {
    dataIndex: 'affectedCapability',
    key: 'affectedCapability',
    title: '影响能力',
    width: 210,
  },
  {
    dataIndex: 'fallbackCapability',
    key: 'fallbackCapability',
    title: '降级路径',
    width: 210,
  },
  { dataIndex: 'checkedTime', key: 'checkedTime', title: '检查时间', width: 190 },
];

const retentionColumns: TableColumnsType<AdminRetention> = [
  {
    dataIndex: 'dataType',
    fixed: 'left',
    key: 'dataType',
    title: '数据类型',
    width: 210,
  },
  {
    align: 'right',
    dataIndex: 'retentionDays',
    key: 'retentionDays',
    title: '保留周期',
    width: 120,
  },
  {
    align: 'right',
    dataIndex: 'protectedReferenceCount',
    key: 'protectedReferenceCount',
    title: '受保护引用',
    width: 130,
  },
  {
    dataIndex: 'lastCleanupStatus',
    key: 'lastCleanupStatus',
    title: '最近清理',
    width: 180,
  },
  {
    align: 'right',
    dataIndex: 'lastCleanupDeletedCount',
    key: 'lastCleanupDeletedCount',
    title: '最近删除',
    width: 120,
  },
  {
    dataIndex: 'lastCleanupTime',
    key: 'lastCleanupTime',
    title: '上次清理时间',
    width: 170,
  },
  {
    dataIndex: 'nextCleanupTime',
    key: 'nextCleanupTime',
    title: '下次计划时间',
    width: 170,
  },
];

const profileColumns: TableColumnsType<AdminProfile> = [
  {
    dataIndex: 'configType',
    fixed: 'left',
    key: 'configType',
    title: '策略类型',
    width: 130,
  },
  { dataIndex: 'configVersion', key: 'configVersion', title: '版本', width: 170 },
  { dataIndex: 'status', key: 'status', title: '档案状态', width: 120 },
  {
    dataIndex: 'runtimeStatus',
    key: 'runtimeStatus',
    title: '运行状态',
    width: 230,
  },
  { dataIndex: 'title', key: 'title', title: '说明', width: 260 },
  {
    dataIndex: 'publishedTime',
    key: 'publishedTime',
    title: '发布时间',
    width: 170,
  },
  { dataIndex: 'updateTime', key: 'updateTime', title: '更新时间', width: 170 },
];

const settingLabels: Record<string, string> = {
  archived: '已归档',
  collection: '采集',
  dedup: '去重',
  degraded: '降级',
  draft: '草稿已保存',
  failure_evidence: '失败证据',
  fault: '故障',
  healthy: '正常',
  heat: '热度',
  hotspot_item: '热点数据',
  industry: '行业',
  observation: '原始观测',
  published: '已发布',
  quality: '质量',
  retention: '保留',
  channel_item: '渠道内容',
  collect_record: '采集记录',
  unknown: '未知',
  unhealthy: '故障',
  unavailable: '故障',
};

function settingLabel(value: unknown, fallback = '未知') {
  const key = String(value || '').trim();
  return settingLabels[key] || labelOf(key, fallback);
}

function dependencyStatusColor(status: unknown) {
  const value = String(status || '').toLowerCase();
  if (['healthy', 'ready', 'success'].includes(value)) return 'green';
  if (['degraded', 'incomplete', 'warning'].includes(value)) return 'orange';
  if (!value || ['pending', 'unknown'].includes(value)) return undefined;
  return 'red';
}

function cleanupStatusColor(status: unknown) {
  const value = String(status || '').toLowerCase();
  if (['succeeded', 'success'].includes(value)) return 'green';
  if (['queued', 'running'].includes(value)) return 'blue';
  if (!value || value === 'unknown') return undefined;
  return 'red';
}

function profileStatusColor(status: unknown) {
  const value = String(status || '').toLowerCase();
  if (value === 'published') return 'green';
  if (value === 'draft') return 'blue';
  if (value === 'archived') return undefined;
  return 'orange';
}

function runtimeStatusColor(status: unknown) {
  const value = String(status || '').toLowerCase();
  if (['active', 'effective', 'healthy', 'ready'].includes(value)) return 'green';
  if (['degraded', 'partial', 'warning'].includes(value)) return 'orange';
  if (!value || value === 'unknown') return undefined;
  return 'red';
}
</script>

<template>
  <Page
    description="查看外部依赖、数据保留、策略档案和目录数据状态。当前页面只读展示已确认的运行事实。"
    title="系统配置"
  >
    <template #extra>
      <Button :loading="loading" @click="load">刷新</Button>
    </template>

    <Alert
      v-if="error"
      class="mb-4"
      :message="error"
      show-icon
      type="error"
    >
      <template #action>
        <Button :loading="loading" size="small" @click="load">重试</Button>
      </template>
    </Alert>

    <Card v-if="loading && !hasLoadedData" :bordered="false">
      <Skeleton active :paragraph="{ rows: 9 }" />
    </Card>

    <Card v-else :bordered="false" class="overflow-hidden">
      <Tabs v-model:active-key="activeTab" :tab-bar-gutter="28">
        <TabPane key="dependencies" tab="运行依赖">
          <section class="pt-2">
            <div class="mb-4 flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 class="m-0 text-base font-semibold">外部运行依赖</h3>
                <p class="mb-0 mt-1 text-sm text-muted-foreground">
                  开关与健康状态分别展示；已配置不代表探针正常。
                </p>
              </div>
              <Tag>只读</Tag>
            </div>

            <Table
              :columns="dependencyColumns"
              :data-source="dependencies"
              :loading="loading"
              :pagination="false"
              row-key="dependencyKey"
              :scroll="{ x: 1180 }"
              size="middle"
            >
              <template #emptyText>
                <Empty :image="simpleEmptyImage" description="暂无依赖状态" />
              </template>

              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'dependencyName'">
                  <div class="font-medium text-foreground">
                    {{ record.dependencyName }}
                  </div>
                  <div class="mt-1 text-xs text-muted-foreground">
                    {{ record.dependencyKey }}
                  </div>
                </template>

                <template v-else-if="column.key === 'enabled'">
                  <Tag :color="record.enabled ? 'green' : undefined">
                    {{ record.enabled ? '已开启' : '已关闭' }}
                  </Tag>
                </template>

                <template v-else-if="column.key === 'status'">
                  <Tag :color="dependencyStatusColor(record.status)">
                    {{ settingLabel(record.status) }}
                  </Tag>
                  <div
                    v-if="record.reasonCode"
                    class="mt-1 break-all text-xs text-muted-foreground"
                  >
                    {{ record.reasonCode }}
                  </div>
                </template>

                <template v-else-if="column.key === 'probe'">
                  <div>{{ record.probeType || '未探测' }}</div>
                  <div class="mt-1 text-xs text-muted-foreground">
                    {{
                      record.responseTimeMillis == null
                        ? '耗时未知'
                        : `${formatCount(record.responseTimeMillis)} ms`
                    }}
                  </div>
                </template>

                <template v-else-if="column.key === 'affectedCapability'">
                  {{ record.affectedCapability || '未记录' }}
                </template>

                <template v-else-if="column.key === 'fallbackCapability'">
                  {{ record.fallbackCapability || '无可确认降级路径' }}
                </template>

                <template v-else-if="column.key === 'checkedTime'">
                  <div>{{ formatAdminTime(record.checkedTime) }}</div>
                  <div class="mt-1 text-xs text-muted-foreground">
                    有效至 {{ formatAdminTime(record.expiresTime) }}
                  </div>
                </template>
              </template>
            </Table>
          </section>
        </TabPane>

        <TabPane key="retention" tab="数据保留">
          <section class="pt-2">
            <div class="mb-4 flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 class="m-0 text-base font-semibold">数据保留事实</h3>
                <p class="mb-0 mt-1 text-sm text-muted-foreground">
                  策略周期、清理结果和受保护引用分别取自当前运行数据。
                </p>
              </div>
              <Tag>只读</Tag>
            </div>

            <Table
              :columns="retentionColumns"
              :data-source="retention"
              :loading="loading"
              :pagination="false"
              row-key="dataType"
              :scroll="{ x: 1100 }"
              size="middle"
            >
              <template #emptyText>
                <Empty :image="simpleEmptyImage" description="暂无数据保留策略" />
              </template>

              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'dataType'">
                  <div class="font-medium text-foreground">
                    {{ settingLabel(record.dataType) }}
                  </div>
                  <div class="mt-1 text-xs text-muted-foreground">
                    {{ record.source || '系统口径' }}
                  </div>
                </template>

                <template v-else-if="column.key === 'retentionDays'">
                  <span class="tabular-nums">
                    {{ record.retentionDays == null ? '未知' : `${record.retentionDays} 天` }}
                  </span>
                </template>

                <template v-else-if="column.key === 'protectedReferenceCount'">
                  <span class="tabular-nums">
                    {{ formatCount(record.protectedReferenceCount) }}
                  </span>
                </template>

                <template v-else-if="column.key === 'lastCleanupStatus'">
                  <Tag :color="cleanupStatusColor(record.lastCleanupStatus)">
                    {{
                      record.lastCleanupStatus
                        ? settingLabel(record.lastCleanupStatus)
                        : '执行未知'
                    }}
                  </Tag>
                  <div
                    v-if="record.lastCleanupReason"
                    class="mt-1 text-xs text-muted-foreground"
                  >
                    {{ record.lastCleanupReason }}
                  </div>
                </template>

                <template v-else-if="column.key === 'lastCleanupDeletedCount'">
                  <span class="tabular-nums">
                    {{ formatCount(record.lastCleanupDeletedCount) }}
                  </span>
                </template>

                <template v-else-if="column.key === 'lastCleanupTime'">
                  {{ formatAdminTime(record.lastCleanupTime) }}
                </template>

                <template v-else-if="column.key === 'nextCleanupTime'">
                  {{ formatAdminTime(record.nextCleanupTime) }}
                </template>
              </template>
            </Table>
          </section>
        </TabPane>

        <TabPane key="profiles" tab="策略档案">
          <section class="pt-2">
            <div class="mb-4 flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 class="m-0 text-base font-semibold">已保存策略档案</h3>
                <p class="mb-0 mt-1 text-sm text-muted-foreground">
                  档案发布状态与运行实例加载状态独立展示，不根据发布结果推断已生效。
                </p>
              </div>
              <Tag>只读</Tag>
            </div>

            <Table
              :columns="profileColumns"
              :data-source="profiles"
              :loading="loading"
              :pagination="false"
              row-key="profileId"
              :scroll="{ x: 1250 }"
              size="middle"
            >
              <template #emptyText>
                <Empty :image="simpleEmptyImage" description="暂无策略档案" />
              </template>

              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'configType'">
                  <span class="font-medium text-foreground">
                    {{ settingLabel(record.configType) }}
                  </span>
                </template>

                <template v-else-if="column.key === 'configVersion'">
                  <span class="font-mono text-xs">{{ record.configVersion }}</span>
                </template>

                <template v-else-if="column.key === 'status'">
                  <Tag :color="profileStatusColor(record.status)">
                    {{ settingLabel(record.status) }}
                  </Tag>
                </template>

                <template v-else-if="column.key === 'runtimeStatus'">
                  <Tag :color="runtimeStatusColor(record.runtimeStatus)">
                    {{ settingLabel(record.runtimeStatus, '生效状态未知') }}
                  </Tag>
                  <div
                    v-if="record.runtimeStatusReason"
                    class="mt-1 text-xs leading-5 text-muted-foreground"
                  >
                    {{ record.runtimeStatusReason }}
                  </div>
                </template>

                <template v-else-if="column.key === 'title'">
                  <div>{{ record.title || '未提供标题' }}</div>
                  <div
                    v-if="record.summary"
                    class="mt-1 line-clamp-2 text-xs leading-5 text-muted-foreground"
                  >
                    {{ record.summary }}
                  </div>
                </template>

                <template v-else-if="column.key === 'publishedTime'">
                  {{ formatAdminTime(record.publishedTime) }}
                </template>

                <template v-else-if="column.key === 'updateTime'">
                  {{ formatAdminTime(record.updateTime) }}
                </template>
              </template>
            </Table>

            <div class="mb-4 mt-8 flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 class="m-0 text-base font-semibold">批量治理运行参数</h3>
                <p class="mb-0 mt-1 text-sm text-muted-foreground">
                  参数来自当前已发布的采集策略，只用于解释批量任务边界。
                </p>
              </div>
              <Tag>只读</Tag>
            </div>

            <Descriptions
              v-if="batchPolicy"
              bordered
              :column="{ lg: 4, md: 2, sm: 2, xs: 1 }"
              size="small"
            >
              <DescriptionsItem label="配置版本">
                <span class="font-mono text-xs">{{ batchPolicy.configVersion }}</span>
              </DescriptionsItem>
              <DescriptionsItem label="单次目标上限">
                {{ formatCount(batchPolicy.maxTargets) }}
              </DescriptionsItem>
              <DescriptionsItem label="预览有效期">
                {{ batchPolicy.previewTtlSeconds }} 秒
              </DescriptionsItem>
              <DescriptionsItem label="分片大小">
                {{ formatCount(batchPolicy.chunkSize) }}
              </DescriptionsItem>
              <DescriptionsItem label="最大并发">
                {{ formatCount(batchPolicy.maxConcurrency) }}
              </DescriptionsItem>
              <DescriptionsItem label="单对象超时">
                {{ batchPolicy.objectTimeoutSeconds }} 秒
              </DescriptionsItem>
              <DescriptionsItem label="任务超时">
                {{ batchPolicy.jobTimeoutSeconds }} 秒
              </DescriptionsItem>
              <DescriptionsItem label="最大重试">
                {{ formatCount(batchPolicy.maxRetries) }}
              </DescriptionsItem>
              <DescriptionsItem label="来源" :span="2">
                {{ batchPolicy.source || '已发布系统配置' }}
              </DescriptionsItem>
              <DescriptionsItem label="数据时间" :span="2">
                {{ formatAdminTime(batchPolicy.asOfTime) }}
              </DescriptionsItem>
            </Descriptions>
            <Empty
              v-else
              :image="simpleEmptyImage"
              description="暂无可确认的批量治理参数"
            />
          </section>
        </TabPane>

        <TabPane key="catalog" tab="目录数据">
          <section class="pt-2">
            <div class="mb-4 flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 class="m-0 text-base font-semibold">目录数据状态</h3>
                <p class="mb-0 mt-1 text-sm text-muted-foreground">
                  展示当前平台、渠道和模板存量，不把存量统计解释成最近导入成功。
                </p>
              </div>
              <Tag>只读</Tag>
            </div>

            <template v-if="catalog">
              <div class="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
                <Card
                  v-for="item in catalogMetrics"
                  :key="item.label"
                  class="shadow-none"
                  size="small"
                >
                  <Statistic :title="item.label" :value="item.value" />
                </Card>
              </div>

              <Descriptions
                bordered
                class="mt-6"
                :column="{ lg: 3, md: 2, sm: 1, xs: 1 }"
                size="small"
              >
                <DescriptionsItem label="最近平台更新时间">
                  {{ formatAdminTime(catalog.latestPlatformUpdateTime) }}
                </DescriptionsItem>
                <DescriptionsItem label="最近渠道更新时间">
                  {{ formatAdminTime(catalog.latestChannelUpdateTime) }}
                </DescriptionsItem>
                <DescriptionsItem label="统计时间">
                  {{ formatAdminTime(catalog.asOfTime) }}
                </DescriptionsItem>
              </Descriptions>

              <Alert
                class="mt-6"
                description="当前接口仅返回目录存量和更新时间。没有可验证的导入批次、差异预览与审计结果时，不展示导入成功结论，也不提供覆盖现有目录的操作入口。"
                message="目录导入状态说明"
                show-icon
                type="info"
              />
            </template>

            <Empty
              v-else
              :image="simpleEmptyImage"
              description="暂无目录状态数据"
            />
          </section>
        </TabPane>
      </Tabs>
    </Card>
  </Page>
</template>
