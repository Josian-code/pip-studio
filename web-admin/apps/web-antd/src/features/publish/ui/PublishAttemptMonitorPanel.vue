<script setup lang="ts">
import {
  Alert,
  Button,
  Input,
  Pagination,
  Select,
  Table,
  Tag,
} from 'ant-design-vue';
import { RefreshCw, Search } from 'lucide-vue-next';
import { onMounted } from 'vue';

import type { PublishAttemptMonitor } from '../api/publish-adapter-admin.api';
import { usePublishAttemptMonitorRuntime } from '../model/usePublishAttemptMonitorRuntime';
import PublishAttemptResolutionPanel from './PublishAttemptResolutionPanel.vue';
import PublishAttemptActionPanel from './PublishAttemptActionPanel.vue';

const runtime = usePublishAttemptMonitorRuntime();
const props = withDefaults(
  defineProps<{
    initialPlatformKey?: string;
  }>(),
  { initialPlatformKey: '' },
);
const {
  workspaceId,
  platformKey,
  sceneKey,
  adapterKey,
  status,
  failureCategory,
  fromTime,
  toTime,
  page,
  total,
  records,
  selectedRecord,
  loading,
  error,
  load,
  search,
  statusLabel,
  statusColor,
  failureLabel,
  selectRecord,
} = runtime;

const columns = [
  { title: 'Attempt', dataIndex: 'attemptId', key: 'attemptId', width: 150 },
  { title: '平台', dataIndex: 'platformKey', key: 'platformKey', width: 130 },
  { title: '场景', dataIndex: 'sceneKey', key: 'sceneKey', width: 230 },
  { title: '适配器', dataIndex: 'adapterKey', key: 'adapterKey', width: 160 },
  { title: '动作', dataIndex: 'actionType', key: 'actionType', width: 120 },
  { title: '状态', key: 'status', width: 110 },
  { title: '失败分类', key: 'failureCategory', width: 150 },
  { title: '步骤', dataIndex: 'step', key: 'step', width: 120 },
  { title: '开始时间', dataIndex: 'startedTime', key: 'startedTime', width: 190 },
  { title: '错误摘要', dataIndex: 'errorMessage', key: 'errorMessage', width: 300 },
  { title: '核对', key: 'action', width: 100 },
];

const statusOptions = [
  { label: '全部状态', value: '' },
  { label: '执行中', value: 'running' },
  { label: '已完成', value: 'succeeded' },
  { label: '失败', value: 'failed' },
  { label: '结果未知', value: 'unknown' },
  { label: '已取消', value: 'cancelled' },
];

const failureOptions = [
  { label: '全部失败分类', value: '' },
  { label: '准备阻断', value: 'prepareBlocked' },
  { label: '上传失败', value: 'uploadFailed' },
  { label: '提交拒绝', value: 'submitRejected' },
  { label: '授权失效', value: 'authorizationExpired' },
  { label: '平台审核拒绝', value: 'providerReviewRejected' },
  { label: '接力未确认', value: 'handoffUnconfirmed' },
];

onMounted(() => {
  if (!props.initialPlatformKey) return;
  platformKey.value = props.initialPlatformKey;
  void search();
});
</script>

<template>
  <div class="grid min-w-0 gap-4">
    <Alert
      type="info"
      show-icon
      message="运行监控按 Workspace 查询，仅展示脱敏执行摘要。平台审核、用户未确认、结果未知和系统失败不会被合并成同一种发送失败。"
    />
    <div class="grid gap-3">
      <div class="flex flex-wrap items-center gap-2">
        <Input
          v-model:value="workspaceId"
          class="w-full sm:w-56"
          placeholder="Workspace ID（必填）"
          aria-label="Workspace ID"
        />
        <Input
          v-model:value="platformKey"
          class="w-full sm:w-44"
          placeholder="平台 key"
        />
        <Input
          v-model:value="sceneKey"
          class="w-full sm:w-64"
          placeholder="场景 key"
        />
        <Input
          v-model:value="adapterKey"
          class="w-full sm:w-48"
          placeholder="适配器 key"
        />
        <Select
          v-model:value="status"
          class="w-full sm:w-36"
          :options="statusOptions"
        />
        <Select
          v-model:value="failureCategory"
          class="w-full sm:w-44"
          :options="failureOptions"
        />
        <Button type="primary" :loading="loading" @click="search">
          <template #icon><Search :size="16" /></template>
          查询
        </Button>
        <Button
          :disabled="loading"
          aria-label="刷新运行监控"
          @click="load()"
        >
          <template #icon><RefreshCw :size="16" /></template>
        </Button>
      </div>
      <div class="flex flex-wrap items-center gap-2 text-sm">
        <label class="flex items-center gap-2">
          开始时间
          <input
            v-model="fromTime"
            class="rounded border border-input bg-background px-2 py-1"
            type="datetime-local"
          />
        </label>
        <label class="flex items-center gap-2">
          结束时间
          <input
            v-model="toTime"
            class="rounded border border-input bg-background px-2 py-1"
            type="datetime-local"
          />
        </label>
      </div>
    </div>
    <Alert
      v-if="error"
      type="error"
      show-icon
      :message="error"
    />
    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="false"
      :scroll="{ x: 1650 }"
      row-key="attemptId"
    >
      <template #bodyCell="{ column, record }">
        <Tag
          v-if="column.key === 'status'"
          :color="statusColor(record.status)"
        >
          {{ statusLabel(record.status) }}
        </Tag>
        <span v-else-if="column.key === 'failureCategory'">
          {{ failureLabel(record.failureCategory) }}
        </span>
        <span
          v-else-if="column.key === 'attemptId'"
          class="block max-w-40 truncate"
          :title="record.attemptId"
        >
          {{ record.attemptId }}
          <span class="block text-xs text-muted-foreground">
            计划 {{ record.planId || '无' }} · 目标 {{ record.planTargetId || '无' }}
          </span>
        </span>
        <span
          v-else-if="column.key === 'errorMessage'"
          class="block max-w-72 truncate"
          :title="record.errorMessage || ''"
        >
          {{ record.errorMessage || '无' }}
        </span>
        <Button
          v-else-if="column.key === 'action'"
          type="link"
          :disabled="!record.sceneKey || !record.ruleBundleId || !record.ruleHash"
          @click="selectRecord(record as PublishAttemptMonitor)"
        >
          查看处置
        </Button>
      </template>
    </Table>
    <PublishAttemptResolutionPanel
      :record="selectedRecord"
      :loading="loading"
      :on-refresh="selectedRecord ? () => load(page) : undefined"
    />
    <PublishAttemptActionPanel :record="selectedRecord" />
    <Pagination
      class="text-right"
      :current="page"
      :page-size="20"
      :total="total"
      :show-size-changer="false"
      @change="load"
    />
  </div>
</template>
