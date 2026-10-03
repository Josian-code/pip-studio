<script setup lang="ts">
import type {
  PlatformApplication,
  PlatformApplicationHealth,
  SocialPlatform,
} from '../api/social-platform.api';

import { Button, Input, Modal, Pagination, Select, Table, Tag } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';
import { computed } from 'vue';

import { usePlatformApplicationRuntime } from '../model/usePlatformApplicationRuntime';

const props = withDefaults(
  defineProps<{
    platforms: SocialPlatform[];
    canEdit?: boolean;
    initialPlatformKey?: string;
  }>(),
  { canEdit: false, initialPlatformKey: '' },
);
const runtime = usePlatformApplicationRuntime(
  computed(() => props.platforms),
  props.initialPlatformKey,
);
const {
  platformKey,
  platformOptions,
  query,
  page,
  total,
  records,
  healthRecords,
  loading,
  saving,
  error,
  editorOpen,
  editorError,
  form,
  loadPlatformOptions,
  openCreate,
  openEdit,
  load,
  probe,
  probingId,
  submit,
} = runtime;

const columns = [
  { title: '平台', dataIndex: 'platformKey', key: 'platformKey', width: 140 },
  { title: '应用', dataIndex: 'applicationName', key: 'applicationName', width: 220 },
  { title: '应用标识', dataIndex: 'applicationKey', key: 'applicationKey', width: 220 },
  { title: '授权方式', dataIndex: 'authType', key: 'authType', width: 140 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '凭据', key: 'credential', width: 100 },
  { title: '总体状态', key: 'overallStatus', width: 110 },
  { title: '适配器', key: 'adapterStatus', width: 150 },
  { title: '账号授权', key: 'accountAuthorizationStatus', width: 120 },
  { title: '第三方探测', key: 'providerProbeStatus', width: 120 },
  { title: '阻断原因', key: 'blockedReason', width: 320 },
  { title: '操作', key: 'action', width: 170 },
];

function textValue(value: null | string) {
  return value ?? '';
}

function healthFor(record: unknown) {
  const value = record as PlatformApplication;
  return healthRecords.value.find(
    (item: PlatformApplicationHealth) =>
      item.platformKey === value.platformKey &&
      item.applicationKey === value.applicationKey,
  );
}

function healthColor(status: string | undefined) {
  if (status === 'ready' || status === 'healthy') return 'green';
  if (status === 'blocked' || status === 'fault') return 'red';
  return 'orange';
}
</script>

<template>
  <div class="grid min-w-0 gap-4">
    <div class="flex flex-wrap items-center gap-2">
      <Select
        v-model:value="platformKey"
        class="min-w-60"
        :options="platformOptions"
        allow-clear
        show-search
        :filter-option="false"
        placeholder="全部平台"
        @search="loadPlatformOptions"
      />
      <Input
        v-model:value="query"
        class="w-full sm:max-w-72"
        placeholder="应用名称或标识"
        allow-clear
        @press-enter="load(1)"
      />
      <Button :loading="loading" @click="load(1)">
        <template #icon><RefreshCw :size="16" /></template>
        刷新
      </Button>
      <Button v-if="props.canEdit" type="primary" @click="openCreate">
        新增接入应用
      </Button>
    </div>
    <div v-if="error" class="text-sm text-red-600">{{ error }}</div>
    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="false"
      :scroll="{ x: 1350 }"
      row-key="id"
    >
      <template #bodyCell="{ column, record }">
        <Tag v-if="column.key === 'status'" :color="record.status === 'active' ? 'green' : 'default'">
          {{ record.status === 'active' ? '启用' : '停用' }}
        </Tag>
        <template v-else-if="column.key === 'credential'">
          <Tag :color="healthFor(record)?.credentialRefPresent ? 'green' : 'orange'">
            {{ healthFor(record)?.credentialRefPresent ? '已绑定' : '缺失' }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'overallStatus'">
          <Tag :color="healthColor(healthFor(record)?.overallStatus)">
            {{ healthFor(record)?.overallStatus || 'unknown' }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'adapterStatus'">
          <span>
            {{ healthFor(record)?.adapterStatus || 'unknown' }}
            <small v-if="healthFor(record)?.adapterKeys.length" class="ml-1 text-muted-foreground">
              ({{ healthFor(record)?.adapterKeys.join(', ') }})
            </small>
            <small
              v-if="healthFor(record)?.configuredAdapterKeys.length"
              class="ml-1 text-muted-foreground"
            >
              配置型：{{ healthFor(record)?.configuredAdapterKeys.join(', ') }}
            </small>
          </span>
        </template>
        <template v-else-if="column.key === 'providerProbeStatus'">
          <Tag
            :color="healthColor(healthFor(record)?.providerProbeStatus)"
            :title="healthFor(record)?.providerProbeReasonCode || ''"
          >
            {{ healthFor(record)?.providerProbeStatus || 'unknown' }}
          </Tag>
        </template>
        <span v-else-if="column.key === 'accountAuthorizationStatus'">
          {{ healthFor(record)?.accountAuthorizationStatus || 'notEvaluated' }}
        </span>
        <span
          v-else-if="column.key === 'blockedReason'"
          class="text-xs text-muted-foreground"
        >
          {{ healthFor(record)?.blockedReason || '-' }}
        </span>
        <Button
          v-else-if="column.key === 'action'"
          type="link"
          :loading="probingId === record.id"
          @click="probe(record.id)"
        >
          探测
        </Button>
        <Button
          v-if="column.key === 'action' && props.canEdit"
          type="link"
          @click="openEdit(record as PlatformApplication)"
        >
          编辑
        </Button>
      </template>
    </Table>
    <Pagination
      class="text-right"
      :current="page"
      :page-size="20"
      :total="total"
      :show-size-changer="false"
      @change="load"
    />
    <Modal
      v-model:open="editorOpen"
      title="平台接入应用"
      :confirm-loading="saving"
      @ok="submit"
    >
      <div class="grid gap-3">
        <div v-if="editorError" class="text-sm text-red-600">{{ editorError }}</div>
        <label class="grid gap-1">
          平台
          <Select
            v-model:value="form.platformKey"
            :options="platformOptions"
            :disabled="!!form.applicationId"
            show-search
            :filter-option="false"
            @search="loadPlatformOptions"
          />
        </label>
        <label class="grid gap-1">
          应用标识
          <Input v-model:value="form.applicationKey" :disabled="!!form.applicationId" />
        </label>
        <label class="grid gap-1">
          应用名称
          <Input v-model:value="form.applicationName" />
        </label>
        <label class="grid gap-1">
          授权方式
          <Input v-model:value="form.authType" placeholder="oauth2 / appCredential / clientHandoff" />
        </label>
        <label class="grid gap-1">
          凭据引用
          <Input
            :value="textValue(form.credentialRef)"
            placeholder="只填受控引用，不填 Secret"
            @update:value="form.credentialRef = $event || null"
          />
        </label>
        <label class="grid gap-1">
          Scope JSON
          <Input.TextArea v-model:value="form.scopesJson" :rows="2" />
        </label>
        <label class="grid gap-1">
          回调策略
          <Input
            :value="textValue(form.callbackPolicy)"
            @update:value="form.callbackPolicy = $event || null"
          />
        </label>
        <label class="grid gap-1">
          Token 续期策略
          <Input
            :value="textValue(form.tokenRefreshPolicy)"
            @update:value="form.tokenRefreshPolicy = $event || null"
          />
        </label>
        <label class="grid gap-1">
          撤销检测策略
          <Input
            :value="textValue(form.revokePolicy)"
            @update:value="form.revokePolicy = $event || null"
          />
        </label>
        <label class="grid gap-1">
          外部身份映射 JSON
          <Input.TextArea
            :value="textValue(form.externalIdentityMappingJson)"
            :rows="2"
            @update:value="form.externalIdentityMappingJson = $event || null"
          />
        </label>
        <label class="grid gap-1">
          应用/客户端版本
          <Input
            :value="textValue(form.appVersion)"
            @update:value="form.appVersion = $event || null"
          />
        </label>
        <label class="grid gap-1">
          状态
          <Select
            v-model:value="form.status"
            :options="[
              { label: '启用', value: 'active' },
              { label: '停用', value: 'disabled' },
            ]"
          />
        </label>
        <label v-if="form.status === 'disabled'" class="grid gap-1">
          停用原因
          <Input.TextArea
            :value="textValue(form.disabledReason)"
            :rows="2"
            placeholder="说明停用原因，便于诊断和审计"
            @update:value="form.disabledReason = $event || null"
          />
        </label>
        <label class="grid gap-1">
          变更原因
          <Input.TextArea v-model:value="form.reason" :rows="2" />
        </label>
      </div>
    </Modal>
  </div>
</template>
