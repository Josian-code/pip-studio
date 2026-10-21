<script setup lang="ts">
import type {
  AdminAccountConnectionParameters,
  AdminAccountConnectionState,
} from '../api/account-admin-detail.types';
import { computed } from 'vue';
import { Alert, Descriptions, Tooltip } from 'ant-design-vue';
import { CircleHelp } from 'lucide-vue-next';
import { formatDateTime } from '@vben/utils';
import { adminAccountAuthLabel } from '../config/platform-account-admin.constant';
import {
  accountConnectionParameterLines,
  accountConnectionParameterMethod,
} from '../lib/account-connection-summary';
const props = defineProps<{
  parameters: AdminAccountConnectionParameters | null;
  connection: AdminAccountConnectionState | null;
}>();
const method = computed(() =>
  accountConnectionParameterMethod(props.parameters),
);
const lines = computed(() =>
  accountConnectionParameterLines(props.parameters).filter(
    (line) =>
      method.value?.fields.find((field) => field.key === line.key)
        ?.valueOwner !== 'systemApplication',
  ),
);
</script>
<template>
  <section class="border-t border-border pt-5">
    <h3 class="mb-4 flex items-center gap-2 text-base font-semibold">
      平台连接
      <Tooltip
        title="账号参数和授权由所属用户维护，后台查看连接方式与配置状态。密钥不展示；连接状态取最近记录，不代表实时发布结果。"
        ><button
          type="button"
          aria-label="平台连接说明"
          class="inline-flex text-muted-foreground"
        >
          <CircleHelp :size="15" /></button
      ></Tooltip>
    </h3>
    <Alert
      v-if="parameters?.definitionChanged"
      class="mb-4"
      type="warning"
      show-icon
      :message="
        method
          ? '平台对接方式已更新，需用户重新确认配置。'
          : '原对接定义无法核实，需用户重新配置连接。'
      "
    />
    <Descriptions :column="{ xs: 1, md: 2 }">
      <Descriptions.Item label="连接方式">{{
        method?.displayName || '尚未配置'
      }}</Descriptions.Item>
      <Descriptions.Item v-if="connection" label="连接状态">{{
        adminAccountAuthLabel(connection.account.authStatus)
      }}</Descriptions.Item>
      <Descriptions.Item v-if="connection?.verifiedAt" label="最近检测">{{
        formatDateTime(connection.verifiedAt)
      }}</Descriptions.Item>
      <Descriptions.Item
        v-if="connection?.account.authExpiresAt"
        label="授权到期"
        >{{
          formatDateTime(connection.account.authExpiresAt)
        }}</Descriptions.Item
      >
      <Descriptions.Item
        v-for="line in lines"
        :key="line.key"
        :label="line.label"
        ><span class="break-all">{{
          line.secret && line.value === '已保存'
            ? '已配置 · 已隐藏'
            : line.value
        }}</span></Descriptions.Item
      >
    </Descriptions>
  </section>
</template>
