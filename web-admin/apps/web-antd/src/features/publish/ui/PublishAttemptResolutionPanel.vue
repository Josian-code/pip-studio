<script setup lang="ts">
import type { PublishAttemptMonitor } from '../api/publish-adapter-admin.api';

import { computed } from 'vue';
import { Alert, Button, Descriptions, Tag } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

const props = defineProps<{
  record: null | PublishAttemptMonitor;
  loading?: boolean;
  onRefresh?: () => void;
}>();

const statusLabels: Record<string, string> = {
  running: '执行中',
  succeeded: '已完成',
  failed: '失败',
  unknown: '结果未知',
  cancelled: '已取消',
};
const failureLabels: Record<string, string> = {
  prepareBlocked: '准备阻断',
  uploadFailed: '上传失败',
  submitRejected: '提交拒绝',
  authorizationExpired: '授权失效',
  providerReviewRejected: '平台审核拒绝',
  handoffUnconfirmed: '接力未确认',
};

const statusLabel = computed(() =>
  props.record
    ? statusLabels[props.record.status || ''] || props.record.status || '未知'
    : '',
);
const failureLabel = computed(() =>
  props.record
    ? failureLabels[props.record.failureCategory || ''] ||
      props.record.failureCategory ||
      '无'
    : '',
);
const tagColor = computed(() => {
  if (!props.record) return 'default';
  if (props.record.status === 'succeeded') return 'green';
  if (props.record.status === 'running') return 'blue';
  if (props.record.status === 'failed' || props.record.status === 'unknown') return 'red';
  return 'default';
});
const resolution = computed(() => {
  const record = props.record;
  if (!record) return null;
  if (record.status === 'unknown') {
    return {
      type: 'warning' as const,
      title: '结果未知，禁止直接重发',
      message:
        '请使用同一 Attempt 和原幂等键进入所属 Workspace 的统一发布链路查询或人工核对；不要创建新请求覆盖原事实。',
    };
  }
  const messages: Record<string, { type: 'error' | 'info' | 'warning'; title: string; message: string }> = {
    authorizationExpired: {
      type: 'warning',
      title: '授权已失效',
      message: '由所属 Workspace 用户重新连接并复核外部身份与权限，再重新准备发布包。',
    },
    prepareBlocked: {
      type: 'warning',
      title: '发布包准备被阻断',
      message: '检查规则、字段、媒体规格和成品条件；修正后重新准备、审阅和确认。',
    },
    uploadFailed: {
      type: 'warning',
      title: '媒体上传失败',
      message: '从已完成阶段恢复允许的上传步骤，不要创建重复的跨平台发布目标。',
    },
    submitRejected: {
      type: 'error',
      title: '平台提交被拒绝',
      message: '保留原 Attempt 和回执；修改内容后重新准备、审阅和确认，不能直接重试旧确认。',
    },
    providerReviewRejected: {
      type: 'error',
      title: '平台审核未通过',
      message: '这是平台审核结果，不等同于系统执行失败；用户修改内容后创建新的发布包。',
    },
    handoffUnconfirmed: {
      type: 'warning',
      title: '客户端接力尚未确认',
      message: '查看接力清单或下载材料，由用户在有权限的设备继续；唤起或下载不等于发布成功。',
    },
  };
  if (record.failureCategory && messages[record.failureCategory]) {
    return messages[record.failureCategory];
  }
  if (record.status === 'running') {
    return {
      type: 'info' as const,
      title: '仍在执行',
      message: '等待当前 Job/Worker 完成，不要并行创建相同目标的发布请求。',
    };
  }
  if (record.status === 'succeeded') {
    return {
      type: 'info' as const,
      title: '系统执行已完成',
      message: '草稿保存、平台受理、接力完成和公开发布仍需按场景成功含义分别确认。',
    };
  }
  return {
    type: 'info' as const,
    title: '需要进入原发布链路核对',
    message: '后台仅展示脱敏事实，查询、恢复、接力和重新确认必须回到所属 Workspace 的统一服务。',
  };
});
</script>

<template>
  <section v-if="record" class="min-w-0 space-y-3 border-t border-border pt-4">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <h3 class="text-sm font-semibold">Attempt 处置建议</h3>
      <Button v-if="onRefresh" size="small" :loading="loading" @click="onRefresh">
        <template #icon><RefreshCw :size="14" /></template>
        刷新事实
      </Button>
    </div>
    <Alert
      v-if="resolution"
      :type="resolution.type"
      show-icon
      :message="resolution.title"
      :description="resolution.message"
    />
    <Descriptions bordered size="small" :column="{ xs: 1, sm: 2, md: 3 }">
      <Descriptions.Item label="Attempt">{{ record.attemptId }}</Descriptions.Item>
      <Descriptions.Item label="状态"><Tag :color="tagColor">{{ statusLabel }}</Tag></Descriptions.Item>
      <Descriptions.Item label="失败分类">{{ failureLabel }}</Descriptions.Item>
      <Descriptions.Item label="最后步骤">{{ record.step || '未知' }}</Descriptions.Item>
      <Descriptions.Item label="平台 / 场景">
        {{ record.platformKey || '未知' }} / {{ record.sceneKey || '未知' }}
      </Descriptions.Item>
      <Descriptions.Item label="发布计划 / 目标">
        {{ record.planId || '无' }} / {{ record.planTargetId || '无' }}
      </Descriptions.Item>
      <Descriptions.Item label="Claim 代次">{{ record.claimVersion || '未知' }}</Descriptions.Item>
      <Descriptions.Item label="外部引用">
        {{ record.externalRefPresent ? '存在，需按原键查询' : '无' }}
      </Descriptions.Item>
      <Descriptions.Item label="错误摘要">
        {{ record.errorMessage || record.errorCode || '无' }}
      </Descriptions.Item>
    </Descriptions>
  </section>
</template>
