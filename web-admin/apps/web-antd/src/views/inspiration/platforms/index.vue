<script setup lang="ts">
import type {
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '#/features/inspiration/api';

import type { TableColumnsType } from 'ant-design-vue';

import { computed } from 'vue';

import { Page } from '@vben/common-ui';

import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminPlatformListRuntime } from '#/features/inspiration/model/runtime/useAdminPlatformListRuntime';
import {
  Alert,
  Avatar,
  Button,
  Card,
  Col,
  Form,
  FormItem,
  Input,
  Pagination,
  Row,
  Select,
  Space,
  Table,
  Tag,
  message,
} from 'ant-design-vue';
import { Pencil, Plus, RefreshCw, Search } from 'lucide-vue-next';

import PlatformChangePreviewModal from './platform-change-preview-modal.vue';
import PlatformEditorDrawer from './platform-editor-drawer.vue';

const {
  rows,
  total,
  loading,
  error,
  editorOpen,
  editorError,
  editorLoading,
  editorPlatform,
  previewOpen,
  previewLoading,
  previewError,
  preview,
  pendingPayload,
  keyword,
  status,
  region,
  collectMode,
  platformType,
  capabilityFilter,
  sourceScope,
  catalogVisibility,
  issueStatus,
  logoStatus,
  limit,
  offset,
  statusOptions,
  regionOptions,
  modeOptions,
  platformTypeOptions,
  capabilityOptions,
  sourceScopeOptions,
  catalogVisibilityOptions,
  issueStatusOptions,
  logoStatusLabels,
  logoStatusOptions,
  hasFilters,
  load,
  search,
  changePage,
  changeLimit,
  openPlatform,
  openCreate,
  openEdit,
  closeEditor,
  submitPlatform,
  cancelPreview,
  confirmPreview,
} = useAdminPlatformListRuntime();

const columns: TableColumnsType<AdminPlatform> = [
  { dataIndex: 'platformName', key: 'platformName', title: '平台', width: 250 },
  {
    dataIndex: 'lifecycleStatus',
    key: 'lifecycleStatus',
    title: '生命周期',
    width: 104,
  },
  { key: 'capability', title: '能力', width: 220 },
  { dataIndex: 'channelCount', key: 'channelCount', title: '渠道', width: 120 },
  { dataIndex: 'healthStatus', key: 'healthStatus', title: '运行', width: 130 },
  { dataIndex: 'logoStatus', key: 'logoStatus', title: 'Logo', width: 108 },
  { key: 'users', title: '用户', width: 150 },
  {
    dataIndex: 'lastSuccessTime',
    key: 'lastSuccessTime',
    title: '最近成功',
    width: 168,
  },
  { fixed: 'right', key: 'action', title: '操作', width: 130 },
];

const currentPage = computed(
  () => Math.floor(offset.value / Math.max(limit.value, 1)) + 1,
);

function lifecycleColor(value: unknown) {
  if (value === 'active') return 'green';
  if (value === 'disabled') return 'red';
  if (value === 'restricted') return 'volcano';
  return 'orange';
}

function healthColor(value: unknown) {
  if (value === 'healthy' || value === 'normal') return 'green';
  if (value === 'unknown') return 'blue';
  if (value === 'critical' || value === 'failed') return 'red';
  return 'orange';
}

function healthLabel(value: unknown) {
  const labels: Record<string, string> = {
    abnormal: '异常',
    critical: '严重异常',
    degraded: '降级',
    healthy: '正常',
    unknown: '未知',
  };
  const key = String(value || 'unknown');
  return labels[key] || labelOf(key);
}

function logoColor(value: unknown) {
  if (value === 'brand_logo') return 'green';
  if (value === 'missing_logo' || value === 'unavailable_logo') return 'red';
  return 'orange';
}

function toPlatform(record: unknown): AdminPlatform {
  return record as AdminPlatform;
}

function resetFilters() {
  keyword.value = '';
  status.value = '';
  region.value = '';
  collectMode.value = '';
  platformType.value = '';
  capabilityFilter.value = '';
  sourceScope.value = '';
  catalogVisibility.value = '';
  issueStatus.value = '';
  logoStatus.value = '';
  search();
}

function changePagination(page: number, pageSize: number) {
  if (pageSize !== limit.value) {
    changeLimit(pageSize);
    return;
  }
  changePage((page - 1) * pageSize);
}

function showTotal(value: number) {
  return `共 ${formatCount(value)} 个平台`;
}

function changeEditorOpen(open: boolean) {
  if (open) {
    editorOpen.value = true;
  } else {
    closeEditor();
  }
}

async function handleSubmit(
  payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload,
) {
  const creating = !editorPlatform.value;
  await submitPlatform(payload);
  if (creating && !editorOpen.value && !editorError.value) {
    message.success('平台已创建');
  }
}

async function handleConfirmPreview() {
  await confirmPreview();
  if (!previewError.value) {
    previewOpen.value = false;
    preview.value = null;
    pendingPayload.value = null;
    message.success('平台已更新');
  }
}
</script>

<template>
  <Page
    content-class="space-y-4"
    description="平台是用户入口，业务能力和运行状态由所属渠道聚合。"
    title="平台管理"
  >
    <template #extra>
      <Space wrap>
        <Button type="primary" @click="openCreate">
          <template #icon><Plus :size="16" /></template>
          新增平台
        </Button>
        <Button :loading="loading" @click="load">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
      </Space>
    </template>

    <Alert v-if="error" show-icon type="error" :message="error">
      <template #action>
        <Button size="small" @click="load">重新加载</Button>
      </template>
    </Alert>

    <Card title="筛选条件">
      <Form layout="vertical">
        <Row :gutter="16">
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="5">
            <FormItem label="搜索平台">
              <Input
                v-model:value="keyword"
                allow-clear
                placeholder="平台名称、Key 或别名"
                @press-enter="search"
              >
                <template #prefix><Search :size="16" /></template>
              </Input>
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="生命周期">
              <Select v-model:value="status" :options="statusOptions" />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="区域">
              <Select v-model:value="region" :options="regionOptions" />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="平台类型">
              <Select
                v-model:value="platformType"
                :options="platformTypeOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="能力">
              <Select
                v-model:value="capabilityFilter"
                :options="capabilityOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="采集模式">
              <Select v-model:value="collectMode" :options="modeOptions" />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="来源作用域">
              <Select
                v-model:value="sourceScope"
                :options="sourceScopeOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="目录状态">
              <Select
                v-model:value="catalogVisibility"
                :options="catalogVisibilityOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="异常状态">
              <Select
                v-model:value="issueStatus"
                :options="issueStatusOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12" :lg="8" :xl="6" :xxl="4">
            <FormItem label="Logo 状态">
              <Select v-model:value="logoStatus" :options="logoStatusOptions" />
            </FormItem>
          </Col>
          <Col :span="24">
            <Space wrap>
              <Button type="primary" @click="search">查询</Button>
              <Button v-if="hasFilters" @click="resetFilters">重置</Button>
            </Space>
          </Col>
        </Row>
      </Form>
    </Card>

    <Card>
      <template #title>
        <Space>
          <span>平台列表</span>
          <Tag>{{ formatCount(total) }}</Tag>
        </Space>
      </template>

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="false"
        row-key="platformId"
        :scroll="{ x: 1380 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'platformName'">
            <div class="flex min-w-0 items-center gap-3">
              <Avatar
                shape="square"
                :size="42"
                :src="record.logoUrl || undefined"
              >
                {{ record.platformName?.slice(0, 1) }}
              </Avatar>
              <div class="min-w-0">
                <Button
                  class="h-auto max-w-full p-0 text-left"
                  type="link"
                  @click="openPlatform(toPlatform(record))"
                >
                  <span class="truncate font-medium">
                    {{ record.platformName }}
                  </span>
                </Button>
                <div class="text-muted-foreground truncate text-xs">
                  {{ record.platformKey }} ·
                  {{ labelOf(record.platformType) }} ·
                  {{ labelOf(record.region) }}
                </div>
              </div>
            </div>
          </template>
          <template v-else-if="column.key === 'lifecycleStatus'">
            <Tag :color="lifecycleColor(record.lifecycleStatus)">
              {{ labelOf(record.lifecycleStatus) }}
            </Tag>
            <div class="text-muted-foreground mt-1 text-xs">
              {{ record.catalogVisible ? '目录可见' : '目录隐藏' }}
            </div>
          </template>
          <template v-else-if="column.key === 'capability'">
            <Space wrap :size="[4, 4]">
              <Tag
                v-if="Number(record.configuredHotlistChannelCount || 0) > 0"
                color="blue"
              >
                热榜 {{ formatCount(record.configuredHotlistChannelCount) }}
              </Tag>
              <Tag
                v-if="
                  Number(record.configuredSubscriptionChannelCount || 0) > 0
                "
                color="green"
              >
                订阅
                {{ formatCount(record.configuredSubscriptionChannelCount) }}
              </Tag>
              <Tag
                v-if="
                  !Number(record.configuredHotlistChannelCount || 0) &&
                  !Number(record.configuredSubscriptionChannelCount || 0)
                "
              >
                未配置
              </Tag>
            </Space>
            <div class="text-muted-foreground mt-1 text-xs">
              前台可用：热榜
              {{ formatCount(record.availableHotlistChannelCount) }} / 订阅
              {{ formatCount(record.availableSubscriptionChannelCount) }}
            </div>
          </template>
          <template v-else-if="column.key === 'channelCount'">
            <div class="font-medium">
              {{ formatCount(record.channelCount) }}
            </div>
            <div class="text-muted-foreground text-xs">
              可执行 {{ formatCount(record.executableChannelCount) }} · 模板
              {{ formatCount(record.templateChannelCount) }}
            </div>
          </template>
          <template v-else-if="column.key === 'healthStatus'">
            <Tag :color="healthColor(record.healthStatus)">
              {{ healthLabel(record.healthStatus) }}
            </Tag>
            <div class="text-muted-foreground mt-1 text-xs">
              异常渠道 {{ formatCount(record.abnormalChannelCount) }}
            </div>
          </template>
          <template v-else-if="column.key === 'logoStatus'">
            <Tag :color="logoColor(record.logoStatus)">
              {{ logoStatusLabels[record.logoStatus || ''] || '未知' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'users'">
            <div>收藏 {{ formatCount(record.favoriteUserCount) }}</div>
            <div class="text-muted-foreground text-xs">
              订阅 {{ formatCount(record.subscriptionCount) }}
            </div>
          </template>
          <template v-else-if="column.key === 'lastSuccessTime'">
            {{ formatAdminTime(record.lastSuccessTime) }}
          </template>
          <template v-else-if="column.key === 'action'">
            <Space :size="4">
              <Button
                size="small"
                type="link"
                @click.stop="openPlatform(toPlatform(record))"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click.stop="openEdit(toPlatform(record))"
              >
                <template #icon><Pencil :size="14" /></template>
                编辑
              </Button>
            </Space>
          </template>
        </template>
        <template #emptyText>当前筛选没有平台</template>
      </Table>

      <div class="mt-4 flex justify-end">
        <Pagination
          :current="currentPage"
          :page-size="limit"
          :page-size-options="[30, 50, 100]"
          show-size-changer
          :show-total="showTotal"
          :total="total"
          @change="changePagination"
        />
      </div>
    </Card>

    <PlatformEditorDrawer
      :error="editorError"
      :loading="editorLoading"
      :open="editorOpen"
      :platform="editorPlatform"
      @submit="handleSubmit"
      @update:open="changeEditorOpen"
    />
    <PlatformChangePreviewModal
      :confirm-loading="previewLoading"
      :error="previewError"
      :open="previewOpen"
      :preview="preview"
      @cancel="cancelPreview"
      @confirm="handleConfirmPreview"
    />
  </Page>
</template>
