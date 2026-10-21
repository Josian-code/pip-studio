<script setup lang="ts">
import type {
  PublishAccountRecord,
  PublishStatistics,
} from '../api/publish-account-admin.api';

import {
  Alert,
  Button,
  Descriptions,
  Empty,
  Modal,
  Pagination,
  Segmented,
  Table,
  Tag,
} from 'ant-design-vue';
import { formatDateTime } from '@vben/utils';
import { RefreshCw } from 'lucide-vue-next';
import { ref, watch } from 'vue';

import {
  ACCOUNT_PUBLISH_ACTION_LABELS,
  ACCOUNT_CREATION_MODE_LABELS,
  ACCOUNT_CREATION_METHOD_LABELS,
  ACCOUNT_PUBLISH_CONTENT_LABELS,
  ACCOUNT_PUBLISH_DELIVERY_LABELS,
  ADMIN_ACCOUNT_PUBLISH_PAGE_SIZE,
  accountPublishDeliveryColor,
} from '../config/publish-account-admin.constant';
import { useAccountPublishAdminRuntime } from '../model/useAccountPublishAdminRuntime';
import PublishAccountStatistics from './PublishAccountStatistics.vue';

const props = defineProps<{
  workspaceId: string;
  accountId: string;
  statistics: PublishStatistics | null;
}>();
const runtime = useAccountPublishAdminRuntime(() => ({
  workspaceId: props.workspaceId,
  accountId: props.accountId,
}));
const { mode, page, total, records, loading, error } = runtime;
const selectedRecord = ref<PublishAccountRecord | null>(null);
watch(
  records,
  () => {
    selectedRecord.value = null;
  },
  { flush: 'sync' },
);
const modes = [
  { label: '发布作品', value: 'records' },
  { label: '投递历史', value: 'attempts' },
];
const columns = [
  { title: '作品', key: 'work', width: 220 },
  { title: '创作类型', key: 'creation', width: 150 },
  { title: '内容类型', key: 'contentType', width: 110 },
  { title: '交付动作', key: 'actionType', width: 110 },
  { title: '交付结果', key: 'deliveryStatus', width: 150 },
  {
    title: '记录时间',
    dataIndex: 'createdTime',
    key: 'createdTime',
    width: 180,
  },
  { title: '操作', key: 'details', width: 90 },
];
function rowKey(row: PublishAccountRecord) {
  return `${row.workspaceId}:${row.accountId}:${row.publishPackageId}:${row.attemptId || 'unattempted'}`;
}
function deliveryLabel(value: null | string) {
  return value ? ACCOUNT_PUBLISH_DELIVERY_LABELS[value] || value : '未记录';
}
</script>

<template>
  <div class="grid min-w-0 gap-4">
    <PublishAccountStatistics :statistics="statistics" />
    <div class="flex flex-wrap items-center gap-2">
      <Segmented
        v-model:value="mode"
        aria-label="选择发布记录类型"
        :options="modes"
      />
      <Button
        :loading="loading"
        aria-label="刷新发布记录"
        @click="runtime.load(page)"
      >
        <template #icon><RefreshCw :size="16" /></template>
        刷新记录
      </Button>
    </div>
    <p v-if="loading" role="status">
      正在读取{{ mode === 'records' ? '发布作品' : '投递历史' }}…
    </p>
    <template v-if="error">
      <Alert type="error" show-icon :message="error" />
      <Button class="w-fit" @click="runtime.retry()">重新读取</Button>
    </template>
    <Table
      v-else
      :columns="columns"
      :data-source="records"
      :row-key="rowKey"
      :loading="loading"
      :pagination="false"
      :scroll="{ x: 960 }"
    >
      <template #bodyCell="{ column, record }">
        <div v-if="column.key === 'work'" class="grid gap-1 break-words">
          <span class="font-medium">{{ record.title || '未记录标题' }}</span>
        </div>
        <div v-else-if="column.key === 'creation'" class="grid gap-1">
          <span>{{
            ACCOUNT_CREATION_MODE_LABELS[record.creationMode] || '历史记录'
          }}</span>
          <span
            v-if="record.creationMethod"
            class="text-xs text-muted-foreground"
            >{{
              ACCOUNT_CREATION_METHOD_LABELS[record.creationMethod] ||
              record.creationMethod
            }}</span
          >
        </div>
        <Tag v-else-if="column.key === 'contentType'">{{
          ACCOUNT_PUBLISH_CONTENT_LABELS[record.contentType] ||
          record.contentType
        }}</Tag>
        <span v-else-if="column.key === 'createdTime'">{{
          formatDateTime(record.createdTime || undefined) || '—'
        }}</span>
        <span v-else-if="column.key === 'actionType'">
          {{
            ACCOUNT_PUBLISH_ACTION_LABELS[record.actionType] ||
            record.actionType ||
            '未记录'
          }}
        </span>
        <Tag
          v-else-if="column.key === 'deliveryStatus'"
          :color="accountPublishDeliveryColor(record.deliveryStatus)"
        >
          {{ deliveryLabel(record.deliveryStatus) }}
        </Tag>
        <Button
          v-else-if="column.key === 'details'"
          type="link"
          @click="selectedRecord = record as PublishAccountRecord"
          >详情</Button
        >
      </template>
      <template #emptyText>
        <span v-if="loading">读取中…</span>
        <Empty
          v-else
          :description="
            mode === 'records' ? '尚无发布作品记录' : '尚无投递尝试记录'
          "
        />
      </template>
    </Table>
    <Pagination
      v-if="total !== null && !error"
      class="text-right"
      :current="page"
      :page-size="ADMIN_ACCOUNT_PUBLISH_PAGE_SIZE"
      :total="total"
      :show-size-changer="false"
      :show-total="(count: number) => `共 ${count} 条记录`"
      @change="runtime.load"
    />
    <Modal
      :open="!!selectedRecord"
      title="发布记录"
      :footer="null"
      width="min(680px, 100vw)"
      @cancel="selectedRecord = null"
    >
      <Descriptions v-if="selectedRecord" :column="1" class="mt-4">
        <Descriptions.Item label="作品">{{
          selectedRecord.title || '未命名作品'
        }}</Descriptions.Item>
        <Descriptions.Item label="创作类型">{{
          ACCOUNT_CREATION_MODE_LABELS[selectedRecord.creationMode || ''] ||
          '历史记录未保留创作模式'
        }}</Descriptions.Item>
        <Descriptions.Item
          v-if="selectedRecord.creationMethod"
          label="创作方式"
          >{{
            ACCOUNT_CREATION_METHOD_LABELS[selectedRecord.creationMethod] ||
            selectedRecord.creationMethod
          }}</Descriptions.Item
        >
        <Descriptions.Item label="内容类型">{{
          ACCOUNT_PUBLISH_CONTENT_LABELS[selectedRecord.contentType] ||
          selectedRecord.contentType
        }}</Descriptions.Item>
        <Descriptions.Item label="发布动作">{{
          ACCOUNT_PUBLISH_ACTION_LABELS[selectedRecord.actionType || ''] ||
          '尚未投递'
        }}</Descriptions.Item>
        <Descriptions.Item label="发布结果">{{
          deliveryLabel(selectedRecord.deliveryStatus)
        }}</Descriptions.Item>
        <Descriptions.Item v-if="selectedRecord.errorCode" label="失败信息"
          >{{ selectedRecord.failureCategory }} ·
          {{ selectedRecord.errorCode }}</Descriptions.Item
        >
        <Descriptions.Item
          v-if="selectedRecord.receivedTime"
          label="回执时间"
          >{{ formatDateTime(selectedRecord.receivedTime) }}</Descriptions.Item
        >
        <Descriptions.Item label="发布包编号">{{
          selectedRecord.publishPackageId
        }}</Descriptions.Item>
        <Descriptions.Item
          v-if="selectedRecord.attemptId"
          label="本次投递编号"
          >{{ selectedRecord.attemptId }}</Descriptions.Item
        >
      </Descriptions>
    </Modal>
  </div>
</template>
