<script setup lang="ts">
import type {
  PublishCapabilityDetail,
  PublishCapabilityReason,
} from '../api/social-platform.api';
import type { CreationContentType } from '../api/social-platform.api';

import { Alert, Button, Input, Select, Table, Tag } from 'ant-design-vue';
import { RefreshCw, Search } from 'lucide-vue-next';
import { computed, ref } from 'vue';

import { getPlatformCapabilityDetail } from '../api/social-platform.api';

const props = defineProps<{
  sceneKey: string;
  contentType: CreationContentType;
}>();

const workspaceId = ref('');
const accountId = ref('');
const contentBodyId = ref('');
const loading = ref(false);
const error = ref('');
const result = ref<PublishCapabilityDetail | null>(null);

const contentOptions = [
  { label: '图文', value: 'article' },
  { label: '图片', value: 'image' },
  { label: '视频', value: 'video' },
  { label: '音频', value: 'audio' },
];
const selectedContentType = ref<CreationContentType>(props.contentType);

const records = computed(() =>
  result.value?.records.filter((item) => item.sceneKey === props.sceneKey) ?? [],
);

function reasonMessages(items: PublishCapabilityReason[]) {
  return items.map((item) => item.message).join('；');
}

function statusColor(status: string) {
  if (status === 'ready') return 'green';
  if (status === 'conditional') return 'orange';
  return 'red';
}

function check() {
  const workspace = workspaceId.value.trim();
  const account = accountId.value.trim();
  if (!workspace || !account || loading.value) {
    error.value = 'Workspace ID 和账号 ID 不能为空。';
    return;
  }
  loading.value = true;
  error.value = '';
  void getPlatformCapabilityDetail({
    workspaceId: workspace,
    accountId: account,
    sceneKey: props.sceneKey,
    contentBodyId: contentBodyId.value.trim() || undefined,
    contentType: selectedContentType.value,
    page: 1,
    size: 1,
  })
    .then((value) => {
      result.value = value;
    })
    .catch((cause) => {
      result.value = null;
      error.value =
        cause instanceof Error ? cause.message : '有效能力读取失败，请重试。';
    })
    .finally(() => {
      loading.value = false;
    });
}
</script>

<template>
  <section class="grid gap-3 border-y border-border py-4">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div>
        <h3 class="text-sm font-semibold">账号有效能力检查</h3>
        <p class="text-sm text-muted-foreground">
          读取平台目录、账号授权、规则、适配器和成品条件的交集；不会授权、生成或发送。
        </p>
      </div>
      <Button :loading="loading" aria-label="刷新有效能力" @click="check">
        <template #icon><RefreshCw :size="16" /></template>
      </Button>
    </div>
    <div class="flex flex-wrap items-end gap-2">
      <label class="grid gap-1 text-sm">
        Workspace ID
        <Input v-model:value="workspaceId" inputmode="numeric" placeholder="必填" />
      </label>
      <label class="grid gap-1 text-sm">
        平台账号 ID
        <Input v-model:value="accountId" inputmode="numeric" placeholder="必填" />
      </label>
      <label class="grid gap-1 text-sm">
        内容形式
        <Select v-model:value="selectedContentType" class="w-28" :options="contentOptions" />
      </label>
      <label class="grid gap-1 text-sm">
        正文 ID
        <Input v-model:value="contentBodyId" inputmode="numeric" placeholder="可选" />
      </label>
      <Button type="primary" :loading="loading" @click="check">
        <template #icon><Search :size="16" /></template>
        检查
      </Button>
    </div>
    <Alert v-if="error" type="error" show-icon :message="error" />
    <template v-if="result">
      <div class="flex flex-wrap gap-2 text-sm">
        <Tag v-for="item in result.directoryBlockers" :key="item.code" color="red">
          {{ item.message }}
        </Tag>
        <span class="text-muted-foreground">
          评估时间：{{ result.evaluatedAt }} · 平台：{{ result.platformKey }}
        </span>
      </div>
      <Table
        :data-source="records"
        :pagination="false"
        :scroll="{ x: 900 }"
        row-key="sceneKey"
        :columns="[
          { title: '场景', dataIndex: 'name', key: 'name' },
          { title: '规则', key: 'rule' },
          { title: '创作', key: 'create' },
          { title: '准备', key: 'prepare' },
          { title: '提交', key: 'submit' },
          { title: '缺口', key: 'blockers' },
        ]"
      >
        <template #bodyCell="{ column, record }">
          <Tag
            v-if="column.key === 'rule'"
            :color="record.ruleBundleId ? 'green' : 'orange'"
          >
            {{ record.ruleBundleId ? `v${record.ruleVersionNo}` : '无生效规则' }}
          </Tag>
          <Tag
            v-else-if="column.key === 'create' || column.key === 'prepare' || column.key === 'submit'"
            :color="statusColor(record[column.key].status)"
          >
            {{ record[column.key].status }}
          </Tag>
          <span v-else-if="column.key === 'blockers'" class="break-words text-xs">
            {{
              reasonMessages([
                ...record.prepare.blockedReasons,
                ...record.submit.blockedReasons,
              ]) || '无'
            }}
          </span>
        </template>
      </Table>
    </template>
  </section>
</template>
