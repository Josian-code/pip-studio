<script setup lang="ts">
import type { SocialPlatform } from '#/features/account';

import { computed, onMounted, ref } from 'vue';
import { Alert, Button, Descriptions, Select, Table, Tag } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

import { usePublishAdapterAdminRuntime } from '../model/usePublishAdapterAdminRuntime';
import { listPublishAdapterRuntimeStatuses } from '../api/publish-adapter-admin.api';
import type { PublishAdapterRuntimeStatus } from '../api/publish-adapter-admin.api';

const props = defineProps<{
  platforms: SocialPlatform[];
  initialPlatformKey?: string;
}>();

const runtime = usePublishAdapterAdminRuntime(
  computed(() => props.platforms),
  props.initialPlatformKey,
);
const {
  error,
  loading,
  loadingMore,
  nextCursor,
  records,
  selectedAdapterKey,
  selectedPlatformKey,
  platformOptions,
  detail,
  detailError,
  detailLoading,
  load,
  loadPlatformOptions,
} = runtime;
const runtimeStatuses = ref<PublishAdapterRuntimeStatus[]>([]);
const runtimeStatusLoading = ref(false);
const runtimeStatusError = ref('');

async function loadRuntimeStatuses() {
  runtimeStatusLoading.value = true;
  runtimeStatusError.value = '';
  try {
    runtimeStatuses.value = await listPublishAdapterRuntimeStatuses();
  } catch (cause) {
    runtimeStatusError.value =
      cause instanceof Error ? cause.message : '运行状态读取失败，请刷新重试。';
  } finally {
    runtimeStatusLoading.value = false;
  }
}

function runtimeStatusLabel(status: PublishAdapterRuntimeStatus['status']) {
  return {
    healthy: '健康',
    degraded: '降级',
    fault: '熔断',
    unknown: '未知',
  }[status];
}

const columns = [
  { title: '适配器', dataIndex: 'adapterKey', key: 'adapterKey', width: 240 },
  { title: '代码版本', dataIndex: 'version', key: 'version', width: 110 },
  {
    title: '声明组合数',
    dataIndex: 'combinationCount',
    key: 'combinationCount',
    width: 120,
  },
  { title: '操作', key: 'action', width: 110 },
];

const combinationColumns = [
  { title: '内容形式', dataIndex: 'contentType', key: 'contentType', width: 110 },
  {
    title: '表现子型',
    dataIndex: 'presentationSubtype',
    key: 'presentationSubtype',
    width: 130,
  },
  { title: '通道', dataIndex: 'deliveryMode', key: 'deliveryMode', width: 140 },
  { title: '动作', dataIndex: 'deliveryAction', key: 'deliveryAction', width: 120 },
  { title: '完成含义', dataIndex: 'successMeaning', key: 'successMeaning', width: 140 },
  { title: '身份模式', dataIndex: 'identityMode', key: 'identityMode', width: 120 },
  { title: '协议', dataIndex: 'protocolKey', key: 'protocolKey', width: 180 },
];

function chooseAdapter(adapterKey: string) {
  selectedAdapterKey.value = adapterKey;
}

function runtimeRowKey(record: PublishAdapterRuntimeStatus) {
  return `${record.adapterKey}:${record.instanceId || 'unknown'}`;
}

onMounted(() => {
  void loadRuntimeStatuses();
});
</script>

<template>
  <div class="grid min-w-0 gap-4">
    <Alert
      type="info"
      show-icon
      message="这里展示当前 API 实例已部署代码的能力声明，不代表 Worker 健康、第三方平台在线、账号已授权或真实发送成功。"
    />
    <Alert
      v-if="error"
      type="error"
      show-icon
      :message="error"
    />
    <div class="flex flex-wrap items-center gap-2">
      <Button
        :loading="loading"
        aria-label="刷新适配器目录"
        @click="load()"
      >
        <template #icon><RefreshCw :size="16" /></template>
        刷新
      </Button>
      <Button :loading="runtimeStatusLoading" @click="loadRuntimeStatuses">
        运行状态
      </Button>
      <Button
        v-if="nextCursor"
        :loading="loadingMore"
        @click="load(false)"
      >
        加载更多
      </Button>
    </div>
    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="false"
      :scroll="{ x: 720 }"
      row-key="adapterKey"
    >
      <template #bodyCell="{ column, record }">
        <div v-if="column.key === 'action'">
          <Button type="link" @click="chooseAdapter(record.adapterKey)">
            查看声明
          </Button>
        </div>
      </template>
    </Table>

    <section class="grid gap-3 border-t border-border pt-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <h2 class="text-base font-semibold">适配器实例状态</h2>
        <span class="text-sm text-muted-foreground">无近期心跳不会被视为可发送</span>
      </div>
      <Alert
        v-if="runtimeStatusError"
        type="warning"
        show-icon
        :message="runtimeStatusError"
      />
      <Table
        :data-source="runtimeStatuses"
        :loading="runtimeStatusLoading"
        :pagination="false"
        :scroll="{ x: 1000 }"
        :columns="[
          { title: '适配器', dataIndex: 'adapterKey', key: 'adapterKey' },
          { title: '实例', dataIndex: 'instanceId', key: 'instanceId' },
          { title: '部署版本', dataIndex: 'deployVersion', key: 'deployVersion' },
          { title: '状态', dataIndex: 'status', key: 'status' },
          { title: '心跳', dataIndex: 'heartbeatTime', key: 'heartbeatTime' },
          { title: '失败率', dataIndex: 'failureRate', key: 'failureRate' },
          { title: '平均延迟', dataIndex: 'averageLatencyMs', key: 'averageLatencyMs' },
        ]"
        :row-key="runtimeRowKey"
      >
        <template #bodyCell="{ column, record }">
          <Tag
            v-if="column.key === 'status'"
            :color="record.status === 'healthy' ? 'green' : record.status === 'unknown' ? 'default' : 'orange'"
          >
            {{ runtimeStatusLabel(record.status) }}
          </Tag>
          <span v-else-if="column.key === 'instanceId'">{{ record.instanceId || '无心跳' }}</span>
          <span v-else-if="column.key === 'deployVersion'">{{ record.deployVersion || '-' }}</span>
          <span v-else-if="column.key === 'heartbeatTime'">{{ record.heartbeatTime || '-' }}</span>
          <span v-else-if="column.key === 'failureRate'">{{ record.failureRate || '-' }}</span>
          <span v-else-if="column.key === 'averageLatencyMs'">
            {{ record.averageLatencyMs == null ? '-' : `${record.averageLatencyMs} ms` }}
          </span>
        </template>
      </Table>
    </section>

    <section class="grid gap-3 border-t border-border pt-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <h2 class="text-base font-semibold">平台组合声明</h2>
        <div class="flex flex-wrap gap-2">
          <Select
            v-model:value="selectedAdapterKey"
            class="min-w-56"
            :options="
              records.map((item) => ({
                label: `${item.adapterKey} v${item.version}`,
                value: item.adapterKey,
              }))
            "
            placeholder="选择适配器"
          />
          <Select
            v-model:value="selectedPlatformKey"
            class="min-w-64"
            :options="platformOptions"
            show-search
            :filter-option="false"
            placeholder="选择平台"
            @search="loadPlatformOptions"
          />
        </div>
      </div>
      <Alert
        v-if="detailError"
        type="warning"
        show-icon
        :message="detailError"
      />
      <p v-if="detailLoading" role="status">
        正在读取平台组合声明…
      </p>
      <template v-else-if="detail">
        <Descriptions bordered size="small" :column="{ xs: 1, sm: 2, md: 3 }">
          <Descriptions.Item label="适配器">
            {{ detail.adapterKey }}
          </Descriptions.Item>
          <Descriptions.Item label="代码版本">
            {{ detail.version }}
          </Descriptions.Item>
          <Descriptions.Item label="平台">
            {{ detail.platformKey }}
          </Descriptions.Item>
          <Descriptions.Item label="平台身份">
            <Tag
              :color="
                detail.platformIdentitySupported ? 'green' : 'default'
              "
            >
              {{
                detail.platformIdentitySupported
                  ? '代码已声明'
                  : '未声明'
              }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="结果查询">
            {{ detail.resultQuerySupported ? '支持声明' : '未声明' }}
          </Descriptions.Item>
          <Descriptions.Item label="供应商幂等">
            {{
              detail.providerIdempotencySupported
                ? '支持声明'
                : '未声明'
            }}
          </Descriptions.Item>
          <Descriptions.Item label="撤销">
            {{ detail.revokeSupported ? '支持声明' : '未声明' }}
          </Descriptions.Item>
        </Descriptions>
        <Table
          class="mt-3"
          :columns="combinationColumns"
          :data-source="detail.combinations"
          :pagination="false"
          :scroll="{ x: 1050 }"
          row-key="protocolKey"
        >
          <template #bodyCell="{ column, record }">
            <span v-if="column.key === 'presentationSubtype'">
              {{ record.presentationSubtype || '通用' }}
            </span>
            <span v-else-if="column.key === 'protocolKey'">
              {{ record.protocolKey || '固定身份/无独立协议' }}
            </span>
          </template>
        </Table>
      </template>
      <p v-else class="text-sm text-muted-foreground">
        请选择适配器和平台查看代码声明。
      </p>
    </section>
  </div>
</template>
