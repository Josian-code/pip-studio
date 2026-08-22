<script setup lang="ts">
import type {
  AdminAudit,
  AdminChannel,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '#/features/inspiration/api';

import type { TableColumnsType } from 'ant-design-vue';

import { computed, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import { listAdminAudit } from '#/features/inspiration/api';
import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminPlatformDetailRuntime } from '#/features/inspiration/model/runtime/useAdminPlatformDetailRuntime';
import { getPipAssetUrl } from '#/lib/pip-entry';
import {
  Alert,
  Avatar,
  Button,
  Card,
  Col,
  Descriptions,
  DescriptionsItem,
  Empty,
  Pagination,
  Row,
  Skeleton,
  Space,
  Statistic,
  Table,
  TabPane,
  Tabs,
  Tag,
  message,
} from 'ant-design-vue';
import { ArrowLeft, ExternalLink, Pencil, RefreshCw } from 'lucide-vue-next';

import PlatformChangePreviewModal from './platform-change-preview-modal.vue';
import PlatformEditorDrawer from './platform-editor-drawer.vue';

const {
  route,
  router,
  platformKey,
  platform,
  channels,
  channelTotal,
  channelOffset,
  channelLimit,
  runSummary,
  userSummary,
  loading,
  error,
  editorOpen,
  editorError,
  editorLoading,
  previewOpen,
  previewLoading,
  previewError,
  preview,
  pendingPayload,
  capability,
  openChannel,
  summaryValue,
  openEdit,
  submitPlatform,
  cancelPreview,
  confirmPreview,
  load,
  changeChannelPage,
} = useAdminPlatformDetailRuntime();

const activeTab = ref('overview');
const auditRows = ref<AdminAudit[]>([]);
const auditTotal = ref(0);
const auditPage = ref(1);
const auditPageSize = ref(30);
const auditLoading = ref(false);
const auditError = ref('');
const auditLoaded = ref(false);

const channelColumns: TableColumnsType<AdminChannel> = [
  { dataIndex: 'channelName', key: 'channelName', title: '渠道', width: 250 },
  { key: 'capability', title: '能力', width: 116 },
  {
    dataIndex: 'collectMode',
    key: 'collectMode',
    title: '采集模式',
    width: 100,
  },
  {
    dataIndex: 'lifecycleStatus',
    key: 'lifecycleStatus',
    title: '生命周期',
    width: 110,
  },
  {
    dataIndex: 'collectable',
    key: 'collectable',
    title: '执行状态',
    width: 104,
  },
  {
    dataIndex: 'lastSuccessTime',
    key: 'lastSuccessTime',
    title: '最近成功',
    width: 168,
  },
  { fixed: 'right', key: 'action', title: '操作', width: 82 },
];

const auditColumns: TableColumnsType<AdminAudit> = [
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 168 },
  {
    dataIndex: 'operatorUserId',
    key: 'operatorUserId',
    title: '操作人',
    width: 110,
  },
  { dataIndex: 'action', key: 'action', title: '操作', width: 150 },
  { dataIndex: 'beforeStatus', key: 'status', title: '状态变化', width: 180 },
  { dataIndex: 'result', key: 'result', title: '结果', width: 100 },
  { dataIndex: 'summaryJson', key: 'summaryJson', title: '摘要' },
];

const channelPage = computed(
  () => Math.floor(channelOffset.value / channelLimit) + 1,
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

function resultColor(value: unknown) {
  if (value === 'success' || value === 'succeeded') return 'green';
  if (value === 'failed') return 'red';
  if (value === 'partial_failed') return 'orange';
  return 'blue';
}

function auditSummary(value: null | string | undefined) {
  if (!value) return '-';
  try {
    const parsed = JSON.parse(value) as unknown;
    return typeof parsed === 'string' ? parsed : JSON.stringify(parsed);
  } catch {
    return value;
  }
}

function platformLogoUrl(value: null | string | undefined) {
  return getPipAssetUrl(value, import.meta.env.BASE_URL);
}

function toChannel(record: unknown): AdminChannel {
  return record as AdminChannel;
}

function goBack() {
  void router.push({
    path: '/admin/inspiration/news/platforms',
    query: route.query,
  });
}

function changeChannelPagination(page: number) {
  changeChannelPage((page - 1) * channelLimit);
}

async function loadAudits() {
  if (!platform.value) return;
  auditLoading.value = true;
  auditError.value = '';
  try {
    const result = await listAdminAudit({
      limit: auditPageSize.value,
      offset: (auditPage.value - 1) * auditPageSize.value,
      resourceId: platform.value.platformId,
      resourceType: 'inspiration_platform',
    });
    auditRows.value = result.records || [];
    auditTotal.value = result.totalCount || 0;
    auditLoaded.value = true;
  } catch (reason) {
    auditError.value =
      reason instanceof Error ? reason.message : '平台变更记录加载失败';
  } finally {
    auditLoading.value = false;
  }
}

function changeTab(key: number | string) {
  activeTab.value = String(key);
  if (activeTab.value === 'audit' && !auditLoaded.value) {
    void loadAudits();
  }
}

function changeAuditPagination(page: number, pageSize: number) {
  if (pageSize !== auditPageSize.value) {
    auditPageSize.value = pageSize;
    auditPage.value = 1;
  } else {
    auditPage.value = page;
  }
  void loadAudits();
}

function changeEditorOpen(open: boolean) {
  if (!editorLoading.value) {
    editorOpen.value = open;
  }
}

async function handleSubmit(
  payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload,
) {
  await submitPlatform(payload);
}

async function handleConfirmPreview() {
  await confirmPreview();
  if (!previewError.value) {
    previewOpen.value = false;
    preview.value = null;
    pendingPayload.value = null;
    auditLoaded.value = false;
    if (activeTab.value === 'audit') {
      await loadAudits();
    }
    message.success('平台已更新');
  }
}

watch(
  () => platform.value?.platformId,
  () => {
    auditLoaded.value = false;
    auditRows.value = [];
    auditPage.value = 1;
    if (activeTab.value === 'audit' && platform.value) {
      void loadAudits();
    }
  },
);
</script>

<template>
  <Page
    content-class="space-y-4"
    :description="`${platform?.platformKey || platformKey} · 平台主数据、所属渠道、运行和用户数据`"
    :title="platform?.platformName || platformKey || '平台详情'"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回平台管理
        </Button>
        <Button :disabled="!platform" @click="openEdit">
          <template #icon><Pencil :size="16" /></template>
          编辑平台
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

    <Card v-if="loading && !platform">
      <Skeleton active />
    </Card>

    <Card v-else-if="!platform">
      <Empty description="没有找到该平台">
        <Button type="primary" @click="goBack">返回平台管理</Button>
      </Empty>
    </Card>

    <Card v-else>
      <Tabs v-model:active-key="activeTab" @change="changeTab">
        <TabPane key="overview" tab="概览">
          <div class="space-y-6 py-1">
            <section>
              <div class="mb-4 text-base font-semibold">品牌资料</div>
              <div class="flex flex-col gap-5 sm:flex-row sm:items-start">
                <div class="flex min-w-52 items-center gap-3">
                  <Avatar
                    shape="square"
                    :size="64"
                    :src="platformLogoUrl(platform.logoUrl) || undefined"
                  >
                    {{ platform.platformName.slice(0, 1) }}
                  </Avatar>
                  <div class="min-w-0">
                    <div class="truncate text-base font-semibold">
                      {{ platform.platformName }}
                    </div>
                    <div
                      class="mt-1 truncate font-mono text-xs text-muted-foreground"
                    >
                      {{ platform.platformKey }}
                    </div>
                  </div>
                </div>
                <Descriptions
                  class="min-w-0 flex-1"
                  size="small"
                  :column="{ xs: 1, sm: 2 }"
                >
                  <DescriptionsItem label="平台类型">
                    {{ labelOf(platform.platformType) }}
                  </DescriptionsItem>
                  <DescriptionsItem label="平台 Logo">
                    {{ labelOf(platform.logoStatus, '状态未知') }}
                  </DescriptionsItem>
                  <DescriptionsItem label="平台官网">
                    <Button
                      v-if="platform.homeUrl"
                      class="h-auto p-0"
                      :href="platform.homeUrl"
                      target="_blank"
                      type="link"
                    >
                      打开官网
                      <ExternalLink :size="14" />
                    </Button>
                    <span v-else>未设置</span>
                  </DescriptionsItem>
                  <DescriptionsItem label="平台别名">
                    <Space v-if="platform.aliases?.length" wrap :size="4">
                      <Tag v-for="alias in platform.aliases" :key="alias">
                        {{ alias }}
                      </Tag>
                    </Space>
                    <span v-else>未设置</span>
                  </DescriptionsItem>
                </Descriptions>
              </div>
            </section>

            <section class="border-t pt-5">
              <div class="mb-4 text-base font-semibold">默认设置</div>
              <Descriptions size="small" :column="{ xs: 1, sm: 3 }">
                <DescriptionsItem label="默认区域">
                  {{ labelOf(platform.defaultRegion) }}
                </DescriptionsItem>
                <DescriptionsItem label="默认语言">
                  {{ platform.defaultLanguage || '未设置' }}
                </DescriptionsItem>
                <DescriptionsItem label="默认时区">
                  {{ platform.defaultTimezone || '未设置' }}
                </DescriptionsItem>
              </Descriptions>
            </section>

            <section class="border-t pt-5">
              <div class="mb-4 text-base font-semibold">平台治理</div>
              <Descriptions size="small" :column="{ xs: 1, sm: 2, lg: 4 }">
                <DescriptionsItem label="平台生命周期">
                  <Tag :color="lifecycleColor(platform.lifecycleStatus)">
                    {{ labelOf(platform.lifecycleStatus) }}
                  </Tag>
                </DescriptionsItem>
                <DescriptionsItem label="前台目录入口">
                  <Tag :color="platform.catalogVisible ? 'blue' : 'default'">
                    {{ platform.catalogVisible ? '目录可见' : '目录隐藏' }}
                  </Tag>
                </DescriptionsItem>
                <DescriptionsItem label="平台热度权重">
                  {{ platform.heatWeight ?? '未设置' }}
                </DescriptionsItem>
                <DescriptionsItem label="目录排序值">
                  {{ platform.sortWeight ?? '未设置' }}
                </DescriptionsItem>
                <DescriptionsItem label="最后修改时间">
                  {{ formatAdminTime(platform.updateTime) }}
                </DescriptionsItem>
              </Descriptions>
            </section>

            <section class="border-t pt-5">
              <div class="mb-4 text-base font-semibold">渠道摘要</div>
              <Row :gutter="[24, 16]">
                <Col :xs="12" :md="6">
                  <Statistic
                    title="渠道总数"
                    :value="platform.channelCount || 0"
                  />
                  <div class="mt-1 text-xs text-muted-foreground">
                    模板 {{ formatCount(platform.templateChannelCount) }}
                  </div>
                </Col>
                <Col :xs="12" :md="6">
                  <Statistic
                    title="可执行渠道"
                    :value="platform.executableChannelCount || 0"
                  />
                  <div class="mt-1 text-xs text-muted-foreground">
                    异常 {{ formatCount(platform.abnormalChannelCount) }}
                  </div>
                </Col>
                <Col :xs="12" :md="6">
                  <Statistic
                    title="可用热榜渠道"
                    :value="platform.availableHotlistChannelCount || 0"
                  />
                  <div class="mt-1 text-xs text-muted-foreground">
                    已配置
                    {{ formatCount(platform.configuredHotlistChannelCount) }}
                  </div>
                </Col>
                <Col :xs="12" :md="6">
                  <Statistic
                    title="可用订阅渠道"
                    :value="platform.availableSubscriptionChannelCount || 0"
                  />
                  <div class="mt-1 text-xs text-muted-foreground">
                    已配置
                    {{
                      formatCount(platform.configuredSubscriptionChannelCount)
                    }}
                  </div>
                </Col>
              </Row>
            </section>
          </div>
        </TabPane>

        <TabPane key="channels" tab="渠道">
          <Table
            :columns="channelColumns"
            :data-source="channels"
            :loading="loading"
            :pagination="false"
            row-key="channelId"
            :scroll="{ x: 1040 }"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'channelName'">
                <Button
                  class="h-auto max-w-full p-0 text-left"
                  type="link"
                  @click="openChannel(toChannel(record))"
                >
                  <span class="truncate font-medium">{{
                    record.channelName
                  }}</span>
                </Button>
                <div class="text-muted-foreground truncate text-xs">
                  {{ record.channelKey }} · {{ labelOf(record.sourceScope) }}
                </div>
              </template>
              <template v-else-if="column.key === 'capability'">
                <Tag
                  :color="
                    record.hotlistEnabled && record.subscriptionEnabled
                      ? 'purple'
                      : record.hotlistEnabled
                        ? 'blue'
                        : record.subscriptionEnabled
                          ? 'green'
                          : 'default'
                  "
                >
                  {{ capability(toChannel(record)) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'collectMode'">
                {{ labelOf(record.collectMode) }}
              </template>
              <template v-else-if="column.key === 'lifecycleStatus'">
                <Tag :color="lifecycleColor(record.lifecycleStatus)">
                  {{ labelOf(record.lifecycleStatus) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'collectable'">
                <Tag :color="record.collectable ? 'green' : 'orange'">
                  {{ record.collectable ? '可执行' : '已阻断' }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'lastSuccessTime'">
                {{ formatAdminTime(record.lastSuccessTime) }}
              </template>
              <template v-else-if="column.key === 'action'">
                <Button
                  size="small"
                  type="link"
                  @click="openChannel(toChannel(record))"
                >
                  详情
                </Button>
              </template>
            </template>
            <template #emptyText>该平台暂无渠道</template>
          </Table>
          <div class="mt-4 flex justify-end">
            <Pagination
              :current="channelPage"
              :page-size="channelLimit"
              :total="channelTotal"
              @change="changeChannelPagination"
            />
          </div>
        </TabPane>

        <TabPane key="run" tab="运行与质量">
          <Space direction="vertical" :size="16" class="w-full">
            <Row :gutter="[16, 16]">
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="可执行渠道"
                    :value="
                      formatCount(
                        summaryValue(runSummary, 'collectableChannelCount') ??
                          platform.collectableChannelCount,
                      )
                    "
                  />
                </Card>
              </Col>
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="异常渠道"
                    :value="
                      formatCount(
                        summaryValue(runSummary, 'abnormalChannelCount') ??
                          platform.abnormalChannelCount,
                      )
                    "
                  />
                </Card>
              </Col>
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="活跃热点"
                    :value="formatCount(platform.activeHotspotCount)"
                  />
                </Card>
              </Col>
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="开放风险"
                    :value="formatCount(platform.openRiskCount)"
                  />
                </Card>
              </Col>
            </Row>

            <Card size="small" title="运行事实">
              <Descriptions
                bordered
                size="small"
                :column="{ xs: 1, sm: 2, xl: 3 }"
              >
                <DescriptionsItem label="健康状态">
                  <Tag
                    :color="
                      healthColor(
                        summaryValue(runSummary, 'healthStatus') ||
                          platform.healthStatus,
                      )
                    "
                  >
                    {{
                      healthLabel(
                        summaryValue(runSummary, 'healthStatus') ||
                          platform.healthStatus,
                      )
                    }}
                  </Tag>
                </DescriptionsItem>
                <DescriptionsItem label="采集状态">
                  {{
                    labelOf(
                      summaryValue(runSummary, 'collectionStatus') ||
                        platform.collectionStatus,
                    )
                  }}
                </DescriptionsItem>
                <DescriptionsItem label="最近任务">
                  {{
                    labelOf(
                      summaryValue(runSummary, 'lastRunStatus') ||
                        platform.lastRunStatus,
                    )
                  }}
                </DescriptionsItem>
                <DescriptionsItem label="最近任务完成">
                  {{
                    formatAdminTime(
                      summaryValue(runSummary, 'lastRunFinishedTime') ||
                        platform.lastRunFinishedTime,
                    )
                  }}
                </DescriptionsItem>
                <DescriptionsItem label="最近成功">
                  {{
                    formatAdminTime(
                      summaryValue(runSummary, 'lastSuccessTime') ||
                        platform.lastSuccessTime,
                    )
                  }}
                </DescriptionsItem>
                <DescriptionsItem label="下次采集">
                  {{
                    formatAdminTime(
                      summaryValue(runSummary, 'nextCollectTime') ||
                        platform.nextCollectTime,
                    )
                  }}
                </DescriptionsItem>
                <DescriptionsItem label="质量等级">
                  {{ labelOf(platform.qualityLevel) }}
                </DescriptionsItem>
                <DescriptionsItem label="质量评分">
                  {{ platform.qualityScore ?? '未知' }}
                </DescriptionsItem>
                <DescriptionsItem label="统计时间">
                  {{ formatAdminTime(summaryValue(runSummary, 'asOfTime')) }}
                </DescriptionsItem>
              </Descriptions>
            </Card>

            <Alert
              v-if="
                summaryValue(runSummary, 'latestErrorCode') ||
                platform.latestErrorCode
              "
              show-icon
              type="warning"
              :message="
                String(
                  summaryValue(runSummary, 'latestErrorCode') ||
                    platform.latestErrorCode,
                )
              "
              :description="
                String(
                  summaryValue(runSummary, 'latestErrorMessage') ||
                    platform.latestErrorMessage ||
                    '未返回错误摘要',
                )
              "
            />
          </Space>
        </TabPane>

        <TabPane key="users" tab="用户数据">
          <Space direction="vertical" :size="16" class="w-full">
            <Row :gutter="[16, 16]">
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="收藏用户"
                    :value="
                      formatCount(
                        summaryValue(userSummary, 'favoriteUserCount') ??
                          platform.favoriteUserCount,
                      )
                    "
                  />
                </Card>
              </Col>
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="收藏工作区"
                    :value="
                      formatCount(
                        summaryValue(userSummary, 'favoriteWorkspaceCount') ??
                          platform.favoriteWorkspaceCount,
                      )
                    "
                  />
                </Card>
              </Col>
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="渠道订阅"
                    :value="
                      formatCount(
                        summaryValue(userSummary, 'subscriptionCount') ??
                          platform.subscriptionCount,
                      )
                    "
                  />
                </Card>
              </Col>
              <Col :xs="12" :lg="6">
                <Card size="small">
                  <Statistic
                    title="订阅工作区"
                    :value="
                      formatCount(
                        summaryValue(
                          userSummary,
                          'subscriptionWorkspaceCount',
                        ) ?? platform.subscriptionWorkspaceCount,
                      )
                    "
                  />
                </Card>
              </Col>
            </Row>
            <Alert
              show-icon
              type="info"
              message="用户数据按平台聚合展示"
              :description="`统计时间：${formatAdminTime(summaryValue(userSummary, 'asOfTime'))}。当前页面不展示具体用户身份。`"
            />
          </Space>
        </TabPane>

        <TabPane key="audit" tab="变更记录">
          <Alert
            v-if="auditError"
            class="mb-4"
            show-icon
            type="error"
            :message="auditError"
          >
            <template #action>
              <Button size="small" @click="loadAudits">重新加载</Button>
            </template>
          </Alert>
          <Table
            :columns="auditColumns"
            :data-source="auditRows"
            :loading="auditLoading"
            :pagination="false"
            row-key="auditId"
            :scroll="{ x: 1040 }"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'createTime'">
                {{ formatAdminTime(record.createTime) }}
              </template>
              <template v-else-if="column.key === 'operatorUserId'">
                {{
                  record.operatorUserId ? `#${record.operatorUserId}` : '系统'
                }}
              </template>
              <template v-else-if="column.key === 'action'">
                {{ labelOf(record.action) }}
              </template>
              <template v-else-if="column.key === 'status'">
                {{ labelOf(record.beforeStatus, '未记录') }}
                <span class="text-muted-foreground px-1">→</span>
                {{ labelOf(record.afterStatus, '未记录') }}
              </template>
              <template v-else-if="column.key === 'result'">
                <Tag :color="resultColor(record.result)">
                  {{ labelOf(record.result) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'summaryJson'">
                <span class="line-clamp-2 break-all">
                  {{ auditSummary(record.summaryJson) }}
                </span>
              </template>
            </template>
            <template #emptyText>暂无平台变更记录</template>
          </Table>
          <div class="mt-4 flex justify-end">
            <Pagination
              :current="auditPage"
              :page-size="auditPageSize"
              :page-size-options="[30, 50, 100]"
              show-size-changer
              :total="auditTotal"
              @change="changeAuditPagination"
            />
          </div>
        </TabPane>
      </Tabs>
    </Card>

    <PlatformEditorDrawer
      :error="editorError"
      :loading="editorLoading"
      :open="editorOpen"
      :platform="platform"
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
