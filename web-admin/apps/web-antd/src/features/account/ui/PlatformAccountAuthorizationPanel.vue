<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Alert, Button, Input, Pagination, Table, Tag } from 'ant-design-vue';
import { RefreshCw, Search } from 'lucide-vue-next';

import {
  getBootstrapConnection,
  pageBootstrapAccounts,
  type BootstrapAccount,
  type BootstrapConnectionState,
} from '../api/account-connection.api';

const props = defineProps<{
  platformKey: string;
}>();

const workspaceId = ref('');
const query = ref('');
const page = ref(1);
const total = ref(0);
const records = ref<BootstrapAccount[]>([]);
const selected = ref<null | BootstrapAccount>(null);
const state = ref<null | BootstrapConnectionState>(null);
const loading = ref(false);
const stateLoading = ref(false);
const error = ref('');
const stateError = ref('');
let requestNo = 0;

const canQuery = computed(
  () => /^[1-9]\d*$/.test(workspaceId.value.trim()) && !loading.value,
);

async function load(nextPage = 1) {
  if (!canQuery.value) {
    error.value = '请输入本人有权访问的 Workspace ID。';
    records.value = [];
    total.value = 0;
    return;
  }
  const current = ++requestNo;
  loading.value = true;
  error.value = '';
  try {
    const result = await pageBootstrapAccounts(
      workspaceId.value.trim(),
      props.platformKey,
      query.value.trim(),
      nextPage,
    );
    if (current !== requestNo) return;
    records.value = result.records;
    total.value = result.totalCount;
    page.value = nextPage;
    selected.value = null;
    state.value = null;
    stateError.value = '';
  } catch (cause) {
    if (current !== requestNo) return;
    error.value = cause instanceof Error ? cause.message : '账号列表读取失败，请重试。';
    records.value = [];
    total.value = 0;
  } finally {
    if (current === requestNo) loading.value = false;
  }
}

async function inspect(account: BootstrapAccount) {
  selected.value = account;
  state.value = null;
  stateError.value = '';
  stateLoading.value = true;
  try {
    state.value = await getBootstrapConnection(
      workspaceId.value.trim(),
      account.id,
    );
  } catch (cause) {
    stateError.value = cause instanceof Error ? cause.message : '账号连接状态读取失败，请重试。';
  } finally {
    stateLoading.value = false;
  }
}

watch(
  () => props.platformKey,
  () => {
    records.value = [];
    selected.value = null;
    state.value = null;
    page.value = 1;
    total.value = 0;
    error.value = '';
    stateError.value = '';
  },
);
</script>

<template>
  <section class="grid min-w-0 gap-3 border-t border-border pt-4">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div>
        <h3 class="text-sm font-semibold">账号授权诊断</h3>
        <p class="text-xs text-muted-foreground">
          仅查询本人有权 Workspace 的账号和连接证据，不读取 Secret，不替用户发布。
        </p>
      </div>
    </div>
    <div class="flex flex-wrap items-center gap-2">
      <Input
        v-model:value="workspaceId"
        class="w-full sm:w-56"
        inputmode="numeric"
        placeholder="本人有权 Workspace ID"
      />
      <Input
        v-model:value="query"
        class="w-full sm:w-56"
        placeholder="账号名称"
        @press-enter="load(1)"
      />
      <Button type="primary" :loading="loading" @click="load(1)">
        <template #icon><Search :size="16" /></template>
        查询账号
      </Button>
      <Button :disabled="loading" aria-label="刷新账号授权" @click="load(page)">
        <template #icon><RefreshCw :size="16" /></template>
      </Button>
    </div>
    <Alert v-if="error" type="error" show-icon :message="error" />
    <Table
      :data-source="records"
      :loading="loading"
      :pagination="false"
      :scroll="{ x: 620 }"
      row-key="id"
      size="small"
      :columns="[
        { title: '账号', dataIndex: 'name', key: 'name' },
        { title: '平台', dataIndex: 'platformKey', key: 'platformKey' },
        { title: '操作', key: 'action', width: 110 },
      ]"
    >
      <template #bodyCell="{ column, record }">
        <Button
          v-if="column.key === 'action'"
          type="link"
          @click="inspect(record as BootstrapAccount)"
        >
          查看连接
        </Button>
      </template>
    </Table>
    <Pagination
      v-if="total"
      class="text-right"
      :current="page"
      :page-size="20"
      :total="total"
      :show-size-changer="false"
      @change="load"
    />
    <Alert v-if="stateError" type="warning" show-icon :message="stateError" />
    <dl
      v-if="state"
      class="grid gap-x-4 gap-y-2 border-y border-border py-3 text-sm sm:grid-cols-2"
    >
      <div>
        <dt class="text-muted-foreground">账号身份</dt>
        <dd class="break-all">{{ state.account.externalAccountId }}</dd>
      </div>
      <div>
        <dt class="text-muted-foreground">账号授权</dt>
        <dd>
          <Tag :color="state.account.authVersion > 0 ? 'green' : 'orange'">
            {{ state.account.authVersion > 0 ? '已登记授权版本' : '未登记' }}
          </Tag>
        </dd>
      </div>
      <div>
        <dt class="text-muted-foreground">凭据状态</dt>
        <dd>{{ state.credentialCurrentlyValid ? '当前检查有效' : '无有效检查' }}</dd>
      </div>
      <div>
        <dt class="text-muted-foreground">凭据版本</dt>
        <dd>{{ state.credential.credentialVersion || '无' }}</dd>
      </div>
    </dl>
    <Alert
      v-if="selected"
      type="info"
      show-icon
      :message="`账号 ${selected.name || selected.id} 的连接动作仍需进入 Workspace 用户权限链路；后台管理员不能直接替用户补授权。`"
    />
  </section>
</template>
