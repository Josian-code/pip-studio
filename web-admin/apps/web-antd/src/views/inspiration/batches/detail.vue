<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AdminBatchResultItem } from '#/features/inspiration/api';

import { computed } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  DescriptionsItem,
  Empty,
  Input,
  Pagination,
  Progress,
  Row,
  Select,
  Skeleton,
  Space,
  Statistic,
  Table,
  Tag,
  TypographyText,
} from 'ant-design-vue';
import { ArrowLeft, RefreshCw, RotateCcw, XCircle } from 'lucide-vue-next';

import {
  formatAdminTime,
  formatAdminText,
  formatAdminReason,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminBatchDetailRuntime } from '#/features/inspiration/model/runtime/useAdminBatchDetailRuntime';

const {
  actionLoading,
  active,
  canRetry,
  cancelJob,
  changePage,
  channelKey,
  detail,
  error,
  goBack,
  isRecovery,
  jobId,
  limit,
  load,
  loading,
  offset,
  openChannel,
  reasonCode,
  retryJob,
  rows,
  search,
  status,
  statusColor,
  statusOptions,
  total,
} = useAdminBatchDetailRuntime();

const tableColumns: TableColumnsType<AdminBatchResultItem> = [
  { key: 'channel', title: '渠道', width: 250 },
  { dataIndex: 'status', key: 'status', title: '结果', width: 110 },
  {
    dataIndex: 'reasonCode',
    key: 'reasonCode',
    title: '原因码',
    width: 190,
  },
  { dataIndex: 'message', key: 'message', title: '结果说明' },
  { fixed: 'right', key: 'action', title: '操作', width: 96 },
];

const progress = computed(() => detail.value?.recoveryProgress);
const finished = computed(() => {
  const value = progress.value;
  return value ? value.recovered + value.failed + value.skipped : 0;
});

const currentPage = computed(() =>
  Math.floor(offset.value / Math.max(limit.value, 1)) + 1,
);

function toBatchResult(record: unknown) {
  return record as AdminBatchResultItem;
}

function changePagination(page: number, pageSize: number) {
  if (pageSize !== limit.value) {
    limit.value = pageSize;
    offset.value = 0;
    void load();
    return;
  }
  changePage((page - 1) * pageSize);
}

function showTotal(value: number) {
  return `共 ${formatCount(value)} 条结果`;
}
</script>

<template>
  <Page
    content-class="space-y-4"
    :description="`Job ${jobId} · 任务状态与逐渠道结果分开显示`"
    title="批量治理任务"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回渠道管理
        </Button>
        <Button
          v-if="active"
          danger
          :loading="actionLoading"
          @click="cancelJob"
        >
          <template #icon><XCircle :size="16" /></template>
          取消任务
        </Button>
        <Button
          v-if="canRetry"
          :loading="actionLoading"
          @click="retryJob"
        >
          <template #icon><RotateCcw :size="16" /></template>
          重试失败项
        </Button>
        <Button :loading="loading" @click="load()">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
      </Space>
    </template>

    <Alert v-if="error" :message="error" show-icon type="error">
      <template #action>
        <Button size="small" @click="load()">重新加载</Button>
      </template>
    </Alert>
    <Alert
      v-else-if="detail?.artifactStatus === 'pending'"
      message="任务正在执行，结果会在当前页面自动更新。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="detail?.artifactStatus === 'missing'"
      message="任务已经结束，但没有生成结果清单，请查看任务消息和审计记录。"
      show-icon
      type="warning"
    />

    <Card v-if="loading && !detail">
      <Skeleton active />
    </Card>

    <Card v-else-if="!error && !detail">
      <Empty description="没有找到该批量治理任务">
        <Button type="primary" @click="goBack">返回渠道管理</Button>
      </Empty>
    </Card>

    <template v-else-if="detail">
      <Card v-if="progress" :title="progress.active ? '正在恢复渠道' : '渠道恢复结果'">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <strong>已处理 {{ finished }} / {{ progress.total }} 个渠道</strong>
          <Space wrap>
            <span>已恢复 {{ progress.recovered }}</span>
            <span>失败 {{ progress.failed }}</span>
            <span>跳过或取消 {{ progress.skipped }}</span>
            <span>运行中 {{ progress.running }}</span>
            <span>排队中 {{ progress.queued }}</span>
          </Space>
        </div>
        <Progress
          :percent="progress.total ? Math.floor(100 * finished / progress.total) : 0"
          :status="progress.active ? 'active' : progress.failed ? 'exception' : 'normal'"
        />
      </Card>
      <Row :gutter="[16, 16]">
        <Col :xs="24" :xl="12">
          <Card :title="isRecovery ? '批量提交状态' : '执行状态'">
            <Descriptions bordered :column="1" size="small">
              <DescriptionsItem label="治理动作">
                {{ labelOf(detail.action) }}
              </DescriptionsItem>
              <DescriptionsItem label="Command">
                <Space>
                  <Tag :color="statusColor(detail.commandStatus)">
                    {{ labelOf(detail.commandStatus) }}
                  </Tag>
                  <span v-if="detail.commandId">#{{ detail.commandId }}</span>
                </Space>
              </DescriptionsItem>
              <DescriptionsItem label="Job">
                <Tag :color="statusColor(detail.jobStatus)">
                  {{ labelOf(detail.jobStatus) }}
                </Tag>
              </DescriptionsItem>
              <DescriptionsItem label="结果清单">
                <Tag :color="statusColor(detail.artifactStatus)">
                  {{ labelOf(detail.artifactStatus) }}
                </Tag>
              </DescriptionsItem>
              <DescriptionsItem label="任务消息">
                {{ formatAdminText(detail.jobMessage, '未记录') }}
              </DescriptionsItem>
              <DescriptionsItem label="结果时间">
                {{ formatAdminTime(detail.artifactTime) }}
              </DescriptionsItem>
            </Descriptions>
          </Card>
        </Col>

        <Col :xs="24" :xl="12">
          <Card :title="isRecovery ? '任务提交统计' : '结果统计'">
            <Row :gutter="[12, 12]">
              <Col :sm="8" :xs="12">
                <Statistic title="总数" :value="formatCount(detail.total)" />
              </Col>
              <Col :sm="8" :xs="12">
                <Statistic
                  :title="isRecovery ? '已提交' : '成功'"
                  :value="formatCount(detail.succeeded)"
                />
              </Col>
              <Col :sm="8" :xs="12">
                <Statistic title="失败" :value="formatCount(detail.failed)" />
              </Col>
              <Col :sm="8" :xs="12">
                <Statistic
                  title="跳过"
                  :value="formatCount(detail.skipped)"
                />
              </Col>
              <Col :sm="8" :xs="12">
                <Statistic
                  title="冲突"
                  :value="formatCount(detail.conflicted)"
                />
              </Col>
              <Col :sm="8" :xs="12">
                <Statistic
                  title="取消"
                  :value="formatCount(detail.cancelled)"
                />
              </Col>
            </Row>
          </Card>
        </Col>
      </Row>

      <Card title="逐渠道结果">
        <Space class="w-full" direction="vertical" :size="16">
          <Row :gutter="[12, 12]">
            <Col :lg="5" :md="8" :sm="12" :xs="24">
              <Select
                v-model:value="status"
                class="w-full"
                :options="statusOptions"
              />
            </Col>
            <Col :lg="6" :md="8" :sm="12" :xs="24">
              <Input
                v-model:value="reasonCode"
                allow-clear
                placeholder="原因码"
                @press-enter="search"
              />
            </Col>
            <Col :lg="8" :md="8" :sm="16" :xs="24">
              <Input
                v-model:value="channelKey"
                allow-clear
                placeholder="渠道名称或 Channel Key"
                @press-enter="search"
              />
            </Col>
            <Col :lg="5" :sm="8" :xs="24">
              <Button type="primary" @click="search">查询</Button>
            </Col>
          </Row>

          <Table
            :columns="tableColumns"
            :data-source="rows"
            :loading="loading"
            :pagination="false"
            row-key="channelId"
            :scroll="{ x: 980 }"
          >
            <template #emptyText>当前筛选没有结果</template>
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'channel'">
                <div>
                  <strong>
                    {{
                      record.channelKey ||
                      `渠道 ${record.channelId || '未记录'}`
                    }}
                  </strong>
                  <div class="text-xs text-muted-foreground">
                    ID {{ record.channelId || '未记录' }}
                  </div>
                </div>
              </template>
              <template v-else-if="column.key === 'status'">
                <Tag :color="statusColor(record.status)">
                  {{ isRecovery && record.status === 'succeeded' ? '已提交' : labelOf(record.status) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'reasonCode'">
                <TypographyText code>
                  {{ formatAdminText(record.reasonCode, '-') }}
                </TypographyText>
              </template>
              <template v-else-if="column.key === 'message'">
                <Tag v-if="record.recoveryStatus" :color="statusColor(record.recoveryStatus)">
                  {{ record.recoveryStatus === 'completed' ? '已恢复' : labelOf(record.recoveryStatus) }}
                </Tag>
                {{ formatAdminReason(record.message, '-') }}
              </template>
              <template v-else-if="column.key === 'action'">
                <Button
                  v-if="record.channelId"
                  size="small"
                  type="link"
                  @click="openChannel(toBatchResult(record))"
                >
                  渠道详情
                </Button>
                <span v-else>-</span>
              </template>
            </template>
          </Table>

          <div class="flex justify-end">
            <Pagination
              :current="currentPage"
              :page-size="limit"
              :page-size-options="['30', '50', '100']"
              show-size-changer
              :show-total="showTotal"
              :total="total"
              @change="changePagination"
              @show-size-change="changePagination"
            />
          </div>
        </Space>
      </Card>
    </template>
  </Page>
</template>
