<script setup lang="ts">
import type {
  AdminChangePreview,
  AdminFieldChange,
} from '#/features/inspiration/api';

import type { TableColumnsType } from 'ant-design-vue';

import { formatAdminTime, formatCount } from '#/features/inspiration/model';
import {
  Alert,
  Descriptions,
  DescriptionsItem,
  Modal,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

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
    title: '确认平台变更',
  },
);

const emit = defineEmits<{
  cancel: [];
  confirm: [];
}>();

const columns: TableColumnsType<AdminFieldChange> = [
  { dataIndex: 'fieldName', key: 'fieldName', title: '字段', width: 160 },
  { dataIndex: 'beforeValue', key: 'beforeValue', title: '变更前' },
  { dataIndex: 'afterValue', key: 'afterValue', title: '变更后' },
  { dataIndex: 'highRisk', key: 'highRisk', title: '风险', width: 88 },
];

function valueOf(value: null | string | undefined) {
  return value === null || value === undefined || value === ''
    ? '未设置'
    : value;
}

function riskColor(value: unknown) {
  if (value === 'high') return 'red';
  if (value === 'medium') return 'orange';
  return 'blue';
}

function riskLabel(value: unknown) {
  if (value === 'high') return '高风险';
  if (value === 'medium') return '中风险';
  if (value === 'low') return '低风险';
  return String(value || '未知');
}
</script>

<template>
  <Modal
    cancel-text="返回修改"
    :confirm-loading="confirmLoading"
    :ok-button-props="{
      disabled: !preview || Boolean(preview.blockingReasonCodes?.length),
    }"
    ok-text="确认提交"
    :open="open"
    :title="title"
    :width="760"
    @cancel="emit('cancel')"
    @ok="emit('confirm')"
  >
    <Space direction="vertical" :size="20" class="w-full py-2">
      <Alert v-if="error" show-icon type="error" :message="error" />

      <template v-if="preview">
        <Alert
          show-icon
          type="info"
          message="提交前请核对字段变化和业务影响"
          description="预览快照过期或对象版本变化后，需要重新生成影响预览。"
        />

        <Descriptions bordered size="small" :column="2">
          <DescriptionsItem label="风险等级">
            <Tag :color="riskColor(preview.riskLevel)">
              {{ riskLabel(preview.riskLevel) }}
            </Tag>
          </DescriptionsItem>
          <DescriptionsItem label="影响渠道">
            {{ formatCount(preview.affectedChannelCount) }}
          </DescriptionsItem>
          <DescriptionsItem label="已有订阅">
            {{ formatCount(preview.affectedSubscriptionCount) }}
          </DescriptionsItem>
          <DescriptionsItem label="影响工作区">
            {{ formatCount(preview.affectedWorkspaceCount) }}
          </DescriptionsItem>
          <DescriptionsItem label="需要后续重建">
            {{ preview.rebuildRequired ? '是' : '否' }}
          </DescriptionsItem>
          <DescriptionsItem label="预览有效期">
            {{ formatAdminTime(preview.expiresTime) }}
          </DescriptionsItem>
        </Descriptions>

        <Alert
          v-if="preview.blockingReasonCodes?.length"
          show-icon
          type="warning"
          message="当前预览存在阻断原因，暂不能提交"
        >
          <template #description>
            <Space wrap>
              <Tag
                v-for="code in preview.blockingReasonCodes"
                :key="code"
                color="orange"
              >
                {{ code }}
              </Tag>
            </Space>
          </template>
        </Alert>

        <Table
          :columns="columns"
          :data-source="preview.changes || []"
          :pagination="false"
          row-key="fieldCode"
          size="small"
          :scroll="{ x: 620 }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'fieldName'">
              <div class="font-medium">{{ record.fieldName }}</div>
              <div class="text-muted-foreground text-xs">
                {{ record.fieldCode }}
              </div>
            </template>
            <template v-else-if="column.key === 'beforeValue'">
              {{ valueOf(record.beforeValue) }}
            </template>
            <template v-else-if="column.key === 'afterValue'">
              <span class="font-medium">{{ valueOf(record.afterValue) }}</span>
            </template>
            <template v-else-if="column.key === 'highRisk'">
              <Tag v-if="record.highRisk" color="red">高风险</Tag>
              <span v-else class="text-muted-foreground">普通</span>
            </template>
          </template>
          <template #emptyText>没有检测到字段变化</template>
        </Table>

        <div class="text-muted-foreground flex flex-wrap gap-4 text-xs">
          <span>预览时间：{{ formatAdminTime(preview.asOfTime) }}</span>
          <span>对象版本：{{ preview.objectVersion }}</span>
        </div>
      </template>

      <div v-else class="text-muted-foreground py-8 text-center text-sm">
        正在生成影响预览…
      </div>
    </Space>
  </Modal>
</template>
