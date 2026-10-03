<script setup lang="ts">
import { Page } from '@vben/common-ui';
import {
  Alert,
  Button,
  Checkbox,
  Input,
  Modal,
  Pagination,
  Select,
  Table,
  TabPane,
  Tabs,
  Tag,
  Empty,
} from 'ant-design-vue';
import { RefreshCw, Search, Upload } from 'lucide-vue-next';
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';

import { useSocialPlatformCatalogRuntime } from '#/features/account/model/useSocialPlatformCatalogRuntime';
import { getPlatformDisableImpact } from '#/features/account/api/social-platform.api';
import SocialPlatformExportPanel from '#/features/account/ui/SocialPlatformExportPanel.vue';
import PlatformApplicationPanel from '#/features/account/ui/PlatformApplicationPanel.vue';
import PlatformAccountAuthorizationPanel from '#/features/account/ui/PlatformAccountAuthorizationPanel.vue';
import PublishAdapterAdminPanel from '#/features/publish/ui/PublishAdapterAdminPanel.vue';
import PublishAttemptMonitorPanel from '#/features/publish/ui/PublishAttemptMonitorPanel.vue';
import { getPublishSceneDependency } from '#/features/publish';
import type { PublishSceneDependency } from '#/features/publish';
import {
  getSocialPlatformAlertSummary,
  listPlatformApplicationHealth,
  listPlatformChangeLogs,
  listSocialPlatformScenes,
} from '#/features/account/api/social-platform.api';
import { listPublishAdapterRuntimeStatuses } from '#/features/publish/api/publish-adapter-admin.api';
import type {
  PlatformApplicationHealth,
  SocialPlatformAlert,
} from '#/features/account/api/social-platform.api';
import type { PublishAdapterRuntimeStatus } from '#/features/publish/api/publish-adapter-admin.api';
import type { SocialPlatform, SocialPlatformScene } from '#/features/account';
import { requestClient } from '#/api/request';

const runtime = useSocialPlatformCatalogRuntime();
const router = useRouter();
const {
  activeTab,
  canEdit,
  canRead,
  canIntegrationEdit,
  canSubmit,
  permissionReady,
  permissionError,
  searchText,
  statusFilter,
  catalogStageFilter,
  contentTypeFilter,
  deliveryModeFilter,
  verificationStatusFilter,
  page,
  total,
  records,
  selectedPlatform,
  scenes,
  scenePage,
  sceneTotal,
  sceneLoading,
  sceneError,
  catalogLoading,
  catalogError,
  packageText,
  fileLoading,
  preview,
  previewLoading,
  previewError,
  reason,
  acceptMissingDependencies,
  importLoading,
  importError,
  importUncertain,
  importResult,
  recoveryLoading,
  requestId,
  platformEditorOpen,
  platformEditorMode,
  platformEditorError,
  platformEditorLoading,
  platformForm,
  capabilityEditorOpen,
  capabilityEditorError,
  capabilityEditorLoading,
  capabilityForm,
  sceneEditorOpen,
  sceneEditorMode,
  sceneEditorError,
  sceneEditorLoading,
  sceneForm,
} = runtime;

const runtimeStatusLabels: Record<
  SocialPlatform['runtimeStatus'],
  string
> = {
  healthy: '健康',
  degraded: '降级',
  fault: '故障',
  unknown: '未知',
};
const catalogStageLabels: Record<SocialPlatform['catalogStage'], string> = {
  preparing: '筹备中',
  recordable: '可记录',
  connectable: '可连接',
  deliverable: '可交付',
};
const runtimeStatusColors: Record<
  SocialPlatform['runtimeStatus'],
  string
> = {
  healthy: 'green',
  degraded: 'orange',
  fault: 'red',
  unknown: 'default',
};
const capabilityStatusLabels: Record<
  SocialPlatform['effectiveCapabilityStatus'],
  string
> = {
  deliverable: '可交付',
  preparable: '可准备',
  blocked: '已阻断',
  unknown: '未知',
};
const capabilityStatusColors: Record<
  SocialPlatform['effectiveCapabilityStatus'],
  string
> = {
  deliverable: 'green',
  preparable: 'blue',
  blocked: 'red',
  unknown: 'default',
};
function runtimeStatusLabel(value: unknown) {
  return runtimeStatusLabels[value as SocialPlatform['runtimeStatus']] || '未知';
}
function runtimeStatusColor(value: unknown) {
  return runtimeStatusColors[value as SocialPlatform['runtimeStatus']] || 'default';
}
function capabilityStatusLabel(value: unknown) {
  return capabilityStatusLabels[
    value as SocialPlatform['effectiveCapabilityStatus']
  ] || '未知';
}
function capabilityStatusColor(value: unknown) {
  return capabilityStatusColors[
    value as SocialPlatform['effectiveCapabilityStatus']
  ] || 'default';
}
function catalogStageLabel(value: SocialPlatform['catalogStage']) {
  return catalogStageLabels[value] || '未知';
}
function evidenceTimeColor(value: null | string) {
  if (!value) return 'default';
  const time = new Date(value).getTime();
  if (!Number.isFinite(time)) return 'default';
  return time < Date.now() - 180 * 24 * 60 * 60 * 1000 ? 'orange' : 'green';
}
function evidenceTimeLabel(value: null | string) {
  return value ? new Date(value).toLocaleString() : '暂无';
}
const alertTypeLabels: Record<string, string> = {
  sceneDisabled: '场景停用',
  validationFailed: '规则验证失败',
  evidenceExpired: '证据已过期',
  evidenceDueSoon: '证据即将到期',
  evidenceConflict: '证据存在冲突',
  adapterRuntimeFault: '适配器运行异常',
  applicationBlocked: '接入应用阻断',
  unknownAttempt: '发布结果未知',
};
const alertLevelColors: Record<SocialPlatformAlert['level'], string> = {
  error: 'red',
  warning: 'orange',
  info: 'blue',
};

const disabledImpact = computed(() => {
  if (!selectedPlatform.value?.disabledImpactJson) return null;
  try {
    return JSON.parse(selectedPlatform.value.disabledImpactJson) as Record<
      string,
      number | string
    >;
  } catch {
    return null;
  }
});
const liveImpact = ref<null | {
  recordedAccountCount: number;
  activeConnectionCount: number;
  pendingPackageCount: number;
  pendingExecutionCount: number;
  runningAttemptCount: number;
  unknownAttemptCount: number;
}>(null);
const liveImpactLoading = ref(false);
const liveImpactError = ref('');
const selectedPlatformHealth = ref<PlatformApplicationHealth[]>([]);
const selectedPlatformRuntime = ref<PublishAdapterRuntimeStatus[]>([]);
const platformHealthLoading = ref(false);
const platformHealthError = ref('');
const sceneGovernanceLoading = ref(false);
const sceneGovernanceError = ref('');
const governanceScenes = ref<SocialPlatformScene[]>([]);
const governanceSceneTotal = ref(0);
const governanceScenePage = ref(1);
const sceneDependencies = ref<Record<string, PublishSceneDependency>>({});
const sceneDependencyLoading = ref(false);
const sceneDependencyError = ref('');
const changeLogs = ref<Awaited<ReturnType<typeof listPlatformChangeLogs>>['records']>([]);
const changeLogLoading = ref(false);
const changeLogError = ref('');
const changeLogPage = ref(1);
const changeLogTotal = ref(0);
const alertSummaryOpen = ref(false);
const alertSummaryLoading = ref(false);
const alertSummaryError = ref('');
const alertSummaryPlatformKey = ref('');
const alertSummary = ref<SocialPlatformAlert[]>([]);
const GOVERNANCE_SCENE_PAGE_SIZE = 20;
function openAlertSummary(platform: SocialPlatform) {
  alertSummaryPlatformKey.value = platform.platformKey;
  alertSummaryOpen.value = true;
  alertSummaryLoading.value = true;
  alertSummaryError.value = '';
  getSocialPlatformAlertSummary(platform.platformKey)
    .then((result) => {
      alertSummary.value = result;
    })
    .catch((error) => {
      alertSummaryError.value =
        error instanceof Error ? error.message : '告警明细读取失败，请重试。';
    })
    .finally(() => {
      alertSummaryLoading.value = false;
    });
}

function openAlertTarget(type: string) {
  const platformKey = alertSummaryPlatformKey.value;
  alertSummaryOpen.value = false;
  const tabByAlertType: Record<string, string> = {
    adapterRuntimeFault: 'adapters',
    applicationBlocked: 'applications',
    evidenceConflict: 'governance',
    evidenceDueSoon: 'governance',
    evidenceExpired: 'governance',
    sceneDisabled: 'governance',
    unknownAttempt: 'monitor',
    validationFailed: 'governance',
  };
  void router.push({
    name: 'SocialPlatformManagement',
    query: {
      tab: tabByAlertType[type] || 'catalog',
      platformKey,
    },
  });
}
async function loadLiveImpact() {
  if (!selectedPlatform.value || liveImpactLoading.value) return;
  liveImpactLoading.value = true;
  liveImpactError.value = '';
  try {
    liveImpact.value = await getPlatformDisableImpact(
      selectedPlatform.value.platformKey,
    );
  } catch (error) {
    liveImpactError.value =
      error instanceof Error ? error.message : '停用影响读取失败，请刷新重试。';
  } finally {
    liveImpactLoading.value = false;
  }
}

async function loadPlatformOperationalSummary() {
  if (!selectedPlatform.value || platformHealthLoading.value) return;
  const platformKey = selectedPlatform.value.platformKey;
  platformHealthLoading.value = true;
  platformHealthError.value = '';
  try {
    const [health, runtimeStatuses] = await Promise.all([
      listPlatformApplicationHealth({ platformKey, page: 1, pageSize: 100 }),
      listPublishAdapterRuntimeStatuses(),
    ]);
    selectedPlatformHealth.value = health.records.filter(
      (item) => item.platformKey === platformKey,
    );
    const adapterKeys = new Set(
      selectedPlatformHealth.value.flatMap((item) => [
        ...(item.adapterKeys || []),
        ...(item.configuredAdapterKeys || []),
      ]),
    );
    selectedPlatformRuntime.value = runtimeStatuses.filter((item) =>
      adapterKeys.has(item.adapterKey),
    );
  } catch (error) {
    platformHealthError.value =
      error instanceof Error ? error.message : '平台运行诊断读取失败，请刷新重试。';
  } finally {
    platformHealthLoading.value = false;
  }
}

async function loadSceneGovernanceSummary() {
  if (!selectedPlatform.value || sceneGovernanceLoading.value) return;
  sceneGovernanceLoading.value = true;
  sceneGovernanceError.value = '';
  try {
    const firstPage = await listSocialPlatformScenes({
      platformKey: selectedPlatform.value.platformKey,
      page: governanceScenePage.value,
      pageSize: GOVERNANCE_SCENE_PAGE_SIZE,
    });
    governanceScenes.value = firstPage.records;
    governanceSceneTotal.value = firstPage.totalCount;
    sceneDependencies.value = {};
    if (firstPage.records.length) {
      await loadSceneDependencies();
    }
  } catch (error) {
    sceneGovernanceError.value =
      error instanceof Error ? error.message : '场景治理汇总读取失败，请刷新重试。';
  } finally {
    sceneGovernanceLoading.value = false;
  }
}

async function loadSceneDependencies() {
  if (!governanceScenes.value.length || sceneDependencyLoading.value) return;
  sceneDependencyLoading.value = true;
  sceneDependencyError.value = '';
  try {
    const entries = await Promise.all(
      governanceScenes.value.map(async (scene) => [
        scene.sceneKey,
        await getPublishSceneDependency(scene.sceneKey),
      ] as const),
    );
    sceneDependencies.value = Object.fromEntries(entries);
  } catch (error) {
    sceneDependencyError.value =
      error instanceof Error ? error.message : '场景能力读取失败，请重试。';
  } finally {
    sceneDependencyLoading.value = false;
  }
}

async function loadChangeLogs() {
  if (!selectedPlatform.value || changeLogLoading.value) return;
  changeLogLoading.value = true;
  changeLogError.value = '';
  try {
    const result = await listPlatformChangeLogs({
      platformKey: selectedPlatform.value.platformKey,
      page: changeLogPage.value,
      pageSize: 20,
    });
    changeLogs.value = result.records;
    changeLogTotal.value = result.totalCount;
  } catch (error) {
    changeLogError.value =
      error instanceof Error ? error.message : '平台变更记录读取失败，请刷新重试。';
  } finally {
    changeLogLoading.value = false;
  }
}

async function changeGovernanceScenePage(page: number) {
  governanceScenePage.value = page;
  await loadSceneGovernanceSummary();
  await loadSceneDependencies();
}

watch(
  () => selectedPlatform.value?.platformKey,
  () => {
    selectedPlatformHealth.value = [];
    selectedPlatformRuntime.value = [];
    governanceScenes.value = [];
    governanceSceneTotal.value = 0;
    governanceScenePage.value = 1;
    sceneDependencies.value = {};
    sceneDependencyError.value = '';
    changeLogs.value = [];
    changeLogTotal.value = 0;
    changeLogPage.value = 1;
    sceneGovernanceError.value = '';
    if (selectedPlatform.value) {
      void loadPlatformOperationalSummary();
      void loadSceneGovernanceSummary();
      void loadChangeLogs();
    }
  },
);

const platformColumns = [
  { title: '平台', dataIndex: 'name', key: 'name', width: 220 },
  { title: '标识', dataIndex: 'platformKey', key: 'platformKey', width: 200 },
  { title: '目录阶段', key: 'catalogStage', width: 110 },
  { title: '状态', key: 'status', width: 100 },
  { title: '可记录账号', key: 'allowAddAccount', width: 110 },
  { title: '可准备', key: 'allowPrepare', width: 100 },
  { title: '可提交', key: 'allowSubmit', width: 100 },
  { title: '开放场景', dataIndex: 'openSceneCount', key: 'openSceneCount', width: 100 },
  { title: '交付通道', dataIndex: 'deliveryModeCount', key: 'deliveryModeCount', width: 100 },
  { title: '影响账号', dataIndex: 'affectedAccountCount', key: 'affectedAccountCount', width: 100 },
  { title: '生效规则', dataIndex: 'activeRuleVersion', key: 'activeRuleVersion', width: 100 },
  { title: '历史验证', key: 'verificationStatus', width: 100 },
  { title: '官方资料复查', key: 'lastOfficialEvidenceTime', width: 150 },
  { title: '联调核对', key: 'lastIntegrationVerificationTime', width: 150 },
  { title: '适配器运行', key: 'runtimeStatus', width: 110 },
  { title: '当前能力', key: 'effectiveCapabilityStatus', width: 110 },
  { title: '告警', dataIndex: 'alertCount', key: 'alertCount', width: 80 },
  { title: '操作', key: 'action', width: 220 },
];
const sceneColumns = [
  { title: '场景', dataIndex: 'name', key: 'name', width: 220 },
  { title: '场景标识', dataIndex: 'sceneKey', key: 'sceneKey', width: 260 },
  {
    title: '内容形式',
    dataIndex: 'contentType',
    key: 'contentType',
    width: 110,
  },
  {
    title: '动作',
    dataIndex: 'deliveryAction',
    key: 'deliveryAction',
    width: 120,
  },
  { title: '通道', dataIndex: 'deliveryMode', key: 'deliveryMode', width: 130 },
  { title: '规则', key: 'rule', width: 140 },
  { title: '操作', key: 'action', width: 110 },
];
const previewColumns = [
  { title: '场景', dataIndex: 'sceneKey', key: 'sceneKey', width: 240 },
  { title: '目录状态', key: 'existingScene', width: 120 },
  { title: '目录身份', key: 'identityMatches', width: 130 },
  { title: '连接器', key: 'adapter', width: 150 },
  { title: '规则摘要', key: 'ruleHash', width: 300 },
  { title: '依赖缺口', key: 'missingCapabilities', minWidth: 260 },
];

function confirmImport() {
  if (!canSubmit.value || !preview.value) return;
  Modal.confirm({
    title: '导入配置草稿',
    content: `${preview.value.existingPlatform?.name || '新平台'} · ${preview.value.scenes.length} 个场景。导入不会启用场景或发送内容。`,
    okText: '确认导入',
    onOk: () => runtime.submitImport(),
  });
}

function findPlatform(platformKey: string) {
  return records.value.find((item: SocialPlatform) => item.platformKey === platformKey);
}

function editPlatform(platformKey: string) {
  const platform = findPlatform(platformKey);
  if (platform) runtime.openPlatformEditor(platform);
}

function editCapabilities(platformKey: string) {
  const platform = findPlatform(platformKey);
  if (platform) runtime.openCapabilityEditor(platform);
}

function editScene(sceneKey: string) {
  const platform = selectedPlatform.value;
  const scene = scenes.value.find((item: SocialPlatformScene) => item.sceneKey === sceneKey);
  if (platform && scene) runtime.openSceneEditor(platform, scene);
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (file) await runtime.readPackageFile(file);
  input.value = '';
}

async function uploadPlatformLogo(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file || platformEditorLoading.value) return;
  if (!['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(file.type)
      || file.size > 2 * 1024 * 1024) {
    platformEditorError.value = 'Logo 仅支持 PNG/JPEG/WebP/GIF，且不超过 2 MiB。';
    return;
  }
  platformEditorLoading.value = true;
  platformEditorError.value = '';
  try {
    const formData = new FormData();
    formData.append('file', file);
    const asset = await requestClient.post<{ publicUrl?: string | null }>(
      '/material/asset/upload',
      formData,
    );
    if (!asset.publicUrl) throw new Error('Logo 上传成功但没有可用访问地址。');
    platformForm.logoUrl = asset.publicUrl;
  } catch (error) {
    platformEditorError.value =
      error instanceof Error ? error.message : 'Logo 上传失败，请重试。';
  } finally {
    platformEditorLoading.value = false;
  }
}
</script>

<template>
  <Page title="社交媒体" content-class="min-w-0">
    <Alert
      v-if="permissionError"
      class="mb-4"
      type="error"
      show-icon
      :message="permissionError"
    />
    <p v-if="!permissionReady" role="status">正在读取管理权限…</p>
    <Alert
      v-else-if="!canRead && !permissionError"
      type="warning"
      show-icon
      message="当前账号没有发布平台读取权限。"
    />
  <Tabs v-else v-model:active-key="activeTab">
      <TabPane key="catalog" tab="平台目录">
        <div class="mb-4 flex flex-wrap items-center gap-2">
          <Input
            v-model:value="searchText"
            aria-label="搜索发布平台"
            class="w-full sm:max-w-80"
            placeholder="平台名称或标识"
            allow-clear
            @press-enter="runtime.loadCatalog(1)"
          />
          <Button :loading="catalogLoading" @click="runtime.loadCatalog(1)">
            <template #icon><Search :size="16" /></template>
            搜索
          </Button>
          <Select
            v-model:value="statusFilter"
            class="w-36"
            allow-clear
            placeholder="目录状态"
            :options="[
              { label: '已开放', value: 'active' },
              { label: '已停用', value: 'disabled' },
            ]"
            @change="runtime.loadCatalog(1)"
          />
          <Select
            v-model:value="catalogStageFilter"
            class="w-36"
            allow-clear
            placeholder="目录阶段"
            :options="[
              { label: '筹备中', value: 'preparing' },
              { label: '可记录', value: 'recordable' },
              { label: '可连接', value: 'connectable' },
              { label: '可交付', value: 'deliverable' },
            ]"
            @change="runtime.loadCatalog(1)"
          />
          <Select
            v-model:value="contentTypeFilter"
            class="w-36"
            allow-clear
            placeholder="内容形式"
            :options="[
              { label: '图文', value: 'article' },
              { label: '图片', value: 'image' },
              { label: '视频', value: 'video' },
              { label: '音频', value: 'audio' },
            ]"
            @change="runtime.loadCatalog(1)"
          />
          <Select
            v-model:value="deliveryModeFilter"
            class="w-40"
            allow-clear
            placeholder="交付通道"
            :options="[
              { label: '服务端接口', value: 'serverApi' },
              { label: '客户端接力', value: 'clientHandoff' },
              { label: '导出', value: 'export' },
            ]"
            @change="runtime.loadCatalog(1)"
          />
          <Select
            v-model:value="verificationStatusFilter"
            class="w-36"
            allow-clear
            placeholder="验证状态"
            :options="[
              { label: '已验证', value: 'verified' },
              { label: '未验证', value: 'unverified' },
            ]"
            @change="runtime.loadCatalog(1)"
          />
          <Button v-if="canEdit" type="primary" @click="runtime.openPlatformEditor()">
            新增平台
          </Button>
          <Button
            :disabled="catalogLoading"
            aria-label="刷新平台目录"
            @click="runtime.loadCatalog(1)"
          >
            <template #icon><RefreshCw :size="16" /></template>
          </Button>
        </div>
        <Alert
          v-if="catalogError"
          class="mb-4"
          type="error"
          show-icon
          :message="catalogError"
        />
        <Table
          :columns="platformColumns"
          :data-source="records"
          :loading="catalogLoading"
          :pagination="false"
          :scroll="{ x: 950 }"
          row-key="platformKey"
        >
          <template #bodyCell="{ column, record }">
            <Tag
              v-if="column.key === 'catalogStage'"
              :color="record.catalogStage === 'deliverable' ? 'green' : 'blue'"
            >
              {{ catalogStageLabel(record.catalogStage) }}
            </Tag>
            <Tag
              v-else-if="column.key === 'status'"
              :color="record.status === 'active' ? 'green' : 'default'"
            >
              {{ record.status === 'active' ? '已开放' : '已停用' }}
            </Tag>
            <span v-else-if="column.key === 'allowAddAccount'">{{
              record.allowAddAccount ? '是' : '否'
            }}</span>
            <span v-else-if="column.key === 'allowPrepare'">{{
              record.allowPrepare ? '是' : '否'
            }}</span>
            <span v-else-if="column.key === 'allowSubmit'">{{
              record.allowSubmit ? '是' : '否'
            }}</span>
            <Tag
              v-else-if="column.key === 'verificationStatus'"
              :color="record.verificationStatus === 'verified' ? 'green' : 'default'"
            >
              {{ record.verificationStatus === 'verified' ? '已验证' : '未验证' }}
            </Tag>
            <Tag
              v-else-if="column.key === 'alertCount'"
              :color="record.alertCount > 0 ? 'red' : 'green'"
              class="cursor-pointer"
              @click="
                record.alertCount > 0 &&
                openAlertSummary(record as SocialPlatform)
              "
            >
              {{ record.alertCount > 0 ? record.alertCount : '无' }}
            </Tag>
            <Tag
              v-else-if="
                column.key === 'lastOfficialEvidenceTime' ||
                column.key === 'lastIntegrationVerificationTime'
              "
              :color="
                evidenceTimeColor(
                  column.key === 'lastOfficialEvidenceTime'
                    ? record.lastOfficialEvidenceTime
                    : record.lastIntegrationVerificationTime,
                )
              "
            >
              {{
                evidenceTimeLabel(
                  column.key === 'lastOfficialEvidenceTime'
                    ? record.lastOfficialEvidenceTime
                    : record.lastIntegrationVerificationTime,
                )
              }}
            </Tag>
            <Tag
              v-else-if="column.key === 'runtimeStatus'"
              :color="runtimeStatusColor(record.runtimeStatus)"
            >
              {{ runtimeStatusLabel(record.runtimeStatus) }}
            </Tag>
            <Tag
              v-else-if="column.key === 'effectiveCapabilityStatus'"
              :color="capabilityStatusColor(record.effectiveCapabilityStatus)"
              :title="record.effectiveCapabilityReason || undefined"
            >
              {{ capabilityStatusLabel(record.effectiveCapabilityStatus) }}
            </Tag>
            <div v-else-if="column.key === 'action'" class="flex flex-wrap gap-1">
              <Button
                type="link"
                @click="runtime.openPlatform(record.platformKey)"
              >
                查看场景
              </Button>
              <Button
                v-if="canEdit"
                type="link"
                @click="editPlatform(record.platformKey)"
              >
                资料
              </Button>
              <Button
                v-if="canEdit"
                type="link"
                @click="editCapabilities(record.platformKey)"
              >
                能力
              </Button>
            </div>
          </template>
          </Table>
          <Modal
            v-model:open="alertSummaryOpen"
            title="平台告警明细"
            :footer="null"
            width="760px"
          >
            <Alert
              v-if="alertSummaryError"
              class="mb-3"
              type="error"
              show-icon
              :message="alertSummaryError"
            />
            <Table
              :loading="alertSummaryLoading"
              :data-source="alertSummary"
              :pagination="false"
              row-key="type"
              :scroll="{ x: 680 }"
            >
              <Table.Column title="告警" key="type">
                <template #default="{ record }">
                  <Tag
                    :color="
                      alertLevelColors[record.level as SocialPlatformAlert['level']]
                    "
                  >
                    {{ alertTypeLabels[record.type] || record.type }}
                  </Tag>
                </template>
              </Table.Column>
              <Table.Column title="数量" data-index="count" key="count" />
              <Table.Column title="最近时间" key="latestAt">
                <template #default="{ record }">
                  {{
                    record.latestAt
                      ? new Date(record.latestAt).toLocaleString()
                      : '暂无'
                  }}
                </template>
              </Table.Column>
              <Table.Column title="处理建议" data-index="action" key="action" />
              <Table.Column title="定位" key="locate" width="90">
                <template #default="{ record }">
                  <Button type="link" @click="openAlertTarget(record.type)">
                    查看
                  </Button>
                </template>
              </Table.Column>
            </Table>
            <p
              v-if="!alertSummaryLoading && !alertSummary.length"
              class="py-4 text-center text-muted-foreground"
            >
              当前没有可展示的告警。
            </p>
            <p class="mt-3 text-xs text-muted-foreground">
              平台：{{ alertSummaryPlatformKey }}。告警是治理提示，不代表平台最终能力结论。
            </p>
          </Modal>
        <Alert
          v-if="disabledImpact"
          class="mt-4"
          type="warning"
          show-icon
          message="平台停用影响快照"
        >
          <template #description>
            <dl class="grid gap-x-5 gap-y-1 text-sm sm:grid-cols-2 xl:grid-cols-3">
              <div>
                <dt>已记录账号</dt>
                <dd>{{ disabledImpact.recordedAccountCount ?? 0 }}</dd>
              </div>
              <div>
                <dt>有效连接</dt>
                <dd>{{ disabledImpact.activeConnectionCount ?? 0 }}</dd>
              </div>
              <div>
                <dt>待处理发布包</dt>
                <dd>{{ disabledImpact.pendingPackageCount ?? 0 }}</dd>
              </div>
              <div>
                <dt>待执行</dt>
                <dd>{{ disabledImpact.pendingExecutionCount ?? 0 }}</dd>
              </div>
              <div>
                <dt>执行中</dt>
                <dd>{{ disabledImpact.runningAttemptCount ?? 0 }}</dd>
              </div>
              <div>
                <dt>结果未知</dt>
                <dd>{{ disabledImpact.unknownAttemptCount ?? 0 }}</dd>
              </div>
            </dl>
          </template>
        </Alert>
        <section class="mt-4 grid gap-2 border-t border-border pt-4">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h3 class="text-sm font-semibold">当前停用影响评估</h3>
            <Button
              :loading="liveImpactLoading"
              aria-label="刷新平台停用影响"
              @click="loadLiveImpact"
            >
              <template #icon><RefreshCw :size="16" /></template>
            </Button>
          </div>
          <Alert
            v-if="liveImpactError"
            type="error"
            show-icon
            :message="liveImpactError"
          />
          <dl
            v-if="liveImpact"
            class="grid gap-x-5 gap-y-1 text-sm sm:grid-cols-2 xl:grid-cols-3"
          >
            <div><dt>已记录账号</dt><dd>{{ liveImpact.recordedAccountCount }}</dd></div>
            <div><dt>有效连接</dt><dd>{{ liveImpact.activeConnectionCount }}</dd></div>
            <div><dt>待处理发布包</dt><dd>{{ liveImpact.pendingPackageCount }}</dd></div>
            <div><dt>待执行</dt><dd>{{ liveImpact.pendingExecutionCount }}</dd></div>
            <div><dt>执行中</dt><dd>{{ liveImpact.runningAttemptCount }}</dd></div>
            <div><dt>结果未知</dt><dd>{{ liveImpact.unknownAttemptCount }}</dd></div>
          </dl>
        </section>
        <Alert
          v-if="selectedPlatform?.status === 'disabled' && !disabledImpact"
          class="mt-4"
          type="warning"
          show-icon
          message="平台已停用，但当前目录没有保存停用影响快照。请刷新实时影响后再进行治理判断。"
        />
        <Pagination
          class="mt-4 text-right"
          :current="page"
          :page-size="20"
          :total="total"
          :show-size-changer="false"
          @change="runtime.loadCatalog($event)"
        />
        <section
          v-if="selectedPlatform"
          class="mt-6 min-w-0 border-t border-border pt-4"
        >
            <div class="mb-3 flex flex-wrap items-center justify-between gap-3">
            <h2 class="text-base font-semibold">
              {{ selectedPlatform.name }} · 场景
            </h2>
            <div class="flex flex-wrap gap-2">
              <SocialPlatformExportPanel
                :key="selectedPlatform.platformKey"
                :platform="selectedPlatform"
              />
              <Button
                :loading="sceneLoading"
                aria-label="刷新当前平台场景"
                @click="runtime.selectPlatform(selectedPlatform, scenePage)"
              >
                <template #icon><RefreshCw :size="16" /></template>
              </Button>
            <Button
              :loading="platformHealthLoading"
              aria-label="刷新平台运行诊断"
              @click="loadPlatformOperationalSummary"
            >
                <template #icon><RefreshCw :size="16" /></template>
            </Button>
            <Button
              :loading="changeLogLoading"
              aria-label="刷新平台版本变更"
              @click="loadChangeLogs"
            >
              <template #icon><RefreshCw :size="16" /></template>
            </Button>
              <Button
                v-if="canEdit && selectedPlatform"
                type="primary"
                @click="runtime.openSceneEditor(selectedPlatform)"
              >
                新增场景
              </Button>
            </div>
          </div>
          <Alert
            v-if="sceneError"
            class="mb-4"
            type="error"
            show-icon
            :message="sceneError"
          />
          <Alert
            v-if="platformHealthError"
            class="mb-4"
            type="error"
            show-icon
            :message="platformHealthError"
          />
          <Alert
            v-if="sceneGovernanceError"
            class="mb-4"
            type="error"
            show-icon
            :message="sceneGovernanceError"
          />
          <section class="mb-4 grid gap-2 border-b border-border pb-4">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <h3 class="text-sm font-semibold">平台运行诊断</h3>
              <span class="text-xs text-muted-foreground">
                只读汇总，不代表账号授权或真实发布成功
              </span>
            </div>
            <dl class="grid gap-x-5 gap-y-1 text-sm sm:grid-cols-2 xl:grid-cols-4">
              <div>
                <dt class="text-muted-foreground">接入应用</dt>
                <dd>{{ selectedPlatformHealth.length }}</dd>
              </div>
              <div>
                <dt class="text-muted-foreground">应用可用</dt>
                <dd>{{ selectedPlatformHealth.filter((item) => item.overallStatus === 'ready').length }}</dd>
              </div>
              <div>
                <dt class="text-muted-foreground">应用阻断</dt>
                <dd>{{ selectedPlatformHealth.filter((item) => item.overallStatus === 'blocked').length }}</dd>
              </div>
              <div>
                <dt class="text-muted-foreground">适配器实例</dt>
                <dd>{{ selectedPlatformRuntime.length }}</dd>
              </div>
            </dl>
            <div v-if="selectedPlatformHealth.length" class="grid gap-1 text-xs">
              <div
                v-for="item in selectedPlatformHealth"
                :key="item.id"
                class="flex flex-wrap items-center gap-2"
              >
                <span class="font-medium">{{ item.applicationName }}</span>
                <Tag :color="item.overallStatus === 'ready' ? 'green' : item.overallStatus === 'blocked' ? 'red' : 'orange'">
                  {{ item.overallStatus }}
                </Tag>
                <span class="text-muted-foreground">{{ item.blockedReason || '当前无阻断说明' }}</span>
              </div>
            </div>
          </section>
          <section class="mb-4 grid gap-2 border-b border-border pb-4">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <h3 class="text-sm font-semibold">版本与变更</h3>
              <span class="text-xs text-muted-foreground">只读治理事实，不展示规则正文</span>
            </div>
            <Alert v-if="changeLogError" type="error" show-icon :message="changeLogError" />
            <Table
              :data-source="changeLogs"
              :loading="changeLogLoading"
              :pagination="false"
              :scroll="{ x: 900 }"
              row-key="resourceKey"
              size="small"
            >
              <Table.Column title="时间" data-index="occurredAt" key="occurredAt" />
              <Table.Column title="类型" data-index="changeType" key="changeType" />
              <Table.Column title="资源" data-index="resourceKey" key="resourceKey" />
              <Table.Column title="状态变化" key="status">
                <template #default="{ record }">
                  {{ record.beforeStatus || '新建' }} -> {{ record.afterStatus || '-' }}
                </template>
              </Table.Column>
              <Table.Column title="结果" data-index="result" key="result" />
              <Table.Column title="操作者" data-index="operatorUserId" key="operatorUserId" />
            </Table>
            <Pagination
              v-if="changeLogTotal > 20"
              class="text-right"
              :current="changeLogPage"
              :page-size="20"
              :total="changeLogTotal"
              :show-size-changer="false"
              @change="(value) => { changeLogPage = value; loadChangeLogs(); }"
            />
          </section>
          <section class="mb-4 grid gap-2 border-b border-border pb-4">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <h3 class="text-sm font-semibold">场景生产治理总览</h3>
              <Button
                :loading="sceneGovernanceLoading"
                aria-label="刷新场景生产治理"
                @click="loadSceneGovernanceSummary"
              >
                <template #icon><RefreshCw :size="16" /></template>
              </Button>
            </div>
            <Table
              :columns="sceneColumns"
              :data-source="governanceScenes"
              :loading="sceneGovernanceLoading"
              :pagination="false"
              :scroll="{ x: 960 }"
              row-key="sceneKey"
              size="small"
            >
              <template #bodyCell="{ column, record }">
                <Tag v-if="column.key === 'rule'" :color="record.currentRuleBundleId && !record.disabled ? 'green' : 'orange'">
                  {{
                    record.emergencyDisabled
                      ? '紧急停用'
                      : record.disabled
                        ? '未开放'
                        : record.currentRuleBundleId
                          ? '已生效'
                          : '无生效规则'
                  }}
                </Tag>
                <RouterLink
                  v-else-if="column.key === 'action'"
                  :to="{
                    name: 'SocialPlatformScene',
                    params: { sceneKey: record.sceneKey },
                    query: { tab: 'rule-governance' },
                  }"
                >
                  进入生效治理
                </RouterLink>
              </template>
            </Table>
            <Pagination
              class="mt-3 text-right"
              :current="governanceScenePage"
              :page-size="GOVERNANCE_SCENE_PAGE_SIZE"
              :total="governanceSceneTotal"
              :show-size-changer="false"
              :hide-on-single-page="true"
              @change="changeGovernanceScenePage"
            />
          </section>
          <Table
            :columns="sceneColumns"
            :data-source="scenes"
            :loading="sceneLoading"
            :pagination="false"
            :scroll="{ x: 960 }"
            row-key="sceneKey"
          >
            <template #bodyCell="{ column, record }">
              <Tag
                v-if="column.key === 'rule'"
                :color="
                  record.currentRuleBundleId && !record.disabled
                    ? 'green'
                    : 'default'
                "
              >
                {{
                  record.disabled
                    ? '已停用'
                    : record.currentRuleBundleId
                      ? '已关联规则'
                      : '无生效规则'
                }}
              </Tag>
              <div v-else-if="column.key === 'action'" class="flex flex-wrap gap-1">
                <RouterLink
                  :to="{
                    name: 'SocialPlatformScene',
                    params: { sceneKey: record.sceneKey },
                  }"
                >
                  查看规则
                </RouterLink>
                <Button
                  v-if="canEdit && selectedPlatform"
                  type="link"
                  @click="editScene(record.sceneKey)"
                >
                  编辑
                </Button>
              </div>
            </template>
          </Table>
          <Pagination
            class="mt-4 text-right"
            :current="scenePage"
            :page-size="20"
            :total="sceneTotal"
            :show-size-changer="false"
            @change="runtime.selectPlatform(selectedPlatform, $event)"
          />
        </section>
      </TabPane>
      <TabPane key="adapters" tab="适配器与接入能力">
        <PublishAdapterAdminPanel
          :key="selectedPlatform?.platformKey || 'all-platforms'"
          :platforms="records"
          :initial-platform-key="selectedPlatform?.platformKey || ''"
        />
      </TabPane>
      <TabPane key="applications" tab="接入应用">
        <PlatformApplicationPanel
          :key="selectedPlatform?.platformKey || 'all-platforms'"
          :platforms="records"
          :can-edit="canIntegrationEdit"
          :initial-platform-key="selectedPlatform?.platformKey || ''"
        />
      </TabPane>
      <TabPane key="accounts" tab="连接与授权">
        <div v-if="selectedPlatform" class="grid gap-5">
          <PlatformAccountAuthorizationPanel
            :platform-key="selectedPlatform.platformKey"
          />
          <Alert
            type="info"
            show-icon
            message="账号授权状态仅说明指定 Workspace 的连接证据；管理员权限不会替代 Workspace 用户授权，也不代表具备任何场景的提交能力。"
          />
        </div>
        <Empty v-else description="请先选择一个平台" />
      </TabPane>
      <TabPane key="capability" tab="有效能力">
        <div v-if="selectedPlatform" class="grid gap-5">
          <Alert
            type="info"
            show-icon
            message="这里展示平台场景的代码、资源、接入应用和执行器依赖；账号授权和 Workspace 级有效能力请在“连接与授权”或场景详情中检查。"
          />
          <Alert
            v-if="sceneDependencyError"
            type="warning"
            show-icon
            :message="sceneDependencyError"
          />
          <div
            v-for="scene in governanceScenes"
            :key="scene.sceneKey"
            class="border-b border-border pb-4 last:border-b-0"
          >
            <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 class="text-sm font-semibold">{{ scene.name }}</h3>
                <p class="text-xs text-muted-foreground">
                  {{ scene.sceneKey }} · {{ scene.contentType }} ·
                  {{ scene.deliveryMode }} / {{ scene.deliveryAction }}
                </p>
              </div>
              <RouterLink
                :to="{
                  name: 'SocialPlatformScene',
                  params: { sceneKey: scene.sceneKey },
                }"
              >
                查看场景治理
              </RouterLink>
            </div>
            <template v-if="sceneDependencies[scene.sceneKey]">
              <div class="flex flex-wrap gap-2 text-sm">
                <Tag :color="sceneDependencies[scene.sceneKey]?.ruleBundleId ? 'green' : 'orange'">
                  {{ sceneDependencies[scene.sceneKey]?.ruleBundleId ? '已有生效规则' : '无生效规则' }}
                </Tag>
                <Tag :color="sceneDependencies[scene.sceneKey]?.platformIdentitySupported ? 'green' : 'red'">
                  {{ sceneDependencies[scene.sceneKey]?.platformIdentitySupported ? '身份已绑定' : '身份未绑定' }}
                </Tag>
                <Tag :color="sceneDependencies[scene.sceneKey]?.resourcesAvailable ? 'green' : 'red'">
                  {{ sceneDependencies[scene.sceneKey]?.resourcesAvailable ? '资源可用' : '资源缺失' }}
                </Tag>
                <Tag :color="sceneDependencies[scene.sceneKey]?.applicationAvailable ? 'green' : 'orange'">
                  {{ sceneDependencies[scene.sceneKey]?.applicationAvailable ? '应用可用' : '应用不可用' }}
                </Tag>
                <Tag :color="sceneDependencies[scene.sceneKey]?.preparationIntegrated ? 'green' : 'red'">
                  {{ sceneDependencies[scene.sceneKey]?.preparationIntegrated ? '准备已实现' : '准备未实现' }}
                </Tag>
                <Tag :color="sceneDependencies[scene.sceneKey]?.submissionIntegrated ? 'green' : 'red'">
                  {{ sceneDependencies[scene.sceneKey]?.submissionIntegrated ? '提交已实现' : '提交未实现' }}
                </Tag>
              </div>
              <ul
                v-if="sceneDependencies[scene.sceneKey]?.blockers.length"
                class="mt-2 list-disc pl-5 text-xs text-destructive"
              >
                <li
                  v-for="blocker in sceneDependencies[scene.sceneKey]?.blockers || []"
                  :key="blocker.code"
                >
                  {{ blocker.message }}
                </li>
              </ul>
            </template>
            <span v-else class="text-sm text-muted-foreground">
              {{ sceneDependencyLoading ? '正在读取场景依赖…' : '尚未读取场景依赖。' }}
            </span>
          </div>
          <Alert
            v-if="!governanceScenes.length && !sceneGovernanceLoading"
            type="info"
            show-icon
            message="当前平台暂无已登记场景。"
          />
          <Button
            v-if="governanceScenes.length"
            :loading="sceneDependencyLoading"
            @click="loadSceneDependencies"
          >
            <template #icon><RefreshCw :size="16" /></template>
            读取场景依赖
          </Button>
        </div>
        <Empty v-else description="请先选择一个平台" />
      </TabPane>
      <TabPane key="monitor" tab="运行监控">
        <PublishAttemptMonitorPanel
          :initial-platform-key="selectedPlatform?.platformKey || ''"
        />
      </TabPane>
      <TabPane key="import" tab="导入配置包">
        <div class="grid max-w-5xl gap-5">
          <Alert
            v-if="canEdit && !canSubmit"
            type="warning"
            show-icon
            message="导入配置包会同时写入平台规则依赖资源，需要平台配置维护权限和资源维护权限。"
          />
          <Alert
            v-if="importError"
            type="error"
            show-icon
            :message="importError"
          />
          <Alert
            v-if="importUncertain && requestId && !importResult"
            type="warning"
            show-icon
            message="尚未观察到原导入回执。请继续按原请求键查询，不能换键重新导入。"
          />
          <section
            v-if="requestId"
            class="grid gap-3 border-b border-border pb-5"
          >
            <h2 class="text-base font-semibold">原请求</h2>
            <code class="break-all">{{ requestId }}</code>
            <div>
              <Button
                :loading="recoveryLoading"
                :disabled="importLoading"
                @click="runtime.recoverImport()"
              >
                <template #icon><RefreshCw :size="16" /></template>
                查询原回执
              </Button>
            </div>
            <template v-if="importResult">
              <Alert
                type="success"
                show-icon
                message="配置草稿已导入；平台场景尚未生效。"
              />
              <dl
                class="grid grid-cols-[minmax(0,160px)_minmax(0,1fr)] gap-2 break-all"
              >
                <dt>平台</dt>
                <dd>{{ importResult.platformKey }}</dd>
                <dt>配置摘要</dt>
                <dd>{{ importResult.packageHash }}</dd>
                <dt>导入编号</dt>
                <dd>{{ importResult.importId }}</dd>
              </dl>
              <ul class="list-inside list-disc">
                <li v-for="rule in importResult.rules" :key="rule.ruleBundleId">
                  {{ rule.sceneKey }} · 草稿版本 {{ rule.versionNo }} ·
                  {{ rule.ruleBundleId }}
                </li>
              </ul>
              <div>
                <Button @click="runtime.startAnotherImport()"
                  >导入另一份配置包</Button
                >
              </div>
            </template>
          </section>
          <template v-else>
            <section class="grid gap-3">
              <h2 class="text-base font-semibold">配置包</h2>
              <label class="block">
                <span class="mb-2 block">选择 JSON 文件</span>
                <input
                  type="file"
                  accept=".json,application/json"
                  aria-label="选择配置包文件"
                  :disabled="!!requestId || importLoading"
                  @change="onFileChange"
                />
              </label>
              <label class="block">
                <span class="mb-2 block">配置包 JSON</span>
                <Input.TextArea
                  :value="packageText"
                  :rows="8"
                  :disabled="previewLoading || fileLoading || importLoading"
                  placeholder="粘贴配置包 JSON"
                  @update:value="runtime.updatePackageText"
                />
              </label>
              <Alert
                v-if="previewError"
                type="error"
                show-icon
                :message="previewError"
              />
              <div>
                <Button
                  :disabled="!packageText.trim() || fileLoading"
                  :loading="previewLoading"
                  @click="runtime.inspectPackage()"
                >
                  检查配置包
                </Button>
              </div>
            </section>
            <section
              v-if="preview"
              class="grid gap-4 border-t border-border pt-5"
            >
              <h2 class="text-base font-semibold">导入预览</h2>
              <dl
                class="grid grid-cols-[minmax(0,160px)_minmax(0,1fr)] gap-2 break-all"
              >
                <dt>平台</dt>
                <dd>{{ preview.existingPlatform?.name || '新平台' }}</dd>
                <dt>配置摘要</dt>
                <dd>{{ preview.packageHash }}</dd>
                <dt>当前状态</dt>
                <dd>
                  {{ preview.importAllowed ? '可导入草稿' : '存在身份冲突' }}
                </dd>
              </dl>
              <Table
                :columns="previewColumns"
                :data-source="preview.scenes"
                :pagination="false"
                :scroll="{ x: 850 }"
                row-key="sceneKey"
              >
                <template #bodyCell="{ column, record }">
                  <Tag
                    v-if="column.key === 'existingScene'"
                    :color="record.existingScene ? 'blue' : 'default'"
                  >
                    {{ record.existingScene ? '追加规则' : '新建场景' }}
                  </Tag>
                  <Tag
                    v-else-if="column.key === 'identityMatches'"
                    :color="record.identityMatches ? 'green' : 'red'"
                  >
                    {{ record.identityMatches ? '匹配' : '冲突' }}
                  </Tag>
                  <span v-else-if="column.key === 'adapter'">
                    {{
                      record.platformIdentitySupported
                        ? `代码版本 ${record.adapterVersion}`
                        : '未声明平台身份'
                    }}
                  </span>
                  <code
                    v-else-if="column.key === 'ruleHash'"
                    class="block break-all text-xs"
                  >
                    {{ record.importedRuleHash }}
                  </code>
                  <span
                    v-else-if="column.key === 'missingCapabilities'"
                    class="block break-words"
                  >
                    {{
                      record.missingCapabilities
                        .map((item: { message: string }) => item.message)
                        .join('；') || '无'
                    }}
                  </span>
                </template>
              </Table>
              <Checkbox
                v-if="preview.requiresDependencyAcceptance"
                v-model:checked="acceptMissingDependencies"
              >
                已了解缺少的代码能力；仅导入草稿，不启用场景
              </Checkbox>
              <label v-if="canEdit" class="grid gap-2">
                <span>变更原因</span>
                <Input.TextArea
                  v-model:value="reason"
                  :rows="2"
                  :maxlength="500"
                  placeholder="记录本次配置来源与用途"
                />
              </label>
              <div v-if="canEdit">
                <Button
                  type="primary"
                  :disabled="!canSubmit"
                  :loading="importLoading"
                  @click="confirmImport"
                >
                  <template #icon><Upload :size="16" /></template>
                  导入为草稿
                </Button>
              </div>
            </section>
          </template>
        </div>
      </TabPane>
    </Tabs>
    <Modal
      v-model:open="platformEditorOpen"
      :title="platformEditorMode === 'create' ? '新增平台' : '编辑平台资料'"
      :confirm-loading="platformEditorLoading"
      @ok="runtime.submitPlatformEditor"
    >
      <Alert
        v-if="platformEditorError"
        class="mb-3"
        type="error"
        show-icon
        :message="platformEditorError"
      />
      <div class="grid gap-3">
        <label class="grid gap-1">
          平台标识
          <Input
            v-model:value="platformForm.platformKey"
            :disabled="platformEditorMode === 'edit'"
            placeholder="例如 douyin"
          />
        </label>
        <label class="grid gap-1">
          平台名称
          <Input v-model:value="platformForm.name" />
        </label>
        <label v-if="platformEditorMode === 'create'" class="grid gap-1">
          接入策略
          <Select
            v-model:value="platformForm.integrationStrategy"
            :options="[
              {
                label: '仅记录与导出',
                value: 'recordOnly',
              },
              {
                label: '复用已实现适配器',
                value: 'reuseAdapter',
              },
              {
                label: '申请研发新通道',
                value: 'newChannel',
              },
            ]"
          />
          <span class="text-xs text-muted-foreground">
            这里只决定安全初始阶段；复用适配器仍需导入场景配置并通过规则、证据和上线门禁，不会自动开放账号连接、准备或提交能力。
          </span>
        </label>
        <label class="grid gap-1">
          官网
          <Input
            :value="platformForm.officialSite ?? ''"
            placeholder="https://..."
            @update:value="platformForm.officialSite = $event || null"
          />
        </label>
        <label class="grid gap-1">
          官方开发文档
          <Input
            :value="platformForm.documentationUrl ?? ''"
            placeholder="https://..."
            @update:value="platformForm.documentationUrl = $event || null"
          />
        </label>
        <label class="grid gap-1">
          服务区域
          <Input
            :value="platformForm.serviceRegion ?? ''"
            @update:value="platformForm.serviceRegion = $event || null"
          />
        </label>
        <label class="grid gap-1">
          Logo 引用
          <Input
            :value="platformForm.logoUrl ?? ''"
            placeholder="HTTPS 或受控对象存储引用"
            @update:value="platformForm.logoUrl = $event || null"
          />
          <input
            type="file"
            accept="image/png,image/jpeg,image/webp,image/gif"
            aria-label="上传平台 Logo"
            @change="uploadPlatformLogo"
          />
          <img
            v-if="platformForm.logoUrl"
            :src="platformForm.logoUrl"
            alt="平台 Logo 预览"
            class="h-12 w-12 object-contain"
          />
        </label>
        <label class="grid gap-1">
          平台说明
          <Input.TextArea
            :value="platformForm.description ?? ''"
            :rows="3"
            @update:value="platformForm.description = $event || null"
          />
        </label>
        <label class="grid gap-1">
          停用原因
          <Input.TextArea
            :value="platformForm.disabledReason ?? ''"
            :rows="2"
            @update:value="platformForm.disabledReason = $event || null"
          />
        </label>
        <label class="grid gap-1">
          变更原因
          <Input.TextArea v-model:value="platformForm.reason" :rows="2" :maxlength="500" />
        </label>
      </div>
    </Modal>
    <Modal
      v-model:open="capabilityEditorOpen"
      title="维护平台阶段与能力"
      :confirm-loading="capabilityEditorLoading"
      @ok="runtime.submitCapabilityEditor"
    >
      <Alert
        v-if="capabilityEditorError"
        class="mb-3"
        type="error"
        show-icon
        :message="capabilityEditorError"
      />
      <div class="grid gap-3">
        <label class="grid gap-1">
          目录阶段
          <Select
            v-model:value="capabilityForm.catalogStage"
            :options="[
              { label: '筹备中', value: 'preparing' },
              { label: '可记录', value: 'recordable' },
              { label: '可连接', value: 'connectable' },
              { label: '可交付', value: 'deliverable' },
            ]"
          />
        </label>
        <Checkbox v-model:checked="capabilityForm.allowAddAccount">允许记录账号</Checkbox>
        <Checkbox v-model:checked="capabilityForm.allowPrepare">允许准备发布包</Checkbox>
        <Checkbox v-model:checked="capabilityForm.allowSubmit">允许提交到平台</Checkbox>
        <label class="grid gap-1">
          停用或暂停原因
          <Input.TextArea
            :value="capabilityForm.disabledReason ?? ''"
            :rows="2"
            @update:value="capabilityForm.disabledReason = $event || null"
          />
        </label>
        <label class="grid gap-1">
          变更原因
          <Input.TextArea v-model:value="capabilityForm.reason" :rows="2" :maxlength="500" />
        </label>
      </div>
    </Modal>
    <Modal
      v-model:open="sceneEditorOpen"
      :title="sceneEditorMode === 'create' ? '新增发布场景' : '编辑场景名称'"
      :confirm-loading="sceneEditorLoading"
      @ok="runtime.submitSceneEditor"
    >
      <Alert
        v-if="sceneEditorError"
        class="mb-3"
        type="error"
        show-icon
        :message="sceneEditorError"
      />
      <div class="grid gap-3">
        <label class="grid gap-1">
          场景标识
          <Input
            v-model:value="sceneForm.sceneKey"
            :disabled="sceneEditorMode === 'edit'"
            placeholder="例如 douyin.video.submit"
          />
        </label>
        <label class="grid gap-1">
          场景名称
          <Input v-model:value="sceneForm.name" />
        </label>
        <template v-if="sceneEditorMode === 'create'">
          <label class="grid gap-1">
            目标内容形式
            <Select
              v-model:value="sceneForm.contentType"
              :options="[
                { label: '图文', value: 'article' },
                { label: '图片', value: 'image' },
                { label: '视频', value: 'video' },
                { label: '音频', value: 'audio' },
              ]"
            />
          </label>
          <label class="grid gap-1">
            表现子型
            <Input
              :value="sceneForm.presentationSubtype ?? ''"
              @update:value="sceneForm.presentationSubtype = $event || null"
            />
          </label>
          <label class="grid gap-1">
            交付通道
            <Select
              v-model:value="sceneForm.deliveryMode"
              :options="[
                { label: '服务端接口', value: 'serverApi' },
                { label: '客户端接力', value: 'clientHandoff' },
                { label: '材料导出', value: 'export' },
              ]"
            />
          </label>
          <label class="grid gap-1">
            交付动作
            <Select
              v-model:value="sceneForm.deliveryAction"
              :options="[
                { label: '保存草稿', value: 'saveDraft' },
                { label: '提交', value: 'submit' },
                { label: '客户端接力', value: 'handoff' },
                { label: '导出', value: 'export' },
              ]"
            />
          </label>
        </template>
        <label class="grid gap-1">
          变更原因
          <Input.TextArea v-model:value="sceneForm.reason" :rows="2" :maxlength="500" />
        </label>
      </div>
    </Modal>
  </Page>
</template>
