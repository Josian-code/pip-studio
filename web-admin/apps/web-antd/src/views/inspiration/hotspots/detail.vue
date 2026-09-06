<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AdminHotspotSource } from '#/features/inspiration/api';

import { computed, watch } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Descriptions,
  DescriptionsItem,
  Empty,
  Pagination,
  Skeleton,
  Space,
  Statistic,
  Table,
  Tag,
} from 'ant-design-vue';
import { ArrowLeft, ExternalLink, RefreshCw } from 'lucide-vue-next';

import {
  formatAdminTime,
  formatAdminText,
  formatAdminRawHeat,
  formatAdminReason,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminHotspotDetailRuntime } from '#/features/inspiration/model/runtime/useAdminHotspotDetailRuntime';
import ChannelFieldLabel from '../channels/components/channel-field-label.vue';
import HeatTrend from './heat-trend.vue';

const {
  changePage,
  error,
  goBack,
  hotspot,
  hotspotId,
  limit,
  load,
  loading,
  offset,
  openSource,
  sources,
  total,
} = useAdminHotspotDetailRuntime();

const tableColumns: TableColumnsType<AdminHotspotSource> = [
  { dataIndex: 'platformName', key: 'platformName', title: '平台', width: 150 },
  { dataIndex: 'channelName', key: 'channelName', title: '渠道', width: 190 },
  { dataIndex: 'title', key: 'title', title: '来源条目', width: 320 },
  {
    dataIndex: 'currentRankNo',
    key: 'currentRankNo',
    title: '原始排名',
    width: 100,
  },
  {
    dataIndex: 'currentRawHeatText',
    key: 'currentRawHeatText',
    title: '原始热度',
    width: 130,
  },
  { dataIndex: 'heatScore', key: 'heatScore', title: '热度分', width: 90 },
  {
    dataIndex: 'lastSeenTime',
    key: 'lastSeenTime',
    title: '最近看到',
    width: 168,
  },
  { fixed: 'right', key: 'sourceUrl', title: '原文', width: 82 },
];

const currentPage = computed(() => Math.floor(offset.value / limit) + 1);

function toHotspotSource(record: unknown) {
  return record as AdminHotspotSource;
}

function trendColor(value: unknown) {
  if (value === 'rising' || value === 'burst') return 'red';
  if (value === 'stable') return 'blue';
  if (value === 'falling') return 'orange';
  return 'default';
}

function changePagination(page: number) {
  changePage((page - 1) * limit);
}

function showTotal(value: number) {
  return `共 ${formatCount(value)} 个来源`;
}

watch(
  hotspotId,
  () => {
    offset.value = 0;
    void load();
  },
  { immediate: true },
);
</script>

<template>
  <Page
    content-class="min-w-0"
    header-class="flex-col items-stretch gap-3 sm:flex-row sm:items-start [&>div:first-child]:min-w-0"
  >
    <template #title>
      <h1 class="m-0 text-lg font-semibold [overflow-wrap:anywhere]">
        {{ hotspot?.title || '热点详情' }}
      </h1>
    </template>
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回
        </Button>
        <Button :loading="loading" @click="load">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
      </Space>
    </template>

    <div
      class="hotspot-detail flex min-w-0 flex-col gap-4 [overflow-wrap:anywhere]"
    >
      <Alert v-if="error" :message="error" show-icon type="error">
        <template #action>
          <Button size="small" @click="load">重新加载</Button>
        </template>
      </Alert>

      <section v-if="loading && !hotspot" class="bg-background p-4 sm:p-6">
        <Skeleton active />
      </section>

      <section v-else-if="!error && !hotspot" class="bg-background p-4 sm:p-6">
        <Empty description="没有找到该热点">
          <Button type="primary" @click="goBack">返回运行总览</Button>
        </Empty>
      </section>

      <template v-else-if="hotspot">
        <section aria-label="热点概况" class="min-w-0 bg-background p-4 sm:p-6">
          <div class="mb-4 flex flex-wrap items-center gap-3">
            <h2 class="m-0 text-base font-semibold">热点概况</h2>
            <Tag :color="trendColor(hotspot.trendStatus)">{{
              labelOf(hotspot.trendStatus, '暂无趋势')
            }}</Tag>
            <span class="text-sm text-muted-foreground">{{
              hotspot.displayStatus === 'active'
                ? '展示中'
                : labelOf(hotspot.displayStatus, '展示状态未提供')
            }}</span>
          </div>
          <p
            v-if="hotspot.summary"
            class="mb-6 whitespace-pre-wrap text-sm leading-7"
          >
            {{ hotspot.summary }}
          </p>
          <p
            v-if="hotspot.displayStatus === 'suppressed'"
            class="mb-4 text-sm text-amber-700"
          >
            {{
              formatAdminReason(hotspot.suppressionReason, '暂未提供具体原因')
            }}
          </p>
          <div class="grid min-w-0 grid-cols-2 gap-6 xl:grid-cols-3">
            <div class="min-w-0">
              <Statistic :value="formatCount(hotspot.heatScore)">
                <template #title
                  ><ChannelFieldLabel
                    label="全局热度"
                    help="综合各来源计算的热度，范围为 0 到 100，不是阅读量或订阅量。"
                /></template>
              </Statistic>
            </div>
            <div class="min-w-0">
              <Statistic
                title="热度变化"
                :value="formatCount(hotspot.heatChange)"
              />
            </div>
            <div class="col-span-2 min-w-0 xl:col-span-1">
              <Statistic :value="formatCount(hotspot.channelCoverageCount)">
                <template #title>
                  <ChannelFieldLabel
                    label="来源覆盖"
                    help="同一热点被多少个渠道收录，以及这些渠道分布在多少个平台；同一平台可以有多个渠道。"
                  />
                </template>
                <template #formatter>
                  <span class="inline-flex flex-wrap items-baseline gap-x-4 gap-y-1">
                    <span>{{ formatCount(hotspot.channelCoverageCount) }} <span class="text-sm">个渠道</span></span>
                    <span>{{ formatCount(hotspot.platformCoverageCount) }} <span class="text-sm">个平台</span></span>
                  </span>
                </template>
              </Statistic>
            </div>
          </div>
          <dl
            class="mb-0 mt-6 grid grid-cols-1 gap-4 border-t pt-4 text-sm sm:grid-cols-2 xl:grid-cols-4"
          >
            <div>
              <dt class="mb-1 text-muted-foreground">首次采集</dt>
              <dd class="m-0">{{ formatAdminTime(hotspot.firstSeenTime) }}</dd>
            </div>
            <div>
              <dt class="mb-1 text-muted-foreground">最近采集</dt>
              <dd class="m-0">{{ formatAdminTime(hotspot.lastSeenTime) }}</dd>
            </div>
            <div>
              <dt class="mb-1 text-muted-foreground">热度更新时间</dt>
              <dd class="m-0">{{ formatAdminTime(hotspot.heatScoreTime) }}</dd>
            </div>
            <div>
              <dt class="mb-1 text-muted-foreground">来源条目数</dt>
              <dd class="m-0">{{ formatCount(hotspot.sourceCount) }}</dd>
            </div>
          </dl>
        </section>

        <HeatTrend :hotspot-id="hotspot.hotspotId" />

        <section aria-label="来源分布" class="min-w-0 bg-background p-4 sm:p-6">
          <h2 class="mb-4 text-base font-semibold">来源分布</h2>
          <Table
            :columns="tableColumns"
            :data-source="sources"
            :loading="loading"
            :pagination="false"
            row-key="itemId"
            :scroll="{ x: 1230 }"
            table-layout="fixed"
          >
            <template #emptyText>该热点没有来源条目</template>
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'platformName'">
                {{ formatAdminText(record.platformName, '未归属平台') }}
              </template>
              <template v-else-if="column.key === 'channelName'">
                {{ formatAdminText(record.channelName, '未提供渠道名称') }}
              </template>
              <template v-else-if="column.key === 'title'">
                <strong>{{ record.title || '未命名条目' }}</strong>
              </template>
              <template v-else-if="column.key === 'currentRankNo'">
                {{ formatAdminText(record.currentRankNo) }}
              </template>
              <template v-else-if="column.key === 'currentRawHeatText'">
                {{
                  formatAdminRawHeat(record.currentRawHeatText, record.currentRawHeatValue)
                }}
              </template>
              <template v-else-if="column.key === 'heatScore'">
                {{ formatCount(record.heatScore) }}
              </template>
              <template v-else-if="column.key === 'lastSeenTime'">
                {{ formatAdminTime(record.lastSeenTime) }}
              </template>
              <template v-else-if="column.key === 'sourceUrl'">
                <Button
                  v-if="formatAdminText(record.sourceUrl, '')"
                  size="small"
                  type="link"
                  @click="openSource(toHotspotSource(record))"
                >
                  <template #icon><ExternalLink :size="15" /></template>
                  查看
                </Button>
                <span v-else>-</span>
              </template>
            </template>
          </Table>
          <div class="mt-4 flex flex-wrap justify-end">
            <Pagination
              :current="currentPage"
              :page-size="limit"
              :show-total="showTotal"
              :total="total"
              @change="changePagination"
            />
          </div>
        </section>
        <details class="min-w-0 bg-background p-4 sm:p-6">
          <summary class="cursor-pointer text-sm font-medium">归并记录</summary>
          <Descriptions class="mt-4" :column="1" size="small">
            <DescriptionsItem label="热点标识">{{
              formatAdminText(hotspot.hotspotKey)
            }}</DescriptionsItem>
            <DescriptionsItem label="归并依据">{{
              formatAdminText(hotspot.mergeEvidenceSummary)
            }}</DescriptionsItem>
            <DescriptionsItem label="数据读取时间">{{
              formatAdminTime(hotspot.asOfTime)
            }}</DescriptionsItem>
          </Descriptions>
        </details>
      </template>
    </div>
  </Page>
</template>
