<script setup lang="ts">
import { computed } from 'vue';

import { Page } from '@vben/common-ui';

import type { TableColumnsType } from 'ant-design-vue';
import {
  Alert,
  Button,
  Card,
  Checkbox,
  Col,
  Descriptions,
  DescriptionsItem,
  Input,
  Modal,
  Pagination,
  Row,
  Select,
  Space,
  Switch,
  Table,
  Tag,
} from 'ant-design-vue';
import { Layers3, Pencil, Plus, RefreshCw, Search } from 'lucide-vue-next';

import type { AdminChannel } from '#/features/inspiration/api';
import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminChannelListRuntime } from '#/features/inspiration/model/runtime/useAdminChannelListRuntime';

import ChangePreviewModal from './components/change-preview-modal.vue';
import ChannelEditor from './components/channel-editor.vue';
import PlatformPicker from './components/platform-picker.vue';

const {
  batchAction,
  batchActionLabel,
  batchActionOptions,
  batchCanSubmit,
  batchCatalog,
  batchError,
  batchFollowable,
  batchHotlistEnabled,
  batchJobId,
  batchLoading,
  batchNotice,
  batchOpen,
  batchPlatformId,
  batchPreview,
  batchReason,
  batchStage,
  batchSubscriptionEnabled,
  batchVisible,
  cancelPreview,
  capability,
  capabilityFilter,
  capabilityOptions,
  catalogOptions,
  catalogVisibility,
  catalogVisibilityOptions,
  changeLimit,
  changePage,
  clearSelection,
  closeBatch,
  collectMode,
  complianceStatus,
  complianceStatusOptions,
  configStatus,
  configStatusOptions,
  confirmPreview,
  editorChannel,
  editorError,
  editorLoading,
  editorOpen,
  entryType,
  entryTypeOptions,
  error,
  followable,
  hasFilters,
  hasSelection,
  inspirationType,
  inspirationTypeOptions,
  issueStatus,
  issueStatusOptions,
  keyword,
  limit,
  load,
  loading,
  manualRequired,
  modeOptions,
  offset,
  openBatch,
  openBatchJob,
  openChannel,
  openCreate,
  openEdit,
  pageSizes,
  platformKey,
  preview,
  previewBatch,
  previewEligibleCount,
  previewError,
  previewLoading,
  previewOpen,
  rows,
  search,
  selectedCount,
  selectedRowKeys,
  selectionMode,
  selectAllFiltered,
  sourceScope,
  sourceScopeOptions,
  status,
  statusOptions,
  submitBatch,
  submitChannel,
  total,
  updateSelectedRows,
  yesNoOptions,
} = useAdminChannelListRuntime();

const tableColumns: TableColumnsType<AdminChannel> = [
  { key: 'channel', title: '渠道', width: 260 },
  { dataIndex: 'platformName', key: 'platform', title: '平台', width: 180 },
  { key: 'capability', title: '能力', width: 110 },
  { dataIndex: 'collectMode', key: 'collectMode', title: '采集', width: 100 },
  {
    dataIndex: 'lifecycleStatus',
    key: 'lifecycleStatus',
    title: '生命周期',
    width: 110,
  },
  { dataIndex: 'collectable', key: 'collectable', title: '执行', width: 120 },
  {
    dataIndex: 'lastSuccessTime',
    key: 'lastSuccessTime',
    title: '最近成功',
    width: 170,
  },
  { fixed: 'right', key: 'action', title: '操作', width: 130 },
];

const currentPage = computed(() => Math.floor(offset.value / limit.value) + 1);
const rowSelection = computed(() => ({
  onChange: (keys: Array<number | string>) => updateSelectedRows(keys),
  selectedRowKeys: selectedRowKeys.value,
}));

function lifecycleColor(value: null | string | undefined) {
  if (value === 'active') return 'green';
  if (value === 'disabled' || value === 'blocked') return 'red';
  if (value === 'candidate') return 'blue';
  return 'orange';
}

function capabilityColor(record: {
  hotlistEnabled?: boolean;
  subscriptionEnabled?: boolean;
}) {
  if (record.hotlistEnabled && record.subscriptionEnabled) return 'purple';
  if (record.hotlistEnabled) return 'blue';
  if (record.subscriptionEnabled) return 'green';
  return 'default';
}

function openChannelRecord(record: Record<string, unknown>) {
  openChannel(record as unknown as AdminChannel);
}

function openEditRecord(record: Record<string, unknown>) {
  openEdit(record as unknown as AdminChannel);
}

function resetFilters() {
  keyword.value = '';
  platformKey.value = '';
  status.value = '';
  collectMode.value = '';
  capabilityFilter.value = '';
  sourceScope.value = '';
  entryType.value = '';
  inspirationType.value = '';
  catalogVisibility.value = '';
  followable.value = '';
  configStatus.value = '';
  complianceStatus.value = '';
  manualRequired.value = '';
  issueStatus.value = '';
  search();
}

function handlePagination(page: number, pageSize: number) {
  if (pageSize !== limit.value) {
    changeLimit(pageSize);
    return;
  }
  changePage((page - 1) * pageSize);
}
</script>

<template>
  <Page
    description="渠道是采集、订阅、目录和状态治理的核心运行对象。"
    title="渠道管理"
  >
    <div class="space-y-4">
      <Card>
        <Space wrap>
          <Button type="primary" @click="openCreate">
            <template #icon><Plus class="size-4" /></template>
            新增渠道
          </Button>
          <Button :loading="loading" @click="load">
            <template #icon><RefreshCw class="size-4" /></template>
            刷新
          </Button>
        </Space>
      </Card>

      <Alert v-if="error" :message="error" show-icon type="error" />
      <Alert v-if="batchNotice" :message="batchNotice" show-icon type="info">
        <template v-if="batchJobId" #action>
          <Button size="small" type="link" @click="openBatchJob">
            查看任务详情
          </Button>
        </template>
      </Alert>

      <Card v-if="hasSelection">
        <div class="flex flex-wrap items-center gap-3">
          <strong>已选择 {{ formatCount(selectedCount) }} 条渠道</strong>
          <span class="text-sm text-muted-foreground">
            {{
              selectionMode === 'filter'
                ? '当前为按筛选条件全选，执行前会重新校验命中范围。'
                : '当前只选择了已加载页面中的渠道。'
            }}
          </span>
          <Space class="ml-auto" wrap>
            <Button
              v-if="selectionMode !== 'filter' && total > selectedCount"
              size="small"
              @click="selectAllFiltered"
            >
              按当前筛选全选 {{ formatCount(total) }} 条
            </Button>
            <Button size="small" type="primary" @click="openBatch">
              <template #icon><Layers3 class="size-4" /></template>
              批量治理
            </Button>
            <Button size="small" @click="clearSelection">取消选择</Button>
          </Space>
        </div>
      </Card>

      <Card title="筛选">
        <Row :gutter="[12, 12]">
          <Col :lg="6" :md="8" :sm="12" :xs="24">
            <Input
              v-model:value="keyword"
              allow-clear
              placeholder="搜索渠道名称、Key"
              @keyup.enter="search"
            >
              <template #prefix><Search class="size-4" /></template>
            </Input>
          </Col>
          <Col :lg="6" :md="8" :sm="12" :xs="24">
            <Input
              v-model:value="platformKey"
              allow-clear
              placeholder="平台 Key"
              @keyup.enter="search"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="status"
              class="w-full"
              :options="statusOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="collectMode"
              class="w-full"
              :options="modeOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="capabilityFilter"
              class="w-full"
              :options="capabilityOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="sourceScope"
              class="w-full"
              :options="sourceScopeOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="entryType"
              class="w-full"
              :options="entryTypeOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="inspirationType"
              class="w-full"
              :options="inspirationTypeOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="catalogVisibility"
              class="w-full"
              :options="catalogVisibilityOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="followable"
              class="w-full"
              :options="yesNoOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="configStatus"
              class="w-full"
              :options="configStatusOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="complianceStatus"
              class="w-full"
              :options="complianceStatusOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="manualRequired"
              class="w-full"
              :options="yesNoOptions"
            />
          </Col>
          <Col :lg="4" :md="8" :sm="12" :xs="24">
            <Select
              v-model:value="issueStatus"
              class="w-full"
              :options="issueStatusOptions"
            />
          </Col>
          <Col :lg="8" :md="16" :xs="24">
            <Space wrap>
              <Button type="primary" @click="search">查询</Button>
              <Button v-if="hasFilters" @click="resetFilters">清空筛选</Button>
            </Space>
          </Col>
        </Row>
      </Card>

      <Card :bordered="false">
        <Table
          :columns="tableColumns"
          :data-source="rows"
          :loading="loading"
          :pagination="false"
          :row-selection="rowSelection"
          row-key="channelId"
          :scroll="{ x: 1180 }"
          size="middle"
        >
          <template #emptyText>当前筛选没有渠道</template>
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'channel'">
              <Button
                class="h-auto p-0 text-left"
                type="link"
                @click="openChannelRecord(record)"
              >
                <div>
                  <div class="font-medium">{{ record.channelName }}</div>
                  <div class="text-xs text-muted-foreground">
                    {{ record.channelKey }} · {{ labelOf(record.sourceScope) }}
                  </div>
                </div>
              </Button>
            </template>
            <template v-else-if="column.key === 'platform'">
              <div>{{ record.platformName || '未归属平台' }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.platformKey || '-' }}
              </div>
            </template>
            <template v-else-if="column.key === 'capability'">
              <Tag :color="capabilityColor(record)">{{
                capability(record as AdminChannel)
              }}</Tag>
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
                {{ record.collectable ? '可执行' : '阻断' }}
              </Tag>
              <div
                v-if="!record.collectable"
                class="mt-1 text-xs text-muted-foreground"
              >
                {{ record.collectBlockReasonCode || '未知原因' }}
              </div>
            </template>
            <template v-else-if="column.key === 'lastSuccessTime'">
              {{ formatAdminTime(record.lastSuccessTime) }}
            </template>
            <template v-else-if="column.key === 'action'">
              <Space>
                <Button
                  size="small"
                  type="link"
                  @click="openEditRecord(record)"
                >
                  <template #icon><Pencil class="size-4" /></template>
                  编辑
                </Button>
                <Button
                  size="small"
                  type="link"
                  @click="openChannelRecord(record)"
                  >详情</Button
                >
              </Space>
            </template>
          </template>
        </Table>

        <div class="mt-4 flex flex-wrap items-center gap-3">
          <span class="text-sm text-muted-foreground">
            共 {{ formatCount(total) }} 条，服务端物理分页
          </span>
          <Select
            class="ml-auto w-28"
            :options="pageSizes"
            :value="limit"
            @change="changeLimit"
          />
          <Pagination
            :current="currentPage"
            :page-size="limit"
            :show-size-changer="false"
            :total="total"
            @change="handlePagination"
          />
        </div>
      </Card>
    </div>

    <ChannelEditor
      v-model:open="editorOpen"
      :channel="editorChannel"
      :error="editorError"
      :loading="editorLoading"
      @submit="submitChannel"
    />
    <ChangePreviewModal
      v-model:open="previewOpen"
      :confirm-loading="previewLoading"
      :error="previewError"
      :preview="preview"
      title="确认渠道变更"
      @cancel="cancelPreview"
      @confirm="confirmPreview"
    />

    <Modal
      :destroy-on-close="true"
      :mask-closable="false"
      :open="batchOpen"
      :title="
        batchStage === 'form'
          ? `批量治理：${batchActionLabel}`
          : '确认批量治理影响'
      "
      width="820px"
      @cancel="closeBatch"
    >
      <div class="space-y-4 py-2">
        <Alert v-if="batchError" :message="batchError" show-icon type="error" />

        <template v-if="batchStage === 'form'">
          <Alert
            description="先选择动作和参数，再生成服务端影响预览。执行只使用冻结的筛选快照。"
            message="批量治理不会在浏览器逐条调用渠道接口"
            show-icon
            type="info"
          />
          <Row :gutter="16">
            <Col :md="12" :xs="24">
              <label class="mb-2 block text-sm">治理动作</label>
              <Select
                v-model:value="batchAction"
                class="w-full"
                :options="batchActionOptions"
              />
            </Col>
            <Col v-if="batchAction === 'set_catalog_visible'" :md="12" :xs="24">
              <label class="mb-2 block text-sm">目录范围</label>
              <Select
                v-model:value="batchCatalog"
                class="w-full"
                :options="catalogOptions"
              />
            </Col>
            <Col v-if="batchAction === 'set_catalog_visible'" :md="12" :xs="24">
              <label class="mb-2 block text-sm">是否展示</label>
              <Space>
                <Switch v-model:checked="batchVisible" />
                <span>{{ batchVisible ? '展示' : '隐藏' }}</span>
              </Space>
            </Col>
            <Col v-if="batchAction === 'set_followable'" :md="12" :xs="24">
              <label class="mb-2 block text-sm">是否允许新关注</label>
              <Space>
                <Switch v-model:checked="batchFollowable" />
                <span>{{ batchFollowable ? '允许' : '不允许' }}</span>
              </Space>
            </Col>
            <Col v-if="batchAction === 'change_platform'" :md="12" :xs="24">
              <label class="mb-2 block text-sm">目标平台</label>
              <PlatformPicker v-model="batchPlatformId" />
            </Col>
            <Col v-if="batchAction === 'change_capability'" :md="12" :xs="24">
              <label class="mb-2 block text-sm">热榜能力</label>
              <Checkbox v-model:checked="batchHotlistEnabled">启用</Checkbox>
            </Col>
            <Col v-if="batchAction === 'change_capability'" :md="12" :xs="24">
              <label class="mb-2 block text-sm">订阅能力</label>
              <Checkbox v-model:checked="batchSubscriptionEnabled"
                >启用</Checkbox
              >
            </Col>
          </Row>
          <Alert
            :message="
              selectionMode === 'filter'
                ? `将按当前筛选快照处理 ${formatCount(selectedCount)} 条渠道`
                : `将处理明确选择的 ${formatCount(selectedCount)} 条渠道`
            "
            type="info"
          />
          <label class="block text-sm">处理原因（必填）</label>
          <Input.TextArea
            v-model:value="batchReason"
            placeholder="说明本次批量治理的原因和预期影响"
            :rows="3"
          />
        </template>

        <template v-else-if="batchPreview">
          <Descriptions bordered :column="2" size="small">
            <DescriptionsItem label="筛选命中">{{
              formatCount(batchPreview.matchedCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="可执行">{{
              formatCount(previewEligibleCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="阻断">{{
              formatCount(batchPreview.blockedCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="已有订阅">{{
              formatCount(batchPreview.affectedSubscriptionCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="受影响工作区">{{
              formatCount(batchPreview.affectedWorkspaceCount)
            }}</DescriptionsItem>
            <DescriptionsItem label="风险等级">{{
              labelOf(batchPreview.riskLevel)
            }}</DescriptionsItem>
            <DescriptionsItem label="快照有效至" :span="2">{{
              formatAdminTime(batchPreview.expiresTime)
            }}</DescriptionsItem>
          </Descriptions>
          <Alert
            v-if="batchPreview.blockedCount"
            message="部分渠道会被阻断或跳过，系统不会强行修改这些对象。"
            show-icon
            type="warning"
          />
          <Alert
            v-if="batchPreview.blockingReasonCodes?.length"
            message="预览存在阻断原因，请返回修改筛选或动作参数。"
            show-icon
            type="error"
          >
            <template #description>
              <Space wrap>
                <Tag
                  v-for="code in batchPreview.blockingReasonCodes"
                  :key="code"
                  color="orange"
                >
                  {{ code }}
                </Tag>
              </Space>
            </template>
          </Alert>
          <label class="block text-sm">处理原因（必填）</label>
          <Input.TextArea v-model:value="batchReason" :rows="3" />
        </template>
      </div>

      <template #footer>
        <Space>
          <Button
            :disabled="batchLoading"
            @click="
              batchStage === 'preview' ? (batchStage = 'form') : closeBatch()
            "
          >
            {{ batchStage === 'preview' ? '返回修改' : '取消' }}
          </Button>
          <Button
            v-if="batchStage === 'form'"
            :loading="batchLoading"
            type="primary"
            @click="previewBatch"
          >
            生成影响预览
          </Button>
          <Button
            v-else
            :disabled="!batchCanSubmit"
            :loading="batchLoading"
            type="primary"
            @click="submitBatch"
          >
            确认创建任务
          </Button>
        </Space>
      </template>
    </Modal>
  </Page>
</template>
