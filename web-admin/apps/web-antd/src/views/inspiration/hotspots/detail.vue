<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AdminHotspotSource } from '#/features/inspiration/api';

import { computed, watch } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  DescriptionsItem,
  Empty,
  Pagination,
  Row,
  Skeleton,
  Space,
  Statistic,
  Table,
  Tag,
} from 'ant-design-vue';
import { ArrowLeft, ExternalLink, RefreshCw } from 'lucide-vue-next';

import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminHotspotDetailRuntime } from '#/features/inspiration/model/runtime/useAdminHotspotDetailRuntime';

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
  if (value === 'rising') return 'red';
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
    content-class="space-y-4"
    description="归一化热点事实 · 来源分布和合并证据只读查看"
    :title="hotspot?.title || `热点 ${hotspotId}`"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回运行总览
        </Button>
        <Button :loading="loading" @click="load">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
      </Space>
    </template>

    <Alert v-if="error" :message="error" show-icon type="error">
      <template #action>
        <Button size="small" @click="load">重新加载</Button>
      </template>
    </Alert>

    <Card v-if="loading && !hotspot">
      <Skeleton active />
    </Card>

    <Card v-else-if="!error && !hotspot">
      <Empty description="没有找到该热点">
        <Button type="primary" @click="goBack">返回运行总览</Button>
      </Empty>
    </Card>

    <template v-else-if="hotspot">
      <Row :gutter="[16, 16]">
        <Col :xs="24" :xl="14">
          <Card title="热点事实">
            <Descriptions
              bordered
              :column="{ xs: 1, sm: 2 }"
              size="small"
            >
              <DescriptionsItem label="热点 Key">
                {{ hotspot.hotspotKey || '-' }}
              </DescriptionsItem>
              <DescriptionsItem label="趋势">
                <Tag :color="trendColor(hotspot.trendStatus)">
                  {{ labelOf(hotspot.trendStatus) }}
                </Tag>
              </DescriptionsItem>
              <DescriptionsItem label="摘要" :span="2">
                {{ hotspot.summary || '未记录' }}
              </DescriptionsItem>
              <DescriptionsItem label="首次看到">
                {{ formatAdminTime(hotspot.firstSeenTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="最近看到">
                {{ formatAdminTime(hotspot.lastSeenTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="展示状态">
                {{ labelOf(hotspot.displayStatus) }}
              </DescriptionsItem>
              <DescriptionsItem label="数据时间">
                {{ formatAdminTime(hotspot.asOfTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="合并证据" :span="2">
                {{
                  hotspot.mergeEvidenceSummary ||
                  hotspot.suppressionReason ||
                  '未记录'
                }}
              </DescriptionsItem>
            </Descriptions>
          </Card>
        </Col>

        <Col :xs="24" :xl="10">
          <Card title="覆盖与热度">
            <Row :gutter="[12, 12]">
              <Col :sm="12" :xs="24">
                <Statistic
                  title="热度分"
                  :value="hotspot.heatScore ?? '未知'"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="热度变化"
                  :value="hotspot.heatChange ?? '未知'"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="来源数"
                  :value="formatCount(hotspot.sourceCount)"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="渠道覆盖"
                  :value="formatCount(hotspot.channelCoverageCount)"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="平台覆盖"
                  :value="formatCount(hotspot.platformCoverageCount)"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="评分时间"
                  :value="formatAdminTime(hotspot.heatScoreTime)"
                />
              </Col>
            </Row>
          </Card>
        </Col>
      </Row>

      <Card title="来源分布">
        <Space class="w-full" direction="vertical" :size="16">
          <Table
            :columns="tableColumns"
            :data-source="sources"
            :loading="loading"
            :pagination="false"
            row-key="itemId"
            :scroll="{ x: 1230 }"
          >
            <template #emptyText>该热点没有来源条目</template>
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'platformName'">
                {{
                  record.platformName || record.platformKey || '未归属平台'
                }}
              </template>
              <template v-else-if="column.key === 'channelName'">
                {{ record.channelName || record.channelKey || '未知渠道' }}
              </template>
              <template v-else-if="column.key === 'title'">
                <strong>{{ record.title || '未命名条目' }}</strong>
              </template>
              <template v-else-if="column.key === 'currentRankNo'">
                {{ record.currentRankNo ?? '未记录' }}
              </template>
              <template v-else-if="column.key === 'currentRawHeatText'">
                {{
                  record.currentRawHeatText ||
                  record.currentRawHeatValue ||
                  '未记录'
                }}
              </template>
              <template v-else-if="column.key === 'heatScore'">
                {{ record.heatScore ?? '未知' }}
              </template>
              <template v-else-if="column.key === 'lastSeenTime'">
                {{ formatAdminTime(record.lastSeenTime) }}
              </template>
              <template v-else-if="column.key === 'sourceUrl'">
                <Button
                  v-if="record.sourceUrl"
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
          <div class="flex justify-end">
            <Pagination
              :current="currentPage"
              :page-size="limit"
              :show-total="showTotal"
              :total="total"
              @change="changePagination"
            />
          </div>
        </Space>
      </Card>
    </template>
  </Page>
</template>
