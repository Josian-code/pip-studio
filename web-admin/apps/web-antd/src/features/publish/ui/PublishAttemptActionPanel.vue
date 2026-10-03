<script setup lang="ts">
import type { PublishAttemptMonitor } from '../api/publish-adapter-admin.api';
import {
  downloadPublishHandoffArtifact,
  getPublishHandoffArtifact,
  queryPublishProvider,
  type PublishHandoffArtifact,
} from '../api/publish-attempt-resolution.api';

import { computed, ref } from 'vue';
import { Alert, Button, Descriptions, Modal, Tag } from 'ant-design-vue';
import { Download, ExternalLink, Search } from 'lucide-vue-next';

const props = defineProps<{ record: null | PublishAttemptMonitor }>();
const artifact = ref<null | PublishHandoffArtifact>(null);
const providerMessage = ref('');
const providerStatus = ref('');
const loading = ref(false);
const error = ref('');
const note = ref('');

const handoffQuery = computed(() => {
  const record = props.record;
  if (!record || !record.planId || !record.planTargetId) return null;
  return {
    workspaceId: record.workspaceId,
    planId: record.planId,
    planTargetId: record.planTargetId,
    attemptId: record.attemptId,
  };
});

async function queryProvider() {
  if (!props.record || !props.record.externalRefPresent) return;
  loading.value = true;
  error.value = '';
  try {
    const result = await queryPublishProvider(
      props.record.workspaceId,
      props.record.attemptId,
    );
    providerStatus.value = result.providerStatus || result.status;
    providerMessage.value = result.message || '已读取供应商查询结果。';
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '供应商查询失败。';
  } finally {
    loading.value = false;
  }
}

async function readHandoff() {
  if (!handoffQuery.value) return;
  loading.value = true;
  error.value = '';
  try {
    artifact.value = await getPublishHandoffArtifact(handoffQuery.value);
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '接力清单读取失败。';
  } finally {
    loading.value = false;
  }
}

async function downloadHandoff() {
  if (!handoffQuery.value) return;
  loading.value = true;
  error.value = '';
  try {
    const blob = await downloadPublishHandoffArtifact(handoffQuery.value);
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `handoff-${handoffQuery.value.attemptId}.json`;
    anchor.click();
    URL.revokeObjectURL(url);
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '接力清单下载失败。';
  } finally {
    loading.value = false;
  }
}

function acknowledgeBoundary() {
  Modal.info({
    title: '需要回到 Workspace 发布链路',
    content:
      '后台管理员不能替租户确认接力或人工核对。请将原 Attempt、计划目标和 Workspace 交给具备该空间发布权限的用户处理；这里仅提供原事实读取。',
  });
}
</script>

<template>
  <section
    v-if="record"
    class="min-w-0 space-y-3 border-t border-border pt-4"
  >
    <div class="flex flex-wrap items-center justify-between gap-2">
      <h3 class="text-sm font-semibold">可执行处置入口</h3>
      <Tag v-if="record.externalRefPresent" color="orange">存在外部引用</Tag>
    </div>
    <Alert
      type="info"
      show-icon
      message="后台只读取原发布事实；查询、接力确认和人工核对仍受 Workspace 成员权限、原幂等键和统一 Command 约束。"
    />
    <div class="flex flex-wrap gap-2">
      <Button
        v-if="record.externalRefPresent"
        :loading="loading"
        @click="queryProvider"
      >
        <template #icon><Search :size="15" /></template>
        查询平台结果
      </Button>
      <Button
        v-if="handoffQuery"
        :loading="loading"
        @click="readHandoff"
      >
        <template #icon><ExternalLink :size="15" /></template>
        读取接力清单
      </Button>
      <Button
        v-if="handoffQuery"
        :loading="loading"
        @click="downloadHandoff"
      >
        <template #icon><Download :size="15" /></template>
        下载接力清单
      </Button>
      <Button
        v-if="record.status === 'unknown'"
        type="primary"
        @click="acknowledgeBoundary"
      >
        进入人工核对
      </Button>
    </div>
    <Alert v-if="error" type="error" show-icon :message="error" />
    <Alert
      v-if="providerStatus || providerMessage"
      type="info"
      show-icon
      :message="providerStatus || '平台查询结果'"
      :description="providerMessage"
    />
    <Descriptions
      v-if="artifact"
      bordered
      size="small"
      :column="{ xs: 1, sm: 2 }"
    >
      <Descriptions.Item label="清单 ID">{{ artifact.artifactId }}</Descriptions.Item>
      <Descriptions.Item label="清单摘要">{{ artifact.artifactHash }}</Descriptions.Item>
      <Descriptions.Item label="Attempt">{{ artifact.attemptId }}</Descriptions.Item>
      <Descriptions.Item label="平台 / 场景">
        {{ artifact.platformKey }} / {{ artifact.sceneKey }}
      </Descriptions.Item>
      <Descriptions.Item label="平台已验证">
        {{ artifact.providerVerified ? '是' : '否' }}
      </Descriptions.Item>
      <Descriptions.Item label="边界">
        原材料已读取，不代表用户完成客户端接力或平台公开。
      </Descriptions.Item>
    </Descriptions>
    <p v-if="note" class="text-xs text-muted-foreground">{{ note }}</p>
  </section>
</template>
