<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AdminChannelCreatePayload,
  AdminChannelItem,
  AdminChannelUpdatePayload,
  AdminRun,
} from '#/features/inspiration/api';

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
  message,
  Modal,
  Pagination,
  Row,
  Skeleton,
  Space,
  Statistic,
  Table,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';
import {
  ArrowLeft,
  ExternalLink,
  Pencil,
  Play,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  XCircle,
} from 'lucide-vue-next';

import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminChannelDetailRuntime } from '#/features/inspiration/model/runtime/useAdminChannelDetailRuntime';

import ChangePreviewModal from './components/change-preview-modal.vue';
import ChannelEditor from './components/channel-editor.vue';

const {
  cancelPreview,
  cancelTask,
  canCollect,
  canRecover,
  canValidate,
  capability,
  changeItemPage,
  channel,
  channelId,
  confirmPreview,
  confirmTask,
  editorError,
  editorLoading,
  editorOpen,
  error,
  itemLimit,
  itemOffset,
  items,
  itemTotal,
  load,
  loading,
  openEdit,
  openItem,
  openLatestRun,
  openRun,
  openTask,
  pendingPayload,
  preview,
  previewError,
  previewLoading,
  previewOpen,
  retryTask,
  route,
  router,
  runs,
  submitChannel,
  subscription,
  taskAction,
  taskActionLoading,
  taskActive,
  taskCanRetry,
  taskDetail,
  taskError,
  taskJobId,
  taskLabel,
  taskLoading,
  taskNotice,
  taskOpen,
  taskOutput,
  taskStatusColor,
} = useAdminChannelDetailRuntime();

const channelItemColumns: TableColumnsType<AdminChannelItem> = [
  { dataIndex: 'title', key: 'title', title: '内容', width: 320 },
  {
    dataIndex: 'publishedTime',
    key: 'publishedTime',
    title: '发布时间',
    width: 168,
  },
  {
    dataIndex: 'currentRankNo',
    key: 'currentRankNo',
    title: '原始排名',
    width: 100,
  },
  { dataIndex: 'heatScore', key: 'heatScore', title: '热度分', width: 90 },
  {
    dataIndex: 'presenceStatus',
    key: 'presenceStatus',
    title: '存在状态',
    width: 110,
  },
  {
    dataIndex: 'lastSeenTime',
    key: 'lastSeenTime',
    title: '最近看到',
    width: 168,
  },
];

const runColumns: TableColumnsType<AdminRun> = [
  {
    dataIndex: 'startedTime',
    key: 'startedTime',
    title: '开始时间',
    width: 168,
  },
  { dataIndex: 'status', key: 'status', title: '结果', width: 108 },
  { dataIndex: 'fetchedCount', key: 'fetchedCount', title: '抓取', width: 80 },
  {
    dataIndex: 'normalizedCount',
    key: 'normalizedCount',
    title: '有效',
    width: 80,
  },
  { dataIndex: 'errorCode', key: 'errorCode', title: '错误' },
  { fixed: 'right', key: 'action', title: '操作', width: 82 },
];

const currentItemPage = computed(() =>
  Math.floor(itemOffset.value / itemLimit) + 1,
);

const taskDescription = computed(() => {
  if (taskAction.value === 'validate') {
    return '验证来源访问和解析能力，不写入当前渠道事实。';
  }
  if (taskAction.value === 'recover') {
    return '仅对人工介入渠道恢复采集，不会解除配置缺失或合规阻断。';
  }
  return '创建一个渠道级异步采集任务；页面关闭不会中断任务。';
});

function toChannelItem(record: unknown) {
  return record as AdminChannelItem;
}

function toRun(record: unknown) {
  return record as AdminRun;
}

function lifecycleColor(value: unknown) {
  if (value === 'active') return 'green';
  if (value === 'disabled' || value === 'blocked') return 'red';
  if (value === 'candidate') return 'blue';
  return 'orange';
}

function presenceColor(value: unknown) {
  return value === 'present' ? 'green' : 'orange';
}

function runStatusColor(value: unknown) {
  if (value === 'succeeded' || value === 'partial_failed') return 'green';
  if (value === 'failed' || value === 'timeout') return 'red';
  return 'orange';
}

function goBack() {
  void router.push({
    path: '/admin/inspiration/news/channels',
    query: route.query,
  });
}

function changeItemPagination(page: number) {
  changeItemPage((page - 1) * itemLimit);
}

function showItemTotal(value: number) {
  return `共 ${formatCount(value)} 条内容`;
}

function changeEditorOpen(open: boolean) {
  if (!editorLoading.value) editorOpen.value = open;
}

function changePreviewOpen(open: boolean) {
  if (open) {
    previewOpen.value = true;
    return;
  }
  cancelPreview();
}

function openFrontendTask() {
  if (!taskJobId.value) return;
  const frontendBase = import.meta.env.BASE_URL.replace(/admin\/?$/, '');
  window.location.assign(
    `${frontendBase}#/tasks/detail?jobId=${encodeURIComponent(String(taskJobId.value))}`,
  );
}

async function handleChannelSubmit(
  payload: AdminChannelCreatePayload | AdminChannelUpdatePayload,
) {
  await submitChannel(payload);
}

async function handleConfirmPreview() {
  await confirmPreview();
  if (previewError.value) return;
  previewOpen.value = false;
  preview.value = null;
  pendingPayload.value = null;
  message.success('渠道已更新');
}

async function handleConfirmTask() {
  await confirmTask();
  if (!taskError.value) message.success('后台任务已受理');
}

async function handleCancelTask() {
  await cancelTask();
  if (!taskError.value) message.success('取消请求已提交');
}

async function handleRetryTask() {
  await retryTask();
  if (!taskError.value) message.success('重试任务已提交');
}
</script>

<template>
  <Page
    content-class="space-y-4"
    :description="`${channel?.platformName || '未归属平台'} · ${channel?.channelKey || channelId}`"
    :title="channel?.channelName || `渠道 ${channelId}`"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回渠道管理
        </Button>
        <Button
          type="primary"
          :disabled="!canCollect()"
          @click="openTask('collect')"
        >
          <template #icon><Play :size="16" /></template>
          立即采集
        </Button>
        <Button :disabled="!canValidate()" @click="openTask('validate')">
          <template #icon><ShieldCheck :size="16" /></template>
          联网验证
        </Button>
        <Button :disabled="!canRecover()" @click="openTask('recover')">
          <template #icon><RotateCcw :size="16" /></template>
          恢复采集
        </Button>
        <Button :disabled="!channel" @click="openEdit">
          <template #icon><Pencil :size="16" /></template>
          编辑渠道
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
    <Alert v-if="taskError" :message="taskError" show-icon type="error" />
    <Alert
      v-if="taskNotice && !taskDetail"
      :message="taskNotice"
      show-icon
      type="info"
    />

    <Card v-if="taskDetail" title="最近后台任务">
      <template #extra>
        <Tag :color="taskStatusColor(taskDetail.status)">
          {{ labelOf(taskDetail.status) }}
        </Tag>
      </template>
      <Space class="w-full" direction="vertical" :size="16">
        <Alert
          :description="taskDetail.message || taskNotice || '任务状态已更新'"
          :message="`${taskLabel(taskAction)} · Job ${taskJobId || '未知'}`"
          type="info"
        />
        <Descriptions bordered :column="{ xs: 1, sm: 2, xl: 4 }" size="small">
          <DescriptionsItem label="开始时间">
            {{ formatAdminTime(taskDetail.startedAt) }}
          </DescriptionsItem>
          <DescriptionsItem label="结束时间">
            {{ formatAdminTime(taskDetail.finishedAt) }}
          </DescriptionsItem>
          <DescriptionsItem
            :label="taskOutput.validationStatus ? '验证结果' : '采集结果'"
          >
            <template v-if="taskOutput.validationStatus">
              {{ labelOf(taskOutput.validationStatus) }} ·
              {{ formatCount(taskOutput.itemCount) }} 条
            </template>
            <template v-else>
              有效 {{ formatCount(taskOutput.refreshedCount) }} · 失败
              {{ formatCount(taskOutput.failedCount) }}
            </template>
          </DescriptionsItem>
          <DescriptionsItem label="结果码">
            {{
              taskOutput.errorCode ||
              taskOutput.validationStatus ||
              taskDetail.status ||
              '未记录'
            }}
          </DescriptionsItem>
        </Descriptions>
        <Space wrap>
          <Button @click="openFrontendTask">
            <template #icon><ExternalLink :size="16" /></template>
            任务详情
          </Button>
          <Button
            v-if="runs.some((run) => run.recordId)"
            @click="openLatestRun"
          >
            <template #icon><ExternalLink :size="16" /></template>
            采集记录 / 失败证据
          </Button>
          <Button
            v-if="taskActive"
            danger
            :loading="taskActionLoading"
            @click="handleCancelTask"
          >
            <template #icon><XCircle :size="16" /></template>
            取消任务
          </Button>
          <Button
            v-if="taskCanRetry"
            :loading="taskActionLoading"
            @click="handleRetryTask"
          >
            <template #icon><RotateCcw :size="16" /></template>
            重试任务
          </Button>
        </Space>
      </Space>
    </Card>

    <Card v-if="loading && !channel">
      <Skeleton active />
    </Card>

    <Card v-else-if="!error && !channel">
      <Empty description="没有找到该渠道">
        <Button type="primary" @click="goBack">返回渠道管理</Button>
      </Empty>
    </Card>

    <Card v-else-if="channel">
      <Tabs default-active-key="overview">
        <TabPane key="overview" tab="概览">
          <Space class="w-full" direction="vertical" :size="16">
            <Row :gutter="[16, 16]">
              <Col :xs="24" :xl="14">
                <Card size="small" title="渠道能力与状态">
                  <Descriptions
                    bordered
                    :column="{ xs: 1, sm: 2 }"
                    size="small"
                  >
                    <DescriptionsItem label="能力">
                      <Tag color="blue">{{ capability() }}</Tag>
                    </DescriptionsItem>
                    <DescriptionsItem label="入口类型">
                      {{ labelOf(channel.entryType) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="来源 / 采集">
                      {{ labelOf(channel.sourceKind) }} /
                      {{ labelOf(channel.collectMode) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="生命周期">
                      <Tag :color="lifecycleColor(channel.lifecycleStatus)">
                        {{ labelOf(channel.lifecycleStatus) }}
                      </Tag>
                    </DescriptionsItem>
                    <DescriptionsItem label="配置状态">
                      {{ labelOf(channel.configStatus) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="合规状态">
                      {{ labelOf(channel.complianceStatus) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="采集判定">
                      <Tag :color="channel.collectable ? 'green' : 'orange'">
                        {{ channel.collectable ? '可执行' : '已阻断' }}
                      </Tag>
                    </DescriptionsItem>
                    <DescriptionsItem label="阻断原因">
                      {{ channel.collectBlockReasonCode || 'none' }}
                    </DescriptionsItem>
                    <DescriptionsItem label="最近成功">
                      {{ formatAdminTime(channel.lastSuccessTime) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="下次采集">
                      {{ formatAdminTime(channel.nextCollectTime) }}
                    </DescriptionsItem>
                  </Descriptions>
                </Card>
              </Col>

              <Col :xs="24" :xl="10">
                <Card size="small" title="订阅与 WebSub">
                  <Row :gutter="[12, 12]">
                    <Col :sm="12" :xs="24">
                      <Statistic
                        title="有效订阅"
                        :value="formatCount(subscription?.subscriptionCount)"
                      />
                    </Col>
                    <Col :sm="12" :xs="24">
                      <Statistic
                        title="工作区数"
                        :value="formatCount(subscription?.workspaceCount)"
                      />
                    </Col>
                  </Row>
                  <Descriptions bordered :column="1" size="small">
                    <DescriptionsItem label="灵感类型">
                      {{
                        Object.entries(
                          subscription?.inspirationTypeCounts || {},
                        )
                          .map(
                            ([key, value]) => `${labelOf(key)} ${value}`,
                          )
                          .join(' · ') || '暂无统计'
                      }}
                    </DescriptionsItem>
                    <DescriptionsItem label="WebSub">
                      {{ labelOf(subscription?.webSubStatus) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="验证状态">
                      {{ labelOf(subscription?.webSubVerificationStatus) }}
                    </DescriptionsItem>
                    <DescriptionsItem label="统计时间">
                      {{ formatAdminTime(subscription?.asOfTime) }}
                    </DescriptionsItem>
                  </Descriptions>
                </Card>
              </Col>
            </Row>
          </Space>
        </TabPane>

        <TabPane key="items" tab="渠道内容">
          <Space class="w-full" direction="vertical" :size="16">
            <Table
              :columns="channelItemColumns"
              :data-source="items"
              :loading="loading"
              :pagination="false"
              row-key="itemId"
              :scroll="{ x: 1050 }"
            >
              <template #emptyText>该渠道暂无内容事实</template>
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'title'">
                  <Button
                    class="h-auto p-0 text-left"
                    type="link"
                    @click="openItem(toChannelItem(record))"
                  >
                    <div>
                      <div>{{ record.title }}</div>
                      <div class="text-xs text-muted-foreground">
                        {{ record.author || record.contentFormat || '' }}
                      </div>
                    </div>
                  </Button>
                </template>
                <template v-else-if="column.key === 'publishedTime'">
                  {{ formatAdminTime(record.publishedTime) }}
                </template>
                <template v-else-if="column.key === 'currentRankNo'">
                  {{ record.currentRankNo ?? '未记录' }}
                </template>
                <template v-else-if="column.key === 'heatScore'">
                  {{ record.heatScore ?? '未知' }}
                </template>
                <template v-else-if="column.key === 'presenceStatus'">
                  <Tag :color="presenceColor(record.presenceStatus)">
                    {{ labelOf(record.presenceStatus) }}
                  </Tag>
                </template>
                <template v-else-if="column.key === 'lastSeenTime'">
                  {{ formatAdminTime(record.lastSeenTime) }}
                </template>
              </template>
            </Table>
            <div class="flex justify-end">
              <Pagination
                :current="currentItemPage"
                :page-size="itemLimit"
                :show-total="showItemTotal"
                :total="itemTotal"
                @change="changeItemPagination"
              />
            </div>
          </Space>
        </TabPane>

        <TabPane key="runs" tab="采集记录">
          <Table
            :columns="runColumns"
            :data-source="runs"
            :loading="loading"
            :pagination="false"
            row-key="recordId"
            :scroll="{ x: 820 }"
          >
            <template #emptyText>暂无采集记录</template>
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'startedTime'">
                {{ formatAdminTime(record.startedTime) }}
              </template>
              <template v-else-if="column.key === 'status'">
                <Tag :color="runStatusColor(record.status)">
                  {{ labelOf(record.status) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'fetchedCount'">
                {{ formatCount(record.fetchedCount) }}
              </template>
              <template v-else-if="column.key === 'normalizedCount'">
                {{ formatCount(record.normalizedCount) }}
              </template>
              <template v-else-if="column.key === 'errorCode'">
                {{ record.errorCode || record.statusReason || '-' }}
              </template>
              <template v-else-if="column.key === 'action'">
                <Button
                  size="small"
                  type="link"
                  @click="openRun(toRun(record))"
                >
                  查看
                </Button>
              </template>
            </template>
          </Table>
        </TabPane>
      </Tabs>
    </Card>

    <ChannelEditor
      :channel="channel"
      :error="editorError"
      :loading="editorLoading"
      :open="editorOpen"
      @submit="handleChannelSubmit"
      @update:open="changeEditorOpen"
    />
    <ChangePreviewModal
      :confirm-loading="previewLoading"
      :error="previewError"
      :open="previewOpen"
      :preview="preview"
      title="确认渠道变更"
      @cancel="cancelPreview"
      @confirm="handleConfirmPreview"
      @update:open="changePreviewOpen"
    />
    <Modal
      v-model:open="taskOpen"
      :confirm-loading="taskLoading"
      :mask-closable="false"
      ok-text="提交任务"
      :title="`确认${taskLabel(taskAction)}`"
      @ok="handleConfirmTask"
    >
      <Alert
        :description="taskDescription"
        :message="`${taskLabel(taskAction)}：${channel?.channelName || channelId}`"
        show-icon
        type="info"
      />
    </Modal>
  </Page>
</template>
