<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import { watch } from 'vue';
import { Page } from '@vben/common-ui';
import {
  Alert,
  Button,
  Table,
  Tabs,
  TabPane,
  Tag,
  Tooltip,
} from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';
import {
  formatAdminText,
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminSettingsRuntime } from '#/features/inspiration/model/runtime/useAdminSettingsRuntime';
import type {
  AdminDependency,
  AdminRetention,
} from '#/features/inspiration/api';
import ConfigEditor from './components/config-editor.vue';
import PolicySettings from './components/policy-settings.vue';
import IndustrySettings from './components/industry-settings.vue';

const {
  activeTab,
  profiles,
  dependencies,
  retention,
  loading,
  error,
  load,
  saving,
  saveError,
  editing,
  editorOpen,
  edit,
  save,
} = useAdminSettingsRuntime();
watch(activeTab, load);

const dependencyColumns: TableColumnsType<AdminDependency> = [
  { title: '依赖', dataIndex: 'dependencyName', width: 180, fixed: 'left' },
  { title: '开关', key: 'enabled', width: 90 },
  { title: '状态', key: 'status', width: 130 },
  { title: '探针', dataIndex: 'probeType', width: 130 },
  { title: '耗时（ms）', dataIndex: 'responseTimeMillis', width: 100 },
  { title: '影响能力', dataIndex: 'affectedCapability', width: 180 },
  { title: '降级路径', dataIndex: 'fallbackCapability', width: 200 },
  { title: '原因', dataIndex: 'reasonCode', width: 200 },
  { title: '检查时间', key: 'checkedTime', width: 190 },
  { title: '有效至', key: 'expiresTime', width: 190 },
];
const retentionColumns: TableColumnsType<AdminRetention> = [
  { title: '数据类型', key: 'dataType', width: 155, fixed: 'left' },
  { title: '保留天数', dataIndex: 'retentionDays', width: 100 },
  { title: '最近清理', key: 'status', width: 110 },
  { title: '最近删除', dataIndex: 'lastCleanupDeletedCount', width: 100 },
  { title: '受保护引用数', key: 'protected', width: 130 },
  { title: '上次清理时间', key: 'lastCleanupTime', width: 190 },
  { title: '下次计划时间', key: 'nextCleanupTime', width: 190 },
  { title: '失败原因', dataIndex: 'lastCleanupReason', width: 230 },
];
const dataLabels: Record<string, string> = {
  channel_item: '渠道内容',
  hotspot_item: '公共热点',
  observation: '观测历史',
  collect_record: '采集记录',
  failure_evidence: '失败证据',
};
function statusColor(status: string) {
  return ['healthy', 'succeeded'].includes(status)
    ? 'green'
    : ['unhealthy', 'failed', 'fault'].includes(status)
      ? 'red'
      : status === 'degraded'
        ? 'orange'
        : undefined;
}
</script>

<template>
  <Page title="系统配置" content-class="min-w-0">
    <template #extra>
      <Tooltip v-if="activeTab !== 'industries'" title="刷新当前页">
        <Button :loading="loading" aria-label="刷新当前页" @click="load"
          ><RefreshCw :size="16"
        /></Button>
      </Tooltip>
    </template>
    <Alert v-if="error" :message="error" type="error" show-icon class="mb-4">
      <template #action
        ><Button :loading="loading" size="small" @click="load"
          >重试</Button
        ></template
      >
    </Alert>
    <div class="min-w-0 bg-background px-4 pb-4">
      <Tabs v-model:active-key="activeTab" :tab-bar-gutter="28">
        <TabPane key="profiles" tab="功能配置">
          <PolicySettings
            :profiles="profiles"
            :loading="loading"
            @edit="edit"
          />
        </TabPane>
        <TabPane key="industries" tab="行业目录">
          <IndustrySettings v-if="activeTab === 'industries'" />
        </TabPane>
        <TabPane key="dependencies" tab="运行依赖">
          <Table
            :columns="dependencyColumns"
            :data-source="dependencies"
            :pagination="false"
            row-key="dependencyKey"
            :scroll="{ x: 1690 }"
            :loading="loading"
          >
            <template #bodyCell="{ column, record, text }">
              <Tag v-if="column.key === 'enabled'">{{
                record.enabled ? '已开启' : '已关闭'
              }}</Tag>
              <Tag
                v-else-if="column.key === 'status'"
                :color="statusColor(record.status)"
                >{{ labelOf(record.status) }}</Tag
              >
              <span
                v-else-if="
                  ['checkedTime', 'expiresTime'].includes(String(column.key))
                "
                >{{ formatAdminTime(record[String(column.key)]) }}</span
              >
              <span v-else>{{ formatAdminText(text) }}</span>
            </template>
          </Table>
        </TabPane>
        <TabPane key="retention" tab="清理记录">
          <Table
            :columns="retentionColumns"
            :data-source="retention"
            :pagination="false"
            row-key="dataType"
            :scroll="{ x: 1205 }"
            :loading="loading"
          >
            <template #bodyCell="{ column, record, text }">
              <span v-if="column.key === 'dataType'">{{
                dataLabels[record.dataType] || record.dataType
              }}</span>
              <Tag
                v-else-if="column.key === 'status'"
                :color="statusColor(record.lastCleanupStatus)"
                >{{ labelOf(record.lastCleanupStatus, '未知') }}</Tag
              >
              <span v-else-if="column.key === 'protected'">{{
                record.protectedReferenceCount == null
                  ? '未统计'
                  : formatCount(record.protectedReferenceCount)
              }}</span>
              <span
                v-else-if="
                  ['lastCleanupTime', 'nextCleanupTime'].includes(
                    String(column.key),
                  )
                "
                >{{ formatAdminTime(record[String(column.key)]) }}</span
              >
              <span v-else>{{ formatAdminText(text) }}</span>
            </template>
          </Table>
        </TabPane>
      </Tabs>
    </div>
    <ConfigEditor
      v-model:open="editorOpen"
      :profile="editing"
      :saving="saving"
      :error="saveError"
      @submit="save"
    />
  </Page>
</template>
