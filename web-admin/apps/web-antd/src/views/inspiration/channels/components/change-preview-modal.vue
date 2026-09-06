<script setup lang="ts">
import { computed } from 'vue';

import {
  Alert,
  Descriptions,
  DescriptionsItem,
  Modal,
  Table,
  Tag,
} from 'ant-design-vue';

import type { AdminChangePreview } from '#/features/inspiration/api';
import { formatAdminTime, labelOf } from '#/features/inspiration/model';

const props = withDefaults(
  defineProps<{
    confirmLoading?: boolean;
    error?: string;
    open: boolean;
    preview?: AdminChangePreview | null;
    title?: string;
  }>(),
  {
    confirmLoading: false,
    error: '',
    preview: null,
    title: '确认变更影响',
  },
);

const emit = defineEmits<{
  cancel: [];
  confirm: [];
  'update:open': [boolean];
}>();

const columns = [
  { dataIndex: 'fieldName', key: 'fieldName', title: '字段', width: 190 },
  { dataIndex: 'beforeValue', key: 'beforeValue', title: '变更前', width: 260 },
  { dataIndex: 'afterValue', key: 'afterValue', title: '变更后', width: 260 },
  { dataIndex: 'highRisk', key: 'highRisk', title: '风险', width: 90 },
];

const blocked = computed(() =>
  Boolean(props.preview?.blockingReasonCodes?.length),
);

function displayValue(value: null | string | undefined) {
  return value === null || value === undefined || value === ''
    ? '未设置'
    : value;
}

function close() {
  emit('cancel');
  emit('update:open', false);
}
</script>

<template>
  <Modal
    :confirm-loading="confirmLoading"
    :destroy-on-close="true"
    :mask-closable="false"
    ok-text="确认提交"
    :ok-button-props="{ disabled: !preview || blocked }"
    :open="open"
    :title="title"
    width="880px"
    :body-style="{ maxHeight: '70vh', overflowY: 'auto' }"
    @cancel="close"
    @ok="emit('confirm')"
  >
    <div class="space-y-4 py-2">
      <Alert v-if="error" :message="error" show-icon type="error" />

      <template v-if="preview">
        <Alert
          description="提交只会使用当前服务端预览快照；对象版本或影响范围变化后需要重新预览。"
          message="请核对字段变化、用户影响和后续任务"
          show-icon
          type="info"
        />

        <Descriptions bordered :column="{ xs: 1, sm: 2 }" size="small">
          <DescriptionsItem label="风险等级">
            <Tag
              :color="
                preview.riskLevel === 'high'
                  ? 'red'
                  : preview.riskLevel === 'medium'
                    ? 'orange'
                    : 'blue'
              "
            >
              {{ labelOf(preview.riskLevel) }}
            </Tag>
          </DescriptionsItem>
          <DescriptionsItem label="影响渠道">
            {{ preview.affectedChannelCount ?? '未知' }}
          </DescriptionsItem>
          <DescriptionsItem label="已有订阅">
            {{ preview.affectedSubscriptionCount ?? '未知' }}
          </DescriptionsItem>
          <DescriptionsItem label="需要重建">
            {{ preview.rebuildRequired ? '是' : '否' }}
          </DescriptionsItem>
          <DescriptionsItem label="影响工作区">{{
            preview.affectedWorkspaceCount ?? '未知'
          }}</DescriptionsItem>
          <DescriptionsItem
            v-if="preview.historyPreserved !== undefined"
            label="历史内容"
            >{{
              preview.historyPreserved ? '保留内容及已读状态' : '将发生变化'
            }}</DescriptionsItem
          >
          <DescriptionsItem
            v-if="preview.cursorReset !== undefined"
            label="采集游标"
            >{{ preview.cursorReset ? '清空' : '保留' }}</DescriptionsItem
          >
          <DescriptionsItem
            v-if="preview.reschedule !== undefined"
            label="后续调度"
            >{{
              preview.reschedule
                ? '设置为到期，按治理状态和采集策略执行'
                : '保持现有调度'
            }}</DescriptionsItem
          >
          <DescriptionsItem
            v-if="preview.affectedInstanceCount"
            label="已有实例"
            >{{
              preview.affectedInstanceCount
            }}
            个，配置与版本保持不变</DescriptionsItem
          >
          <DescriptionsItem label="预览时间">
            {{ formatAdminTime(preview.asOfTime) }}
          </DescriptionsItem>
          <DescriptionsItem label="有效期至">
            {{ formatAdminTime(preview.expiresTime) }}
          </DescriptionsItem>
        </Descriptions>
        <Table
          v-if="preview.serviceChanges?.length"
          :columns="columns.filter((column) => column.key !== 'highRisk')"
          :data-source="preview.serviceChanges"
          :pagination="false"
          :scroll="{ x: 710 }"
          row-key="fieldCode"
          size="small"
        >
          <template #bodyCell="{ column, text }">
            <span class="whitespace-pre-wrap break-words">{{
              column.key === 'beforeValue' || column.key === 'afterValue'
                ? text === 'none'
                  ? '可用'
                  : labelOf(text)
                : text
            }}</span>
          </template>
        </Table>

        <Alert
          v-if="blocked"
          message="当前预览存在阻断原因，不能直接提交。"
          show-icon
          type="warning"
        >
          <template #description>
            <div class="flex flex-wrap gap-2 pt-2">
              <Tag
                v-for="code in preview.blockingReasonCodes"
                :key="code"
                color="orange"
              >
                {{ code }}
              </Tag>
            </div>
          </template>
        </Alert>

        <Table
          :columns="columns"
          :data-source="preview.changes || []"
          :pagination="false"
          :scroll="{ x: 800 }"
          row-key="fieldCode"
          size="small"
        >
          <template #emptyText>没有检测到字段变化</template>
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'fieldName'">
              <div class="font-medium">{{ record.fieldName }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.fieldCode }}
              </div>
            </template>
            <template v-else-if="column.key === 'beforeValue'">
              <span class="whitespace-pre-wrap break-all">{{
                displayValue(record.beforeValue)
              }}</span>
            </template>
            <template v-else-if="column.key === 'afterValue'">
              <span class="whitespace-pre-wrap break-all">{{
                displayValue(record.afterValue)
              }}</span>
            </template>
            <template v-else-if="column.key === 'highRisk'">
              <Tag v-if="record.highRisk" color="red">高风险</Tag>
              <span v-else>-</span>
            </template>
          </template>
        </Table>
      </template>

      <div v-else-if="!error" class="py-10 text-center text-muted-foreground">
        正在生成影响预览…
      </div>
    </div>
  </Modal>
</template>
