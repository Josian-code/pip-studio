<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AdminRunItem } from '#/features/inspiration/api';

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
import { useAdminRunDetailRuntime } from '#/features/inspiration/model/runtime/useAdminRunDetailRuntime';

const {
  changePage,
  error,
  evidence,
  goBack,
  limit,
  load,
  loading,
  observations,
  offset,
  openHotspot,
  recordId,
  run,
  statusColor,
  total,
} = useAdminRunDetailRuntime();

const tableColumns: TableColumnsType<AdminRunItem> = [
  { dataIndex: 'itemTitle', key: 'itemTitle', title: '条目', width: 320 },
  {
    dataIndex: 'capturedTime',
    key: 'capturedTime',
    title: '采集时间',
    width: 168,
  },
  { dataIndex: 'hitInRecord', key: 'hitInRecord', title: '本批次', width: 90 },
  { dataIndex: 'rankNo', key: 'rankNo', title: '原始排名', width: 100 },
  {
    dataIndex: 'heatRankNo',
    key: 'heatRankNo',
    title: '热度排名',
    width: 100,
  },
  { dataIndex: 'heatScore', key: 'heatScore', title: '热度分', width: 90 },
  {
    dataIndex: 'observationStatus',
    key: 'observationStatus',
    title: '状态',
    width: 110,
  },
  { fixed: 'right', key: 'action', title: '下钻', width: 82 },
];

const currentPage = computed(() => Math.floor(offset.value / limit) + 1);

function toRunItem(record: unknown) {
  return record as AdminRunItem;
}

function changePagination(page: number) {
  changePage((page - 1) * limit);
}

function showTotal(value: number) {
  return `共 ${formatCount(value)} 条观测`;
}

watch(
  recordId,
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
    :description="`${run?.channelName || run?.channelKey || `记录 ${recordId}`} · 只读运行事实和批次观测`"
    title="采集记录详情"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回来源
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

    <Card v-if="loading && !run">
      <Skeleton active />
    </Card>

    <Card v-else-if="!error && !run">
      <Empty description="没有找到该采集记录">
        <Button type="primary" @click="goBack">返回来源</Button>
      </Empty>
    </Card>

    <template v-else-if="run">
      <Row :gutter="[16, 16]">
        <Col :xs="24" :xl="12">
          <Card title="运行摘要">
            <Descriptions bordered :column="1" size="small">
              <DescriptionsItem label="渠道">
                {{ run.channelName || run.channelKey || '-' }}
              </DescriptionsItem>
              <DescriptionsItem label="平台">
                {{ run.platformName || run.platformKey || '未归属平台' }}
              </DescriptionsItem>
              <DescriptionsItem label="触发方式">
                {{ labelOf(run.triggerType) }}
              </DescriptionsItem>
              <DescriptionsItem label="采集模式">
                {{ labelOf(run.collectMode) }}
              </DescriptionsItem>
              <DescriptionsItem label="结果">
                <Tag :color="statusColor(run.status)">
                  {{ labelOf(run.status) }}
                </Tag>
              </DescriptionsItem>
              <DescriptionsItem label="权威快照">
                {{ run.snapshotAuthoritative ? '是' : '否' }}
              </DescriptionsItem>
            </Descriptions>
          </Card>
        </Col>

        <Col :xs="24" :xl="12">
          <Card title="数量与质量">
            <Row :gutter="[12, 12]">
              <Col :sm="12" :xs="24">
                <Statistic
                  title="抓取 / 有效"
                  :value="`${formatCount(run.fetchedCount)} / ${formatCount(run.validCount)}`"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="新增 / 更新"
                  :value="`${formatCount(run.insertedCount)} / ${formatCount(run.updatedCount)}`"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="归一化 / 观测"
                  :value="`${formatCount(run.normalizedCount)} / ${formatCount(run.observationCount)}`"
                />
              </Col>
              <Col :sm="12" :xs="24">
                <Statistic
                  title="质量"
                  :value="`${run.qualityScore ?? '未知'} · ${labelOf(run.qualityLevel)}`"
                />
              </Col>
            </Row>
            <Descriptions bordered :column="1" size="small">
              <DescriptionsItem label="开始 / 完成">
                {{ formatAdminTime(run.startedTime) }} /
                {{ formatAdminTime(run.finishedTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="耗时">
                {{
                  run.latencyMillis == null
                    ? '未知'
                    : `${formatCount(run.latencyMillis)} ms`
                }}
              </DescriptionsItem>
              <DescriptionsItem label="失败 / 跳过 / 未变">
                {{ formatCount(run.failedCount) }} /
                {{ formatCount(run.skippedCount) }} /
                {{ formatCount(run.unchangedCount) }}
              </DescriptionsItem>
            </Descriptions>
          </Card>
        </Col>
      </Row>

      <Card title="失败证据">
        <Space class="w-full" direction="vertical" :size="16">
          <Alert
            v-if="run.errorCode || run.errorMessage || run.diagnosticSummary"
            :description="
              run.errorMessage ||
              run.diagnosticSummary ||
              run.statusReason ||
              '未返回诊断摘要'
            "
            :message="run.errorCode || labelOf(run.status)"
            show-icon
            type="warning"
          />
          <Descriptions bordered :column="{ xs: 1, sm: 2 }" size="small">
            <DescriptionsItem label="证据状态">
              <Tag :color="evidence?.available ? 'green' : 'default'">
                {{ evidence?.available ? '可查看' : '不可用' }}
              </Tag>
            </DescriptionsItem>
            <DescriptionsItem label="类型 / 大小">
              {{ evidence?.contentType || '-' }} /
              {{
                evidence?.sizeBytes == null
                  ? '未知'
                  : `${formatCount(evidence.sizeBytes)} bytes`
              }}
            </DescriptionsItem>
            <DescriptionsItem label="保留到">
              {{ formatAdminTime(evidence?.expiresTime) }}
            </DescriptionsItem>
            <DescriptionsItem label="Payload Hash">
              {{ evidence?.payloadHash || '未记录' }}
            </DescriptionsItem>
            <DescriptionsItem label="诊断" :span="2">
              {{
                evidence?.diagnosticSummary ||
                evidence?.unavailableReasonCode ||
                '无'
              }}
            </DescriptionsItem>
          </Descriptions>
        </Space>
      </Card>

      <Card title="本批次观测条目">
        <Space class="w-full" direction="vertical" :size="16">
          <Table
            :columns="tableColumns"
            :data-source="observations"
            :loading="loading"
            :pagination="false"
            row-key="observationId"
            :scroll="{ x: 1160 }"
          >
            <template #emptyText>该采集批次没有观测条目</template>
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'itemTitle'">
                <div>
                  <strong>{{ record.itemTitle || '未命名条目' }}</strong>
                  <div class="text-xs text-muted-foreground">
                    {{ record.observationReason || record.heatSource || '' }}
                  </div>
                </div>
              </template>
              <template v-else-if="column.key === 'capturedTime'">
                {{ formatAdminTime(record.capturedTime) }}
              </template>
              <template v-else-if="column.key === 'hitInRecord'">
                {{ record.hitInRecord ? '命中' : '未命中' }}
              </template>
              <template v-else-if="column.key === 'rankNo'">
                {{ record.rankNo ?? '未记录' }}
              </template>
              <template v-else-if="column.key === 'heatRankNo'">
                {{ record.heatRankNo ?? '未记录' }}
              </template>
              <template v-else-if="column.key === 'heatScore'">
                {{ record.heatScore ?? '未知' }}
              </template>
              <template v-else-if="column.key === 'observationStatus'">
                <Tag
                  :color="
                    record.observationStatus === 'present' ? 'green' : 'orange'
                  "
                >
                  {{ labelOf(record.observationStatus) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <Button
                  v-if="record.hotspotItemId"
                  size="small"
                  type="link"
                  @click="openHotspot(toRunItem(record))"
                >
                  <template #icon><ExternalLink :size="15" /></template>
                  热点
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
