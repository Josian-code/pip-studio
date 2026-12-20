<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { RouterLink } from 'vue-router';
import {
  Alert,
  Button,
  Checkbox,
  Input,
  InputNumber,
  Modal,
  Pagination,
  Select,
  Table,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';
import { RefreshCw, Trash2 } from 'lucide-vue-next';

import { useSocialPlatformSceneRuntime } from '../model/useSocialPlatformSceneRuntime';
import type {
  PlatformApplicationHealth,
  SocialPlatform,
} from '../api/social-platform.api';
import type { PublishAttemptMonitor } from '#/features/publish';
import {
  getPublishSceneDependency,
  type PublishSceneDependency,
} from '#/features/publish';
import PlatformControlledReceiptPanel from './PlatformControlledReceiptPanel.vue';
import PlatformDeliveryObservationPanel from './PlatformDeliveryObservationPanel.vue';
import PlatformIntegrationEvidencePanel from './PlatformIntegrationEvidencePanel.vue';
import PlatformRuleReviewPanel from './PlatformRuleReviewPanel.vue';
import PlatformRuleVerificationPanel from './PlatformRuleVerificationPanel.vue';
import PlatformRuleCanaryPanel from './PlatformRuleCanaryPanel.vue';
import PlatformRuleGovernancePanel from './PlatformRuleGovernancePanel.vue';
import PlatformConnectionBootstrapPanel from './PlatformConnectionBootstrapPanel.vue';
import PlatformSceneResourcesPanel from './PlatformSceneResourcesPanel.vue';
import PlatformTestGrantPanel from './PlatformTestGrantPanel.vue';
import PlatformCapabilityInspector from './PlatformCapabilityInspector.vue';
import PlatformAccountAuthorizationPanel from './PlatformAccountAuthorizationPanel.vue';
import PublishAttemptResolutionPanel from '#/features/publish/ui/PublishAttemptResolutionPanel.vue';
import {
  getSocialPlatform,
  listPlatformApplicationHealth,
} from '../api/social-platform.api';
import { listPublishAttemptMonitor } from '#/features/publish';

const runtime = useSocialPlatformSceneRuntime();
const route = useRoute();
const initialTab = computed(() => {
  const value = route.query.tab;
  return typeof value === 'string' && value.trim() ? value : 'rules';
});
const {
  sceneKey,
  monitorWorkspaceId,
  monitorAttemptId,
  monitorRuleBundleId,
  permissionReady,
  permissionError,
  canRead,
  canEdit,
  canResourceEdit,
  canEvidence,
  canReview,
  canTestOperate,
  canVerify,
  canApprove,
  scene,
  sceneLoading,
  sceneError,
  canEmergencyDisable,
  disableOpen,
  disableSnapshot,
  disableReason,
  disableLoading,
  disableUncertain,
  disableError,
  disableSuccess,
  canConfirmDisable,
  rules,
  rulePage,
  ruleTotal,
  ruleLoading,
  ruleError,
  selectedRule,
  positiveFieldsText,
  negativeFieldsText,
  mediaChecked,
  positiveMediaText,
  negativeMediaText,
  offlineLoading,
  offlineError,
  offlineResult,
  offlineRecord,
  recoveredOfflineRun,
  offlineResolved,
  offlineRuns,
  offlineRunPage,
  offlineRunTotal,
  offlineHistoryLoading,
  offlineHistoryError,
  offlineRecording,
  offlineRecovering,
  offlineRecoveryError,
  offlineUncertain,
  offlineRequestId,
  evidence,
  evidencePage,
  evidenceTotal,
  evidenceLoading,
  evidenceError,
  exportEvidenceIds,
  exporting,
  exportError,
  adapter,
  adapterLoading,
  adapterError,
  ruleImpact,
  impactLoading,
  impactError,
  editorOpen,
  editorMode,
  editorText,
  editorSpec,
  editorReference,
  editorChanges,
  editorCatalog,
  editorCatalogCursor,
  editorCatalogLoading,
  editorCatalogError,
  editorApplications,
  editorApplicationsLoading,
  editorApplicationsError,
  configuredApplicationRequired,
  configuredApplicationMissing,
  configuredApplicationUnavailable,
  editorAdapter,
  editorAdapterLoading,
  editorAdapterError,
  editorCombination,
  editorReason,
  editorError,
  validatedHash,
  validating,
  saving,
  saveUncertain,
  savedRule,
  canSave,
  evidenceFormOpen,
  evidenceSourceType,
  evidenceReference,
  evidenceObservedAt,
  evidenceReviewDueAt,
  evidenceSummary,
  evidenceConflicts,
  evidenceReason,
  evidenceBindRule,
  evidenceSaving,
  evidenceSaveError,
  evidenceUncertain,
  evidenceSaved,
  evidenceBaseline,
  canAppendEvidence,
} = runtime;

const platform = ref<SocialPlatform | null>(null);
const platformLoading = ref(false);
const platformError = ref('');
const monitorTabRequested = ref(false);

const newFieldKey = ref<string>();
const newMediaRole = ref<string>();
watch(editorOpen, (open) => {
  if (open) {
    newFieldKey.value = undefined;
    newMediaRole.value = undefined;
  }
});
const MEDIA_LIMITS = [
  { key: 'minCount', label: '最少数量' },
  { key: 'maxCount', label: '最多数量' },
  { key: 'maxBytes', label: '单文件上限（字节）' },
  { key: 'minWidthPx', label: '最小宽（像素）' },
  { key: 'maxWidthPx', label: '最大宽（像素）' },
  { key: 'minHeightPx', label: '最小高（像素）' },
  { key: 'maxHeightPx', label: '最大高（像素）' },
] as const;
const requiredKeys = computed(() => {
  const value = editorSpec.value?.fieldsSchema.required;
  return Array.isArray(value) ? value : [];
});
const fieldOptions = computed(() =>
  Object.keys(editorCombination.value?.fields ?? {})
    .filter(
      (key) => !editorSpec.value?.fields.some((field) => field.key === key),
    )
    .map((key) => ({
      value: key,
      label: `${key} (${editorCombination.value?.fields[key]})`,
    })),
);
const mediaOptions = computed(() =>
  Object.keys(editorCombination.value?.mediaRoles ?? {})
    .filter(
      (role) =>
        !editorSpec.value?.mediaRules.some((rule) => rule.role === role),
    )
    .map((role) => ({ value: role, label: role })),
);
const adapterOptions = computed(() => {
  const options = editorCatalog.value.map((item) => ({
    value: item.adapterKey,
    label: `${item.adapterKey} v${item.version}`,
  }));
  const selected = editorSpec.value?.adapterKey;
  if (selected && !options.some((item) => item.value === selected))
    options.unshift({ value: selected, label: `${selected}（原规则）` });
  return options;
});
const applicationOptions = computed(() => {
  const options = editorApplications.value
    .filter((item) => item.status === 'active')
    .map((item) => ({
      value: item.applicationKey,
      label: `${item.applicationName} (${item.applicationKey})`,
    }));
  const selected = editorSpec.value?.protocolBinding?.applicationKey;
  if (
    selected &&
    !options.some((item) => item.value === selected)
  ) {
    const historical = editorApplications.value.find(
      (item) => item.applicationKey === selected,
    );
    options.unshift({
      value: selected,
      label: historical
        ? `${historical.applicationName} (${selected}，已停用)`
        : `${selected}（当前平台未登记）`,
    });
  }
  return options;
});
const styleOptions = computed(() =>
  Object.keys(editorCombination.value?.stylePolicies ?? {}).map((key) => ({
    value: key,
    label: key,
  })),
);
const styleVersionOptions = computed(() => {
  const versions =
    editorCombination.value?.stylePolicies[
      editorSpec.value?.stylePolicyKey ?? ''
    ] ?? [];
  return [
    ...new Set([
      ...versions.filter((version) => version > 0),
      editorSpec.value?.stylePolicyVersion,
    ].filter(
      (version): version is number =>
        typeof version === 'number' && version > 0,
    )),
  ].map((version) => ({ value: version, label: `v${version}` }));
});
const visibleEditorChanges = computed(() => editorChanges.value.slice(0, 30));

function fieldProperty(key: string) {
  const properties = editorSpec.value?.fieldsSchema.properties;
  if (
    !properties ||
    typeof properties !== 'object' ||
    Array.isArray(properties)
  )
    return null;
  const property = properties[key];
  return property && typeof property === 'object' && !Array.isArray(property)
    ? property
    : null;
}

function fieldType(key: string) {
  const type = fieldProperty(key)?.type;
  return typeof type === 'string' ? type : null;
}

function fieldMaxLength(key: string) {
  const length = fieldProperty(key)?.maxLength;
  return typeof length === 'number' ? length : undefined;
}

function stringEnum(key: string) {
  const values = fieldProperty(key)?.enum;
  return Array.isArray(values) &&
    values.every((item) => typeof item === 'string')
    ? values.join('\n')
    : null;
}

function selectAdapter(value: unknown) {
  if (typeof value === 'string') runtime.selectEditorAdapter(value);
}

function selectApplication(value: unknown) {
  if (typeof value === 'string')
    runtime.updateProtocolApplicationKey(value);
}

function selectConnection(value: unknown) {
  if (typeof value === 'string')
    runtime.updateRuleIdentity({ connectionStrategyKey: value });
}

function selectStyle(value: unknown) {
  if (typeof value !== 'string') return;
  const declaredVersions =
    editorCombination.value?.stylePolicies[value]?.filter(
      (version) => version > 0,
    ) ?? [];
  runtime.updateRuleIdentity({
    stylePolicyKey: value,
    stylePolicyVersion:
      declaredVersions[0] ?? editorSpec.value?.stylePolicyVersion ?? 1,
  });
}

function selectStyleVersion(value: unknown) {
  if (typeof value === 'number')
    runtime.updateRuleIdentity({ stylePolicyVersion: value });
}

function selectFieldSource(key: string, value: unknown) {
  if (
    value === 'content' ||
    value === 'account' ||
    value === 'material' ||
    value === 'user'
  )
    runtime.updateRuleField(key, { source: value });
}

function selectMediaMimes(role: string, value: unknown) {
  if (Array.isArray(value) && value.every((item) => typeof item === 'string'))
    runtime.updateMediaRule(role, { mimeTypes: value });
}

function applyScopes(event: FocusEvent) {
  const target = event.target;
  if (!(target instanceof HTMLInputElement)) return;
  runtime.updateRuleIdentity({
    requiredScopes: target.value
      .split(',')
      .map((value) => value.trim())
      .filter(Boolean),
  });
}

function applyFieldEnum(key: string, event: FocusEvent) {
  const target = event.target;
  if (target instanceof HTMLTextAreaElement)
    runtime.setRuleFieldEnum(key, target.value);
}

function addSelectedField() {
  if (!newFieldKey.value) return;
  runtime.addRuleField(newFieldKey.value);
  newFieldKey.value = undefined;
}

function addSelectedMediaRole() {
  if (!newMediaRole.value) return;
  runtime.addMediaRule(newMediaRole.value);
  newMediaRole.value = undefined;
}

function confirmRemoveField(key: string) {
  const textAtConfirm = editorText.value;
  Modal.confirm({
    title: `移除字段 ${key}？`,
    content:
      '将移除该字段定义及直接必填要求。复杂条件中的引用不会自动修改，需检查高级 JSON；保存前的结构校验会拦截悬空引用。',
    okText: '移除',
    okType: 'danger',
    cancelText: '保留',
    onOk: () => {
      if (editorOpen.value && editorText.value === textAtConfirm)
        runtime.removeRuleField(key);
    },
  });
}

const ruleColumns = [
  { title: '版本', dataIndex: 'versionNo', key: 'versionNo', width: 90 },
  { title: '状态', key: 'status', width: 110 },
  { title: '连接器', key: 'adapter', width: 170 },
  { title: '摘要', dataIndex: 'ruleHash', key: 'ruleHash', width: 340 },
  { title: '操作', key: 'actions', width: 100 },
];
const evidenceColumns = [
  { title: '导出', key: 'export', width: 80 },
  { title: '查阅时间', dataIndex: 'observedAt', key: 'observedAt', width: 210 },
  { title: '复查期限', key: 'reviewDueAt', width: 170 },
  { title: '种类', dataIndex: 'sourceType', key: 'sourceType', width: 140 },
  { title: '规则', dataIndex: 'ruleBundleId', key: 'ruleBundleId', width: 170 },
  {
    title: '来源',
    dataIndex: 'sourceReference',
    key: 'sourceReference',
    width: 300,
  },
  { title: '查阅范围及冲突', key: 'details', width: 400 },
];
const offlineRunColumns = [
  { title: '登记时间', dataIndex: 'createTime', key: 'createTime', width: 185 },
  { title: '记录 ID', dataIndex: 'id', key: 'id', width: 180 },
  { title: '结论', key: 'passed', width: 140 },
  { title: '适配器', key: 'adapter', width: 170 },
  { title: '操作', key: 'actions', width: 100 },
];
const selectedCombinations = computed(() => {
  if (!scene.value || !selectedRule.value || !adapter.value) return [];
  const spec = selectedRule.value.spec;
  return adapter.value.combinations.filter(
    (item) =>
      (spec.schemaVersion === 1
        ? item.identityMode === 'fixed'
        : item.identityMode === 'configured' && !!spec.protocolBinding &&
          item.protocolKey === spec.protocolBinding.protocolKey &&
          spec.protocolBinding.protocolContractVersion >= item.minProtocolContractVersion &&
          spec.protocolBinding.protocolContractVersion <= item.maxProtocolContractVersion) &&
      item.contentType === scene.value?.contentType &&
      item.presentationSubtype === scene.value.presentationSubtype &&
      item.deliveryMode === scene.value.deliveryMode &&
      item.deliveryAction === scene.value.deliveryAction &&
      item.successMeaning === scene.value.successMeaning &&
      item.connectionStrategyKeys.includes(spec.connectionStrategyKey) &&
      item.stylePolicies[spec.stylePolicyKey]?.includes(
        spec.stylePolicyVersion,
      ),
  );
});
const versionCompatible = computed(
  () =>
    !!selectedRule.value &&
    !!adapter.value &&
    adapter.value.version >= selectedRule.value.spec.minAdapterVersion &&
    adapter.value.version <= selectedRule.value.spec.maxAdapterVersion,
);

const applicationHealth = ref<PlatformApplicationHealth[]>([]);
const applicationHealthLoading = ref(false);
const applicationHealthError = ref('');
const attemptMonitor = ref<PublishAttemptMonitor[]>([]);
const attemptMonitorTotal = ref(0);
const attemptMonitorLoading = ref(false);
const selectedAttempt = ref<PublishAttemptMonitor | null>(null);
const attemptMonitorError = ref('');
const dependency = ref<PublishSceneDependency | null>(null);
const dependencyLoading = ref(false);
const dependencyError = ref('');

async function loadApplicationHealth() {
  if (!scene.value || applicationHealthLoading.value) return;
  applicationHealthLoading.value = true;
  applicationHealthError.value = '';
  try {
    const result = await listPlatformApplicationHealth({
      page: 1,
      pageSize: 100,
      platformKey: scene.value.platformKey,
    });
    applicationHealth.value = result.records;
  } catch (error) {
    applicationHealthError.value =
      error instanceof Error ? error.message : '平台应用诊断读取失败。';
  } finally {
    applicationHealthLoading.value = false;
  }
}

async function loadAttemptMonitor() {
  const currentScene = scene.value;
  const workspaceId = monitorWorkspaceId.value.trim();
  if (!currentScene || !workspaceId || attemptMonitorLoading.value) return;
  attemptMonitorLoading.value = true;
  attemptMonitorError.value = '';
  try {
    const result = await listPublishAttemptMonitor({
      workspaceId,
      platformKey: currentScene.platformKey,
      sceneKey: currentScene.sceneKey,
      page: 1,
      pageSize: 20,
    });
    attemptMonitor.value = result.records;
    selectedAttempt.value =
      selectedAttempt.value &&
      result.records.some(
        (item) => item.attemptId === selectedAttempt.value?.attemptId,
      )
        ? result.records.find(
            (item) => item.attemptId === selectedAttempt.value?.attemptId,
          ) || null
        : result.records[0] || null;
    attemptMonitorTotal.value = result.totalCount;
  } catch (error) {
    attemptMonitorError.value =
      error instanceof Error ? error.message : '平台运行记录读取失败。';
  } finally {
    attemptMonitorLoading.value = false;
  }
}

async function loadPlatformSummary() {
  if (!scene.value || platformLoading.value) return;
  platformLoading.value = true;
  platformError.value = '';
  try {
    platform.value = await getSocialPlatform(scene.value.platformKey);
  } catch (error) {
    platformError.value =
      error instanceof Error ? error.message : '平台目录状态读取失败。';
  } finally {
    platformLoading.value = false;
  }
}

async function loadSceneDependency() {
  if (!scene.value || dependencyLoading.value) return;
  dependencyLoading.value = true;
  dependencyError.value = '';
  try {
    dependency.value = await getPublishSceneDependency(scene.value.sceneKey);
  } catch (error) {
    dependency.value = null;
    dependencyError.value =
      error instanceof Error ? error.message : '场景接入依赖读取失败。';
  } finally {
    dependencyLoading.value = false;
  }
}

watch(
  () => scene.value?.platformKey,
  (value) => {
    if (value) {
      void loadPlatformSummary();
      void loadSceneDependency();
    }
  },
  { immediate: true },
);

watch(
  () => [rules.value, monitorRuleBundleId.value],
  () => {
    const id = monitorRuleBundleId.value;
    if (!id || monitorTabRequested.value) return;
    const target = rules.value.find((item) => item.ruleBundleId === id);
    if (!target) return;
    runtime.selectRule(target.ruleBundleId);
    monitorTabRequested.value = true;
  },
  { deep: false },
);
</script>

<template>
  <div class="min-w-0">
    <RouterLink :to="{ name: 'SocialPlatformManagement' }">
      返回平台目录
    </RouterLink>
    <Alert
      v-if="permissionError"
      class="mt-4"
      type="error"
      show-icon
      :message="permissionError"
    />
    <p v-if="!permissionReady" class="mt-4" role="status">正在读取管理权限…</p>
    <Alert
      v-else-if="!canRead && !permissionError"
      class="mt-4"
      type="warning"
      show-icon
      message="当前账号没有发布平台读取权限。"
    />
    <div v-else-if="canRead" class="mt-5 grid gap-5">
      <div class="flex flex-wrap items-start justify-between gap-3">
        <div class="min-w-0">
          <h2 class="text-xl font-semibold">{{ scene?.name || sceneKey }}</h2>
          <p class="mt-1 break-all text-sm text-muted-foreground">
            {{ scene?.platformKey }} / {{ sceneKey }}
          </p>
        </div>
        <div class="flex flex-wrap gap-2">
          <Button
            v-if="canEmergencyDisable"
            danger
            @click="runtime.beginEmergencyDisable()"
          >
            紧急停用
          </Button>
          <Button :loading="sceneLoading" @click="runtime.refresh()">
            <template #icon><RefreshCw :size="16" /></template>
            重新读取
          </Button>
        </div>
      </div>
      <Alert v-if="sceneError" type="error" show-icon :message="sceneError" />
      <Alert
        v-if="disableSuccess"
        type="success"
        show-icon
        message="场景已紧急停用。历史提交和回执仍需继续查询；重新开放必须经过规则治理。"
      />
      <Alert
        v-if="disableUncertain && !disableOpen"
        type="warning"
        show-icon
        message="停用结果尚不明确，已重新读取场景状态。请核对后再处理，不要重复提交。"
      />
      <div
        v-if="offlineRequestId"
        class="flex min-w-0 flex-wrap items-center gap-2 border-y border-border py-3"
      >
        <p class="min-w-0 flex-1 break-all text-sm">
          离线登记原请求：{{ offlineRequestId }} ·
          {{
            offlineRecovering
              ? '正在只读核对'
              : offlineResolved
                ? '已有持久记录'
                : '结果待核对'
          }}
          <span v-if="recoveredOfflineRun">
            · 规则 {{ recoveredOfflineRun.result.ruleBundleId }} · 记录
            {{ recoveredOfflineRun.id }}
          </span>
        </p>
        <Button
          :loading="offlineRecovering"
          :disabled="offlineRecording || offlineRecovering"
          @click="runtime.recoverOfflineRun()"
        >
          只读回查
        </Button>
        <Button
          v-if="offlineResolved"
          :disabled="offlineRecording || offlineRecovering"
          @click="runtime.clearOfflineRequest()"
        >
          结束核对
        </Button>
        <Alert
          v-if="offlineRecoveryError || offlineUncertain"
          class="w-full"
          type="warning"
          show-icon
          :message="
            offlineRecoveryError || '结果仍不明确；保留原请求键，不要重新登记。'
          "
        />
      </div>
      <dl
        v-if="scene"
        class="grid gap-x-5 gap-y-2 text-sm sm:grid-cols-2 xl:grid-cols-4"
      >
        <div>
          <dt class="text-muted-foreground">作品形式</dt>
          <dd>{{ scene.contentType }}</dd>
        </div>
        <div>
          <dt class="text-muted-foreground">交付通道 / 动作</dt>
          <dd>{{ scene.deliveryMode }} / {{ scene.deliveryAction }}</dd>
        </div>
        <div>
          <dt class="text-muted-foreground">生效规则 ID</dt>
          <dd class="break-all">{{ scene.currentRuleBundleId || '无' }}</dd>
        </div>
        <div>
          <dt class="text-muted-foreground">灰度规则 ID</dt>
          <dd class="break-all">{{ scene.canaryRuleBundleId || '无' }}</dd>
        </div>
        <div>
          <dt class="text-muted-foreground">场景状态</dt>
          <dd>
            {{
              scene.emergencyDisabled
                ? '已紧急停用'
                : scene.disabled
                  ? '新规则链路未开放'
                  : '新规则链路开放'
            }}
          </dd>
        </div>
      </dl>
      <Alert
        v-if="platformError"
        type="warning"
        show-icon
        :message="platformError"
      />
      <section
        v-if="platform"
        class="grid gap-2 border-y border-border py-3"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-sm font-semibold">平台当前状态</h3>
          <Button
            :loading="platformLoading"
            aria-label="刷新平台状态"
            @click="loadPlatformSummary"
          >
            <template #icon><RefreshCw :size="16" /></template>
          </Button>
        </div>
        <div class="flex flex-wrap gap-2 text-sm">
          <Tag
            :color="platform.status === 'active' ? 'green' : 'default'"
          >
            {{ platform.status === 'active' ? '平台已开放' : '平台已停用' }}
          </Tag>
          <Tag
            :color="platform.runtimeStatus === 'healthy' ? 'green' : 'orange'"
          >
            适配器：{{ platform.runtimeStatus }}
          </Tag>
          <Tag
            :color="
              platform.effectiveCapabilityStatus === 'deliverable'
                ? 'green'
                : platform.effectiveCapabilityStatus === 'preparable'
                  ? 'blue'
                  : 'orange'
            "
            :title="platform.effectiveCapabilityReason || undefined"
          >
            当前能力：{{ platform.effectiveCapabilityStatus }}
          </Tag>
          <span class="text-muted-foreground">
            {{ platform.effectiveCapabilityReason || '暂无原因说明' }}
          </span>
        </div>
      </section>
      <section class="grid gap-2 border-b border-border py-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 class="text-sm font-semibold">场景接入依赖</h3>
            <p class="text-sm text-muted-foreground">
              只读检查当前规则、适配器、准备/提交流水线、接入应用和资源配置。
            </p>
          </div>
          <Button
            :loading="dependencyLoading"
            aria-label="刷新场景接入依赖"
            @click="loadSceneDependency"
          >
            <template #icon><RefreshCw :size="16" /></template>
          </Button>
        </div>
        <Alert
          v-if="dependencyError"
          type="error"
          show-icon
          :message="dependencyError"
        />
        <div v-if="dependency" class="grid gap-2">
          <div class="flex flex-wrap gap-2 text-sm">
            <Tag :color="dependency.ruleBundleId ? 'green' : 'orange'">
              {{ dependency.ruleBundleId ? `规则 v${dependency.ruleVersionNo}` : '无生效规则' }}
            </Tag>
            <Tag :color="dependency.platformIdentitySupported ? 'green' : 'red'">
              {{ dependency.platformIdentitySupported ? '适配器已声明平台' : '缺少平台适配器' }}
            </Tag>
            <Tag :color="dependency.workerReady ? 'green' : 'red'">
              {{ dependency.workerReady ? '执行实例就绪' : '执行实例未就绪' }}
            </Tag>
            <Tag :color="dependency.preparationIntegrated ? 'green' : 'red'">
              {{ dependency.preparationIntegrated ? '准备链路已接入' : '准备链路缺失' }}
            </Tag>
            <Tag :color="dependency.submissionIntegrated ? 'green' : 'red'">
              {{ dependency.submissionIntegrated ? '提交链路已接入' : '提交链路缺失' }}
            </Tag>
            <Tag v-if="dependency.applicationRequired" :color="dependency.applicationAvailable ? 'green' : 'red'">
              {{ dependency.applicationAvailable ? '接入应用可用' : '接入应用不可用' }}
            </Tag>
            <Tag :color="dependency.resourcesAvailable ? 'green' : 'red'">
              {{ dependency.resourcesAvailable ? '资源配置可用' : '资源配置缺失' }}
            </Tag>
          </div>
          <div class="text-xs text-muted-foreground">
            适配器：{{ dependency.adapterKey || '未绑定' }}
            <span v-if="dependency.adapterVersion"> · v{{ dependency.adapterVersion }}</span>
          </div>
          <Alert
            v-if="dependency.blockers.length"
            type="warning"
            show-icon
            message="当前场景仍有接入缺口"
            :description="dependency.blockers.map((item) => item.message).join('；')"
          />
          <Alert
            v-else
            type="success"
            show-icon
            message="当前场景的本地接入依赖已满足"
          />
        </div>
      </section>
      <PlatformCapabilityInspector
        v-if="scene"
        :scene-key="scene.sceneKey"
        :content-type="scene.contentType"
      />
      <Alert
        v-if="savedRule"
        type="success"
        show-icon
        :message="`已保存草稿版本 ${savedRule.versionNo}，尚未验证或生效。`"
      />
      <Tabs :active-key="initialTab">
        <TabPane key="rules" tab="规则版本">
          <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
            <p class="text-sm text-muted-foreground">
              结构校验不代表平台接入或真实投递通过。
            </p>
            <Button
              v-if="canEdit && scene"
              @click="runtime.beginDraft('create')"
            >
              {{ selectedRule ? '基于所选版本新建草稿' : '新建规则草稿' }}
            </Button>
          </div>
          <Alert
            v-if="ruleError"
            class="mb-3"
            type="error"
            show-icon
            :message="ruleError"
          />
          <Table
            :columns="ruleColumns"
            :data-source="rules"
            :loading="ruleLoading"
            :pagination="false"
            :scroll="{ x: 810 }"
            row-key="ruleBundleId"
          >
            <template #bodyCell="{ column, record }">
              <Tag
                v-if="column.key === 'status'"
                :color="record.status === 'active' ? 'green' : 'default'"
              >
                {{ record.status }}
              </Tag>
              <span v-else-if="column.key === 'adapter'"
                >{{ record.spec.adapterKey }} v{{
                  record.spec.minAdapterVersion
                }}–{{ record.spec.maxAdapterVersion }}</span
              >
              <code
                v-else-if="column.key === 'ruleHash'"
                class="break-all text-xs"
                >{{ record.ruleHash }}</code
              >
              <Button
                v-else-if="column.key === 'actions'"
                type="link"
                @click="runtime.selectRule(record.ruleBundleId)"
              >
                查看
              </Button>
            </template>
          </Table>
          <Pagination
            class="mt-4 text-right"
            :current="rulePage"
            :page-size="20"
            :total="ruleTotal"
            :show-size-changer="false"
            @change="runtime.loadRules($event)"
          />
          <section
            v-if="selectedRule"
            class="mt-5 grid gap-3 border-t border-border pt-4"
          >
            <div class="flex flex-wrap items-start justify-between gap-2">
              <div>
                <h3 class="text-base font-semibold">
                  版本 {{ selectedRule.versionNo }}
                </h3>
                <p class="text-sm text-muted-foreground">
                  {{ selectedRule.status }} · ID
                  {{ selectedRule.ruleBundleId }} · CAS
                  {{ selectedRule.version }}
                  <span
                    v-if="
                      scene?.currentRuleBundleId === selectedRule.ruleBundleId
                    "
                  >
                    · 当前生效指针</span
                  >
                </p>
              </div>
              <Button
                v-if="canEdit && selectedRule.status === 'draft'"
                @click="runtime.beginDraft('update')"
              >
                编辑此草稿
              </Button>
            </div>
            <section
              v-if="scene"
              class="grid gap-2 border-t border-border pt-4"
            >
              <div class="flex flex-wrap items-center justify-between gap-2">
                <h4 class="text-sm font-semibold">当前发布目标影响</h4>
                <Button
                  :loading="impactLoading"
                  @click="runtime.loadImpact(selectedRule, scene)"
                >
                  <template #icon><RefreshCw :size="16" /></template>
                  重新统计
                </Button>
              </div>
              <Alert
                v-if="impactError"
                type="warning"
                show-icon
                :message="impactError"
              />
              <dl
                v-if="ruleImpact && !impactLoading"
                class="grid gap-x-5 gap-y-2 text-sm sm:grid-cols-2 xl:grid-cols-3"
              >
                <div>
                  <dt class="text-muted-foreground">未移出目标</dt>
                  <dd>{{ ruleImpact.targetCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">尚未确认</dt>
                  <dd>{{ ruleImpact.unconfirmedTargetCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">现行包版本</dt>
                  <dd>{{ ruleImpact.currentPackageCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">使用所选规则</dt>
                  <dd>{{ ruleImpact.selectedRulePackageCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">使用其他规则</dt>
                  <dd>{{ ruleImpact.otherRulePackageCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">包引用缺失或不一致</dt>
                  <dd>{{ ruleImpact.missingCurrentPackageCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">占用待执行</dt>
                  <dd>{{ ruleImpact.reservedClaimCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">占用结果未知</dt>
                  <dd>{{ ruleImpact.unknownClaimCount }}</dd>
                </div>
                <div>
                  <dt class="text-muted-foreground">正在执行的尝试</dt>
                  <dd>{{ ruleImpact.runningAttemptCount }}</dd>
                </div>
              </dl>
              <p class="text-xs text-muted-foreground">
                当前数据库中未移出目标的只读计数，阶段可能重叠；不包括历史包版本、已移出目标或外部平台状态，也不代表规则可以生效。
              </p>
            </section>
            <div class="flex flex-wrap items-center gap-3">
              <Button
                :loading="exporting"
                @click="runtime.exportSelectedRule()"
              >
                导出所选版本
              </Button>
              <span class="text-sm text-muted-foreground">
                附带
                {{ exportEvidenceIds.length }}
                条明确选中的公开引用；不导出账号或密钥
              </span>
            </div>
            <Alert
              v-if="exportError"
              type="error"
              show-icon
              :message="exportError"
            />
            <section class="grid gap-3 border-t border-border pt-4">
              <h4 class="text-sm font-semibold">离线样例检查</h4>
              <div class="grid gap-3 lg:grid-cols-2">
                <label class="grid gap-1">
                  <span>预期通过的合成字段 JSON</span>
                  <Input.TextArea
                    v-model:value="positiveFieldsText"
                    :rows="5"
                    :maxlength="16384"
                    :disabled="offlineRecording"
                  />
                </label>
                <label class="grid gap-1">
                  <span>预期拒绝的合成字段 JSON</span>
                  <Input.TextArea
                    v-model:value="negativeFieldsText"
                    :rows="5"
                    :maxlength="16384"
                    :disabled="offlineRecording"
                  />
                </label>
              </div>
              <Checkbox
                :checked="mediaChecked"
                :disabled="offlineRecording"
                @change="runtime.setOfflineMediaChecked($event.target.checked)"
              >
                检查合成图片元数据
              </Checkbox>
              <div v-if="mediaChecked" class="grid gap-3 lg:grid-cols-2">
                <label class="grid min-w-0 gap-1">
                  <span>预期接受的角色与图片规格 JSON</span>
                  <Input.TextArea
                    v-model:value="positiveMediaText"
                    :rows="5"
                    :maxlength="16384"
                    :disabled="offlineRecording"
                  />
                </label>
                <label class="grid min-w-0 gap-1">
                  <span>预期拒绝的角色与图片规格 JSON</span>
                  <Input.TextArea
                    v-model:value="negativeMediaText"
                    :rows="5"
                    :maxlength="16384"
                    :disabled="offlineRecording"
                  />
                </label>
              </div>
              <Button
                :loading="offlineLoading"
                :disabled="offlineLoading || offlineRecording"
                @click="runtime.checkOffline()"
              >
                检查所选版本
              </Button>
              <Button
                v-if="canEvidence"
                :loading="offlineRecording"
                :disabled="
                  offlineLoading || offlineRecording || !!offlineRequestId
                "
                @click="runtime.recordOfflineRun()"
              >
                登记离线检查
              </Button>
              <Alert
                v-if="offlineError"
                type="error"
                show-icon
                :message="offlineError"
              />
              <div
                v-if="offlineResult && !offlineLoading"
                class="grid gap-2 text-sm"
              >
                <Alert
                  :type="offlineResult.passed ? 'success' : 'warning'"
                  show-icon
                  :message="
                    offlineResult.passed
                      ? offlineResult.projectionChecked
                        ? offlineResult.mediaChecked
                          ? '本实例字段、图片元数据、合成平台投影与静态声明检查通过；未核对真实图片或平台。'
                          : '本实例字段、合成平台投影与静态声明检查通过；媒体未检查，尚无真实验证。'
                        : offlineResult.mediaChecked
                          ? '旧版记录的字段与图片元数据静态检查通过；未执行合成平台投影，尚无真实验证。'
                          : '旧版记录的字段静态检查通过；未执行合成平台投影和媒体检查，尚无真实验证。'
                      : '离线检查存在样例偏差或静态能力缺口。'
                  "
                />
                <p v-for="item in offlineResult.samples" :key="item.name">
                  {{ item.name }} 字段：预期{{
                    item.expectedAccepted ? '接受' : '拒绝'
                  }}，实际{{ item.accepted ? '接受' : '拒绝' }}
                  <span v-if="item.expectedMediaAccepted !== null">
                    ；图片规格：预期{{
                      item.expectedMediaAccepted ? '接受' : '拒绝'
                    }}，实际{{ item.mediaAccepted ? '接受' : '拒绝' }}
                  </span>
                </p>
                <p v-if="offlineResult.missingCapabilities.length">
                  能力缺口：{{ offlineResult.missingCapabilities.join('、') }}
                </p>
                <p v-if="!offlineResult.platformIdentitySupported">
                  当前连接器未声明支持此平台身份。
                </p>
              </div>
              <div v-if="offlineRecord" class="grid gap-2 text-sm">
                <Alert
                  :type="offlineRecord.result.passed ? 'success' : 'warning'"
                  show-icon
                  :message="
                    offlineRecord.result.passed
                      ? offlineRecord.result.projectionChecked
                        ? offlineRecord.result.mediaChecked
                          ? '已记录本实例字段、图片规格与合成平台投影检查通过；不代表真实素材或平台通过。'
                          : '已记录本实例字段与合成平台投影检查通过；媒体未检查，不代表真实联调或上线资格。'
                        : offlineRecord.result.mediaChecked
                          ? '已记录旧版字段与图片规格静态检查通过；未执行合成平台投影，不代表真实联调或上线资格。'
                          : '已记录旧版字段静态检查通过；未执行合成平台投影和媒体检查，不代表真实联调或上线资格。'
                      : '已记录离线检查未通过；需核对样例和静态能力缺口。'
                  "
                />
                <p class="break-all">
                  记录 {{ offlineRecord.id }} · {{ offlineRecord.createTime }} ·
                  {{ offlineRecord.adapterKey }} v{{
                    offlineRecord.result.adapterVersion ?? '未知'
                  }}
                </p>
                <p
                  v-for="(item, index) in offlineRecord.result.samples"
                  :key="index"
                >
                  样例 {{ index + 1 }} 字段：预期{{
                    item.expectedAccepted ? '接受' : '拒绝'
                  }}，实际{{ item.accepted ? '接受' : '拒绝' }}
                  <span v-if="item.expectedMediaAccepted !== null">
                    ；图片规格：预期{{
                      item.expectedMediaAccepted ? '接受' : '拒绝'
                    }}，实际{{ item.mediaAccepted ? '接受' : '拒绝' }}
                  </span>
                </p>
                <p v-if="offlineRecord.result.missingCapabilities.length">
                  能力缺口：{{
                    offlineRecord.result.missingCapabilities.join('、')
                  }}
                </p>
              </div>
              <div class="mt-3 border-t border-border pt-3">
                <div
                  class="mb-2 flex flex-wrap items-center justify-between gap-2"
                >
                  <h4 class="text-sm font-semibold">离线检查记录</h4>
                  <Button
                    :loading="offlineHistoryLoading"
                    @click="runtime.loadOfflineRuns(selectedRule, 1)"
                  >
                    <template #icon><RefreshCw :size="16" /></template>
                    重新读取
                  </Button>
                </div>
                <Alert
                  v-if="offlineHistoryError"
                  type="error"
                  show-icon
                  :message="offlineHistoryError"
                />
                <Table
                  :columns="offlineRunColumns"
                  :data-source="offlineRuns"
                  :loading="offlineHistoryLoading"
                  :pagination="false"
                  :scroll="{ x: 780 }"
                  row-key="id"
                >
                  <template #bodyCell="{ column, record }">
                    <Tag
                      v-if="column.key === 'passed'"
                      :color="record.result.passed ? 'green' : 'orange'"
                    >
                      {{ record.result.passed ? '离线通过' : '未通过' }}
                    </Tag>
                    <span v-else-if="column.key === 'adapter'">
                      {{ record.adapterKey }} v{{
                        record.result.adapterVersion ?? '未知'
                      }}
                      ·
                      {{
                        record.result.projectionChecked
                          ? '含合成投影'
                          : '旧版未投影'
                      }}
                      ·
                      {{ record.result.mediaChecked ? '含图片规格' : '仅字段' }}
                    </span>
                    <Button
                      v-else-if="column.key === 'actions'"
                      type="link"
                      @click="runtime.viewOfflineRun(record.id)"
                    >
                      查看
                    </Button>
                  </template>
                </Table>
                <Pagination
                  class="mt-3 text-right"
                  :current="offlineRunPage"
                  :page-size="20"
                  :total="offlineRunTotal"
                  :show-size-changer="false"
                  @change="runtime.loadOfflineRuns(selectedRule, $event)"
                />
              </div>
            </section>
            <PlatformConnectionBootstrapPanel
              :scene="scene"
              :rule="selectedRule"
              :can-review="canReview"
              :can-test-operate="canTestOperate"
            />
            <PlatformTestGrantPanel
              :scene="scene"
              :rule="selectedRule"
              :can-read="canRead"
              :can-review="canReview"
            />
            <dl class="grid gap-2 text-sm sm:grid-cols-2">
              <div>
                <dt class="text-muted-foreground">连接策略</dt>
                <dd>{{ selectedRule.spec.connectionStrategyKey }}</dd>
              </div>
              <div>
                <dt class="text-muted-foreground">样式策略</dt>
                <dd>
                  {{ selectedRule.spec.stylePolicyKey }} v{{
                    selectedRule.spec.stylePolicyVersion
                  }}
                </dd>
              </div>
              <div>
                <dt class="text-muted-foreground">字段数 / 媒体角色数</dt>
                <dd>
                  {{ selectedRule.spec.fields.length }} /
                  {{ selectedRule.spec.mediaRules.length }}
                </dd>
              </div>
              <div>
                <dt class="text-muted-foreground">所需授权 scope</dt>
                <dd class="break-all">
                  {{ selectedRule.spec.requiredScopes.join('、') || '无' }}
                </dd>
              </div>
            </dl>
            <details>
              <summary class="cursor-pointer text-sm">查看完整规则结构</summary>
              <pre
                class="mt-2 max-h-96 overflow-auto whitespace-pre-wrap break-all rounded bg-muted p-3 text-xs"
                >{{ JSON.stringify(selectedRule.spec, null, 2) }}</pre
              >
            </details>
          </section>
        </TabPane>
        <TabPane key="resources" tab="字段与媒体">
          <PlatformSceneResourcesPanel
            v-if="scene"
            :can-read="canRead"
            :can-edit="canResourceEdit"
            :content-type="scene.contentType"
            :platform-key="scene.platformKey"
            :scene-key="scene.sceneKey"
          />
          <p v-else class="text-sm text-muted-foreground">
            正在读取场景信息…
          </p>
        </TabPane>
        <TabPane key="delivery-observation" tab="投递观察">
          <PlatformControlledReceiptPanel :scene="scene" :rule="selectedRule" :can-read="canRead" :can-evidence="canEvidence" />
          <PlatformDeliveryObservationPanel
            v-if="scene?.deliveryAction === 'saveDraft'"
            :scene="scene"
            :rule="selectedRule"
            :can-read="canRead"
            :can-evidence="canEvidence"
            :initial-workspace-id="monitorWorkspaceId"
            :initial-attempt-id="monitorAttemptId"
          />
        </TabPane>
        <TabPane key="integration-evidence" tab="联调材料">
          <PlatformIntegrationEvidencePanel
            :scene="scene"
            :rule="selectedRule"
            :can-read="canRead"
            :can-evidence="canEvidence"
            :can-review="canReview"
          />
        </TabPane>
        <TabPane key="rule-review" tab="独立评审">
          <PlatformRuleReviewPanel
            :scene="scene"
            :rule="selectedRule"
            :can-read="canRead"
            :can-review="canReview"
            :can-edit="canEdit"
          />
        </TabPane>
        <TabPane key="rule-verification" tab="规则验证">
          <PlatformRuleVerificationPanel
            :scene="scene"
            :rule="selectedRule"
            :can-read="canRead"
            :can-verify="canVerify"
          />
        </TabPane>
        <TabPane key="rule-canary" tab="单账号灰度">
          <PlatformRuleCanaryPanel
            :scene="scene"
            :rule="selectedRule"
            :can-read="canRead"
            :can-approve="canApprove"
            :on-changed="runtime.refresh"
          />
        </TabPane>
        <TabPane key="rule-governance" tab="测试规则生效/回滚">
          <PlatformRuleGovernancePanel
            :scene="scene"
            :rule="selectedRule"
            :can-read="canRead"
            :can-approve="canApprove"
            :can-review="canReview"
            :on-changed="runtime.refresh"
          />
        </TabPane>
        <TabPane key="evidence" tab="查阅证据">
          <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
            <p class="text-sm text-muted-foreground">
              资料记录不代表账号授权、真实联调或上线验收。
            </p>
            <Button
              v-if="canEvidence"
              :disabled="!scene || evidenceUncertain"
              @click="runtime.beginEvidence()"
            >
              登记查阅资料
            </Button>
          </div>
          <Alert
            v-if="evidenceSaved"
            class="mb-3"
            type="success"
            show-icon
            message="已登记查阅资料；规则状态与场景开关未改变。"
          />
          <Alert
            v-if="evidenceUncertain"
            class="mb-3"
            type="warning"
            show-icon
            message="本次登记结果不明确，请核对证据列表；当前页面不会重复追加。"
          />
          <Alert
            v-if="evidenceError"
            class="mb-3"
            type="error"
            show-icon
            :message="evidenceError"
          />
          <Table
            :columns="evidenceColumns"
            :data-source="evidence"
            :loading="evidenceLoading"
            :pagination="false"
            :scroll="{ x: 1100 }"
            row-key="id"
          >
            <template #bodyCell="{ column, record }">
              <Checkbox
                v-if="column.key === 'export' && selectedRule"
                :checked="exportEvidenceIds.includes(record.id)"
                :disabled="
                  (!!record.ruleBundleId &&
                    (record.ruleBundleId !== selectedRule.ruleBundleId ||
                      record.ruleHash !== selectedRule.ruleHash)) ||
                  (exportEvidenceIds.length >= 16 &&
                    !exportEvidenceIds.includes(record.id))
                "
                :aria-label="`选择导出证据 ${record.id}`"
                @change="
                  runtime.toggleExportEvidence(record.id, $event.target.checked)
                "
              />
              <div
                v-else-if="column.key === 'details'"
                class="min-w-0 whitespace-pre-wrap break-words"
              >
                {{ record.summary }}
                <p v-if="record.conflicts" class="mt-1 text-destructive">
                  待核冲突：{{ record.conflicts }}
                </p>
              </div>
              <span v-else-if="column.key === 'ruleBundleId'">{{
                record.ruleBundleId || '场景通用'
              }}</span>
              <span
                v-else-if="column.key === 'sourceReference'"
                class="break-all"
                >{{ record.sourceReference }}</span
              >
              <Tag
                v-else-if="column.key === 'reviewDueAt'"
                :color="
                  !record.reviewDueAt
                    ? 'default'
                    : new Date(record.reviewDueAt).getTime() <= Date.now()
                      ? 'red'
                      : new Date(record.reviewDueAt).getTime() <=
                          Date.now() + 14 * 24 * 60 * 60 * 1000
                        ? 'orange'
                        : 'green'
                "
              >
                {{
                  !record.reviewDueAt
                    ? '未设置'
                    : new Date(record.reviewDueAt).getTime() <= Date.now()
                      ? '已到期'
                      : new Date(record.reviewDueAt).toLocaleString()
                }}
              </Tag>
            </template>
          </Table>
          <Pagination
            class="mt-4 text-right"
            :current="evidencePage"
            :page-size="20"
            :total="evidenceTotal"
            :show-size-changer="false"
            @change="runtime.loadEvidence($event)"
          />
        </TabPane>
        <TabPane key="adapter" tab="适配器声明">
          <p class="mb-3 text-sm text-muted-foreground">
            选择规则版本后查看本 API 实例的代码声明；不证明 Worker
            部署一致、字段和媒体完整兼容或真实账号可提交。
          </p>
          <Alert
            v-if="adapterError"
            class="mb-3"
            type="error"
            show-icon
            :message="adapterError"
          />
          <p v-if="adapterLoading" role="status">正在读取适配器声明…</p>
          <p v-else-if="!selectedRule">请先在规则版本中选择一个版本。</p>
          <div v-else-if="adapter" class="grid gap-3">
            <dl class="grid gap-2 text-sm sm:grid-cols-2">
              <div>
                <dt class="text-muted-foreground">连接器 / 代码版本</dt>
                <dd>{{ adapter.adapterKey }} / {{ adapter.version }}</dd>
              </div>
              <div>
                <dt class="text-muted-foreground">平台身份</dt>
                <dd>
                  {{
                    adapter.platformIdentitySupported
                      ? '代码已声明'
                      : selectedRule.spec.schemaVersion === 2
                        ? '需规则绑定与依赖核查'
                        : '代码未声明'
                  }}
                </dd>
              </div>
              <div>
                <dt class="text-muted-foreground">规则版本范围</dt>
                <dd>
                  {{
                    versionCompatible
                      ? '当前代码版本在规则范围内'
                      : '当前代码版本不在规则范围内'
                  }}
                </dd>
              </div>
              <div>
                <dt class="text-muted-foreground">结果查询</dt>
                <dd>
                  {{
                    adapter.resultQuerySupported ? '代码声明支持' : '代码未声明'
                  }}
                </dd>
              </div>
            </dl>
            <Alert
              v-if="
                (selectedRule.spec.schemaVersion === 1 && !adapter.platformIdentitySupported) ||
                !versionCompatible ||
                selectedCombinations.length === 0
              "
              type="warning"
              show-icon
              message="当前规则与本实例的身份、版本、场景、连接或样式声明未匹配；不能据此开放发送。"
            />
            <div
              v-for="(item, index) in selectedCombinations"
              :key="index"
              class="border-t border-border pt-3 text-sm"
            >
              <p>
                {{ item.contentType }} · {{ item.deliveryMode }} /
                {{ item.deliveryAction }} · {{ item.successMeaning }}
              </p>
              <p v-if="item.identityMode === 'configured'" class="text-muted-foreground">
                受控协议：{{ item.protocolKey }} · 契约版本
                {{ item.minProtocolContractVersion }}～{{ item.maxProtocolContractVersion }}
              </p>
              <p class="text-muted-foreground">
                版本化准备：{{
                  item.versionedPreparationSupported ? '已声明' : '未声明'
                }}； 冻结投递：{{
                  item.frozenSubmissionSupported ? '已声明' : '未声明'
                }}
              </p>
            </div>
          </div>
        </TabPane>
        <TabPane key="application-health" tab="应用运行诊断">
          <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
            <p class="text-sm text-muted-foreground">
              只读聚合当前平台应用配置、适配器心跳和第三方探测结果；不读取租户账号授权，不代表真实发布成功。
            </p>
            <Button
              :loading="applicationHealthLoading"
              @click="loadApplicationHealth"
            >
              <template #icon><RefreshCw :size="16" /></template>
              读取诊断
            </Button>
          </div>
          <Alert
            v-if="applicationHealthError"
            type="warning"
            show-icon
            :message="applicationHealthError"
          />
          <Table
            :data-source="applicationHealth"
            :loading="applicationHealthLoading"
            :pagination="false"
            :scroll="{ x: 1100 }"
            row-key="id"
            :columns="[
              { title: '应用', dataIndex: 'applicationName', key: 'applicationName' },
              { title: '配置', key: 'configurationStatus' },
              { title: '适配器', key: 'adapterStatus' },
              { title: '第三方探测', key: 'providerProbeStatus' },
              { title: '总体', key: 'overallStatus' },
              { title: '原因', dataIndex: 'blockedReason', key: 'blockedReason' },
            ]"
          >
            <template #bodyCell="{ column, record }">
              <Tag
                v-if="column.key === 'configurationStatus'"
                :color="record.configurationStatus === 'ready' ? 'green' : 'orange'"
              >
                {{ record.configurationStatus }}
              </Tag>
              <Tag
                v-else-if="column.key === 'adapterStatus'"
                :color="record.adapterStatus === 'healthy' ? 'green' : 'orange'"
              >
                {{ record.adapterStatus }}
              </Tag>
              <Tag
                v-else-if="column.key === 'providerProbeStatus'"
                :color="record.providerProbeStatus === 'healthy' ? 'green' : 'orange'"
              >
                {{ record.providerProbeStatus }}
              </Tag>
              <Tag
                v-else-if="column.key === 'overallStatus'"
                :color="record.overallStatus === 'ready' ? 'green' : 'orange'"
              >
                {{ record.overallStatus }}
              </Tag>
              <span
                v-else-if="column.key === 'blockedReason'"
                class="break-words text-xs"
              >
                {{ record.blockedReason || '-' }}
              </span>
            </template>
          </Table>
          <div class="mt-5 border-t border-border pt-4">
            <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 class="text-sm font-semibold">平台投递运行摘要</h3>
                <p class="text-sm text-muted-foreground">
                  仅查询明确 Workspace 的脱敏 Attempt；失败、审核拒绝和结果未知保持区分。
                </p>
              </div>
              <Button
                :disabled="!monitorWorkspaceId.trim()"
                :loading="attemptMonitorLoading"
                @click="loadAttemptMonitor"
              >
                <template #icon><RefreshCw :size="16" /></template>
                读取运行记录
              </Button>
            </div>
            <Alert
              v-if="!monitorWorkspaceId.trim()"
              type="info"
              show-icon
              message="请先填写上方的 Workspace ID，再读取当前平台的运行记录。"
            />
            <Alert
              v-if="attemptMonitorError"
              type="warning"
              show-icon
              :message="attemptMonitorError"
            />
            <Table
              :data-source="attemptMonitor"
              :loading="attemptMonitorLoading"
              :pagination="false"
              :scroll="{ x: 1100 }"
              row-key="attemptId"
              :columns="[
                { title: 'Attempt', dataIndex: 'attemptId', key: 'attemptId' },
                { title: '场景', dataIndex: 'sceneKey', key: 'sceneKey' },
                { title: '适配器', dataIndex: 'adapterKey', key: 'adapterKey' },
                { title: '状态', key: 'status' },
                { title: '失败分类', dataIndex: 'failureCategory', key: 'failureCategory' },
                { title: '步骤', dataIndex: 'step', key: 'step' },
                { title: '开始时间', dataIndex: 'startedTime', key: 'startedTime' },
              ]"
            >
              <template #bodyCell="{ column, record }">
                <Tag
                  v-if="column.key === 'status'"
                  :color="record.status === 'succeeded' ? 'green' : record.status === 'running' ? 'blue' : 'orange'"
                >
                  {{ record.status || 'unknown' }}
                </Tag>
              </template>
            </Table>
            <div
              v-if="attemptMonitor.length"
              class="mt-3 grid gap-2 border-t border-border pt-3"
            >
              <p class="text-sm font-medium">选择一条运行记录查看处置建议</p>
              <div class="flex flex-wrap gap-2">
                <Button
                  v-for="record in attemptMonitor"
                  :key="record.attemptId"
                  size="small"
                  :type="
                    selectedAttempt?.attemptId === record.attemptId
                      ? 'primary'
                      : 'default'
                  "
                  @click="selectedAttempt = record"
                >
                  {{ record.attemptId }}
                </Button>
              </div>
              <PublishAttemptResolutionPanel
                :record="selectedAttempt"
                :loading="attemptMonitorLoading"
                :on-refresh="loadAttemptMonitor"
              />
            </div>
            <p v-if="attemptMonitorTotal" class="mt-2 text-right text-sm text-muted-foreground">
              共 {{ attemptMonitorTotal }} 条，当前显示最近 20 条。
            </p>
          </div>
          <PlatformAccountAuthorizationPanel
            v-if="scene"
            :platform-key="scene.platformKey"
          />
        </TabPane>
      </Tabs>
    </div>
    <Modal
      :open="disableOpen"
      title="紧急停用场景"
      :width="600"
      :closable="!disableLoading"
      :mask-closable="!disableLoading"
      @cancel="runtime.closeEmergencyDisable()"
    >
      <div class="grid gap-3">
        <Alert
          type="warning"
          show-icon
          message="停用后阻断新内容准备及后续进入草稿协议的提交。已进入第三方请求的任务无法撤回，历史提交和回执仍可查询；本操作不提供直接恢复。"
        />
        <p class="break-all text-sm">
          {{ disableSnapshot?.platformKey }} / {{ disableSnapshot?.sceneKey }} ·
          CAS {{ disableSnapshot?.version }}
        </p>
        <label class="grid gap-1">
          <span>停用原因</span>
          <Input.TextArea
            v-model:value="disableReason"
            :maxlength="500"
            :rows="3"
            :disabled="disableLoading || disableUncertain"
          />
        </label>
        <Alert
          v-if="disableError"
          type="error"
          show-icon
          :message="disableError"
        />
        <Alert
          v-if="disableUncertain"
          type="warning"
          show-icon
          message="写入结果不明确。关闭后重新读取，不要重复提交原请求。"
        />
      </div>
      <template #footer>
        <Button
          :disabled="disableLoading"
          @click="runtime.closeEmergencyDisable()"
          >关闭</Button
        >
        <Button
          danger
          type="primary"
          :loading="disableLoading"
          :disabled="!canConfirmDisable"
          @click="runtime.emergencyDisableScene()"
        >
          确认停用
        </Button>
      </template>
    </Modal>
    <Modal
      :open="editorOpen"
      :title="editorMode === 'create' ? '新建规则草稿' : '编辑规则草稿'"
      :width="1000"
      :mask-closable="!saving"
      :closable="!saving"
      @cancel="runtime.closeEditor()"
    >
      <div
        class="grid max-h-[calc(100dvh-220px)] min-w-0 gap-3 overflow-y-auto"
      >
        <Alert
          type="info"
          show-icon
          message="仅编辑和校验规则草稿。保存不会激活场景或向平台发送。"
        />
        <Tabs>
          <TabPane key="structured" tab="结构化规则">
            <Alert
              v-if="!editorSpec"
              type="warning"
              show-icon
              message="当前 JSON 不能作为规则结构读取；请在高级 JSON 中修正。"
            />
            <div v-else class="grid min-w-0 gap-5">
              <section class="grid gap-3">
                <h3 class="text-base font-semibold">接入与样式</h3>
                <div class="grid gap-3 sm:grid-cols-2">
                  <label class="grid min-w-0 gap-1">
                    <span>已部署连接器</span>
                    <Select
                      :value="editorSpec.adapterKey || undefined"
                      :options="adapterOptions"
                      :loading="editorCatalogLoading"
                      :disabled="saving || saveUncertain"
                      show-search
                      option-filter-prop="label"
                      @update:value="selectAdapter"
                    />
                  </label>
                  <div class="flex items-end">
                    <Button
                      v-if="editorCatalogCursor"
                      :loading="editorCatalogLoading"
                      @click="runtime.loadEditorCatalog()"
                      >继续加载连接器</Button
                    >
                    <span
                      v-else-if="editorAdapter"
                      class="text-sm text-muted-foreground"
                    >
                      当前实例声明 v{{ editorAdapter.version }}；规则范围
                      {{ editorSpec.minAdapterVersion }}–{{
                        editorSpec.maxAdapterVersion
                      }}
                    </span>
                  </div>
                  <label class="grid min-w-0 gap-1">
                    <span>连接策略</span>
                    <Select
                      :value="editorSpec.connectionStrategyKey || undefined"
                      :options="
                        (editorCombination?.connectionStrategyKeys ?? []).map(
                          (key) => ({ value: key, label: key }),
                        )
                      "
                      :disabled="!editorCombination || saving || saveUncertain"
                      @update:value="selectConnection"
                    />
                  </label>
                  <label
                    v-if="editorSpec.protocolBinding"
                    class="grid min-w-0 gap-1"
                  >
                    <span>接入应用</span>
                    <Select
                      :value="
                        editorSpec.protocolBinding.applicationKey || undefined
                      "
                      :options="applicationOptions"
                      :loading="editorApplicationsLoading"
                      :disabled="saving || saveUncertain"
                      placeholder="选择当前平台已启用的接入应用"
                      @update:value="selectApplication"
                    />
                  </label>
                  <label class="grid min-w-0 gap-1">
                    <span>样式策略</span>
                    <Select
                      :value="editorSpec.stylePolicyKey || undefined"
                      :options="styleOptions"
                      :disabled="!editorCombination || saving || saveUncertain"
                      @update:value="selectStyle"
                    />
                  </label>
                  <label class="grid min-w-0 gap-1">
                    <span>样式版本</span>
                    <Select
                      :value="editorSpec.stylePolicyVersion"
                      :options="styleVersionOptions"
                      :disabled="!editorCombination || saving || saveUncertain"
                      @update:value="selectStyleVersion"
                    />
                  </label>
                  <label class="grid min-w-0 gap-1">
                    <span>授权 Scope（英文逗号分隔）</span>
                    <Input
                      :value="editorSpec.requiredScopes.join(', ')"
                      :disabled="saving || saveUncertain"
                      @blur="applyScopes"
                    />
                  </label>
                </div>
                <Alert
                  v-if="configuredApplicationRequired && configuredApplicationMissing"
                  type="warning"
                  show-icon
                  message="配置型协议必须绑定当前平台的启用接入应用后才能保存。"
                />
                <Alert
                  v-else-if="
                    configuredApplicationRequired &&
                    configuredApplicationUnavailable &&
                    !editorApplicationsLoading &&
                    !editorApplicationsError
                  "
                  type="warning"
                  show-icon
                  message="当前规则引用的接入应用不存在或已停用，请重新选择启用应用。"
                />
                <Alert
                  v-if="editorApplicationsError"
                  type="error"
                  show-icon
                  :message="`读取平台接入应用失败：${editorApplicationsError}`"
                />
                <Alert
                  v-if="editorCatalogError"
                  type="warning"
                  show-icon
                  :message="editorCatalogError"
                />
                <Alert
                  v-if="editorAdapterError"
                  type="warning"
                  show-icon
                  :message="editorAdapterError"
                />
                <p v-if="editorAdapterLoading" role="status">
                  正在读取此平台的适配器声明…
                </p>
                <Alert
                  v-else-if="editorAdapter && !editorCombination"
                  type="warning"
                  show-icon
                  message="此连接器未声明当前平台的唯一场景组合；草稿不具备发送资格。"
                />
              </section>
              <section class="grid gap-3 border-t border-border pt-4">
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <h3 class="text-base font-semibold">发布字段</h3>
                  <div class="flex flex-wrap gap-2">
                    <Select
                      v-model:value="newFieldKey"
                      class="min-w-48"
                      placeholder="选择已实现字段"
                      :options="fieldOptions"
                      :disabled="!editorCombination || saving || saveUncertain"
                    />
                    <Button
                      :disabled="!newFieldKey || saving || saveUncertain"
                      @click="addSelectedField"
                      >添加字段</Button
                    >
                  </div>
                </div>
                <p
                  v-if="editorSpec.fields.length === 0"
                  class="text-sm text-muted-foreground"
                >
                  尚无字段。
                </p>
                <div
                  v-for="field in editorSpec.fields"
                  :key="field.key"
                  class="grid min-w-0 gap-2 border-t border-border pt-3"
                >
                  <div
                    class="flex flex-wrap items-center justify-between gap-2"
                  >
                    <strong class="break-all text-sm"
                      >{{ field.key }} ·
                      {{ fieldType(field.key) || '复杂字段定义' }}</strong
                    >
                    <Button
                      size="small"
                      danger
                      :disabled="saving || saveUncertain"
                      :aria-label="`移除字段 ${field.key}`"
                      @click="confirmRemoveField(field.key)"
                      ><template #icon><Trash2 :size="14" /></template
                    ></Button>
                  </div>
                  <Alert
                    v-if="
                      editorCombination &&
                      editorCombination.fields[field.key] !==
                        fieldType(field.key)
                    "
                    type="warning"
                    show-icon
                    message="字段类型与当前连接器声明不一致，不能仅凭结构校验开放发送。"
                  />
                  <div class="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
                    <label class="grid min-w-0 gap-1">
                      <span>显示名称</span>
                      <Input
                        :value="field.label"
                        :maxlength="64"
                        :disabled="saving || saveUncertain"
                        @update:value="
                          runtime.updateRuleField(field.key, { label: $event })
                        "
                      />
                    </label>
                    <label class="grid min-w-0 gap-1">
                      <span>默认来源</span>
                      <Select
                        :value="field.source"
                        :options="[
                          { value: 'content', label: '作品' },
                          { value: 'account', label: '账号' },
                          { value: 'material', label: '素材' },
                          { value: 'user', label: '用户输入' },
                        ]"
                        :disabled="saving || saveUncertain"
                        @update:value="selectFieldSource(field.key, $event)"
                      />
                    </label>
                    <label
                      v-if="fieldType(field.key) === 'string'"
                      class="grid min-w-0 gap-1"
                    >
                      <span>最大字符数（空为不限）</span>
                      <InputNumber
                        class="w-full"
                        :value="fieldMaxLength(field.key)"
                        :min="0"
                        :precision="0"
                        :disabled="saving || saveUncertain"
                        @update:value="
                          runtime.setRuleFieldMaxLength(
                            field.key,
                            typeof $event === 'number' ? $event : null,
                          )
                        "
                      />
                    </label>
                  </div>
                  <div class="flex flex-wrap gap-4">
                    <Checkbox
                      :checked="requiredKeys.includes(field.key)"
                      :disabled="saving || saveUncertain"
                      @update:checked="
                        runtime.setRuleFieldRequired(field.key, $event)
                      "
                      >必填</Checkbox
                    >
                    <Checkbox
                      :checked="field.userConfirmationRequired"
                      :disabled="saving || saveUncertain"
                      @update:checked="
                        runtime.updateRuleField(field.key, {
                          userConfirmationRequired: $event,
                        })
                      "
                      >用户确认</Checkbox
                    >
                  </div>
                  <label
                    v-if="
                      fieldType(field.key) === 'string' &&
                      stringEnum(field.key) !== null
                    "
                    class="grid gap-1"
                  >
                    <span>静态可选值（每行一个；空为不限制）</span>
                    <Input.TextArea
                      :value="stringEnum(field.key) ?? ''"
                      :rows="2"
                      :disabled="saving || saveUncertain"
                      @blur="applyFieldEnum(field.key, $event)"
                    />
                  </label>
                  <p
                    v-else-if="fieldProperty(field.key)?.enum"
                    class="text-sm text-muted-foreground"
                  >
                    此字段使用非文本枚举，请在高级 JSON 中维护。
                  </p>
                </div>
              </section>
              <section class="grid gap-3 border-t border-border pt-4">
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <h3 class="text-base font-semibold">媒体规格</h3>
                  <div class="flex flex-wrap gap-2">
                    <Select
                      v-model:value="newMediaRole"
                      class="min-w-48"
                      placeholder="选择已实现角色"
                      :options="mediaOptions"
                      :disabled="!editorCombination || saving || saveUncertain"
                    />
                    <Button
                      :disabled="!newMediaRole || saving || saveUncertain"
                      @click="addSelectedMediaRole"
                      >添加角色</Button
                    >
                  </div>
                </div>
                <div
                  v-for="media in editorSpec.mediaRules"
                  :key="media.role"
                  class="grid gap-3 border-t border-border pt-3"
                >
                  <div class="flex items-center justify-between">
                    <strong class="text-sm">{{ media.role }}</strong>
                    <Button
                      size="small"
                      danger
                      :disabled="saving || saveUncertain"
                      :aria-label="`移除媒体角色 ${media.role}`"
                      @click="runtime.removeMediaRule(media.role)"
                    >
                      <template #icon><Trash2 :size="14" /></template>
                    </Button>
                  </div>
                  <Alert
                    v-if="
                      editorCombination &&
                      !editorCombination.mediaRoles[media.role]
                    "
                    type="warning"
                    show-icon
                    message="当前连接器未声明此媒体角色，草稿结构校验不代表可交付。"
                  />
                  <label class="grid min-w-0 gap-1">
                    <span>允许的 MIME</span>
                    <Select
                      mode="multiple"
                      :value="media.mimeTypes"
                      :options="
                        (editorCombination?.mediaRoles[media.role] ?? []).map(
                          (mime) => ({ value: mime, label: mime }),
                        )
                      "
                      :disabled="saving || saveUncertain || !editorCombination"
                      @update:value="selectMediaMimes(media.role, $event)"
                    />
                  </label>
                  <div class="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
                    <label
                      v-for="limit in MEDIA_LIMITS"
                      :key="limit.key"
                      class="grid min-w-0 gap-1"
                    >
                      <span>{{ limit.label }}</span>
                      <InputNumber
                        class="w-full"
                        :value="media[limit.key] ?? undefined"
                        :min="0"
                        :precision="0"
                        :disabled="saving || saveUncertain"
                        @update:value="
                          runtime.updateMediaLimit(
                            media.role,
                            limit.key,
                            $event,
                          )
                        "
                      />
                    </label>
                  </div>
                </div>
              </section>
            </div>
          </TabPane>
          <TabPane key="advanced" tab="高级 JSON">
            <p class="mb-2 text-sm text-muted-foreground">
              条件必填、枚举及复杂字段 Schema
              可在此维护；修改会同步结构化视图并使旧校验失效。
            </p>
            <Input.TextArea
              :value="editorText"
              :rows="16"
              :disabled="saving || saveUncertain"
              class="font-mono"
              @update:value="runtime.updateEditorText"
            />
          </TabPane>
        </Tabs>
        <section class="grid gap-2 border-t border-border pt-3">
          <h3 class="text-base font-semibold">规则变更摘要</h3>
          <p class="text-sm text-muted-foreground">
            {{
              editorReference
                ? `相对打开时所选版本 ${editorReference.versionNo}（${editorReference.status}）的本地结构比较；不代表受影响发布包数量或上线资格。`
                : '未选基线版本；新草稿无法计算版本差异。'
            }}
          </p>
          <Alert
            v-if="editorReference && !editorSpec"
            type="warning"
            show-icon
            message="JSON 无法解析，变更摘要暂不可用；请先修正规则结构。"
          />
          <p
            v-else-if="editorReference && editorChanges.length === 0"
            class="text-sm text-muted-foreground"
          >
            未发现可比较的规则结构变化。
          </p>
          <template v-else-if="editorReference">
            <p class="text-sm">
              {{ editorChanges.length }} 项变化，其中
              {{ editorChanges.filter((item) => item.review).length }}
              项需要重点复核。
            </p>
            <ul class="grid max-h-48 gap-1 overflow-y-auto text-sm">
              <li
                v-for="(change, index) in visibleEditorChanges"
                :key="`${change.category}-${index}`"
                class="break-all"
              >
                <Tag :color="change.review ? 'orange' : 'default'">
                  {{ change.category }}
                </Tag>
                {{ change.description }}
              </li>
            </ul>
            <p
              v-if="editorChanges.length > visibleEditorChanges.length"
              class="text-sm text-muted-foreground"
            >
              还有 {{ editorChanges.length - visibleEditorChanges.length }}
              项；请缩小改动范围或分批检查。
            </p>
          </template>
        </section>
        <label class="grid gap-1">
          <span>变更原因</span>
          <Input.TextArea
            v-model:value="editorReason"
            :rows="2"
            :maxlength="500"
            :disabled="saving || saveUncertain"
          />
        </label>
        <Alert
          v-if="editorError"
          type="error"
          show-icon
          :message="editorError"
        />
        <Alert
          v-if="saveUncertain"
          type="warning"
          show-icon
          message="保存结果不明确，请关闭窗口并重新读取场景与版本；不要重复提交。"
        />
        <p v-if="validatedHash" class="break-all text-xs text-muted-foreground">
          结构摘要：{{ validatedHash }}
        </p>
      </div>
      <template #footer>
        <Button :disabled="saving" @click="runtime.closeEditor()">关闭</Button>
        <Button
          :loading="validating"
          :disabled="saving || saveUncertain"
          @click="runtime.validateDraft()"
        >
          校验结构
        </Button>
        <Button
          type="primary"
          :loading="saving"
          :disabled="!canSave"
          @click="runtime.saveDraft()"
        >
          保存草稿
        </Button>
      </template>
    </Modal>
    <Modal
      :open="evidenceFormOpen"
      title="登记查阅资料"
      :width="720"
      :mask-closable="!evidenceSaving"
      :closable="!evidenceSaving"
      @cancel="runtime.closeEvidence()"
    >
      <div class="grid gap-3">
        <Alert
          type="info"
          show-icon
          message="仅记录人工实际查阅范围与未解决冲突；真实联调须走独立验证流程。"
        />
        <p class="text-sm text-muted-foreground">
          场景 {{ evidenceBaseline?.scene.sceneKey }} · CAS
          {{ evidenceBaseline?.scene.version }}
        </p>
        <label class="grid gap-1">
          <span>资料类型</span>
          <Select
            v-model:value="evidenceSourceType"
            :options="[
              { value: 'officialDocument', label: '官方资料 HTTPS 地址' },
              { value: 'sourceCode', label: '仓库源码相对路径' },
            ]"
          />
        </label>
        <label class="grid gap-1">
          <span>引用位置</span>
          <Input
            v-model:value="evidenceReference"
            :maxlength="2048"
            :placeholder="
              evidenceSourceType === 'sourceCode'
                ? 'src/... 或 sql/...'
                : 'https://...（不含查询参数或密钥）'
            "
          />
        </label>
        <label class="grid gap-1">
          <span>实际查阅时间</span>
          <Input v-model:value="evidenceObservedAt" type="datetime-local" />
        </label>
        <label class="grid gap-1">
          <span>建议复查期限</span>
          <Input v-model:value="evidenceReviewDueAt" type="datetime-local" />
          <span class="text-xs text-muted-foreground">
            默认 90 天后；平台规则变化频繁或存在冲突时请设置更早期限。
          </span>
        </label>
        <Checkbox
          v-if="evidenceBaseline?.rule"
          v-model:checked="evidenceBindRule"
        >
          绑定所选规则版本 {{ evidenceBaseline.rule.versionNo }}（摘要与 CAS
          同时校验）
        </Checkbox>
        <label class="grid gap-1">
          <span>查阅范围与结论</span>
          <Input.TextArea
            v-model:value="evidenceSummary"
            :rows="3"
            :maxlength="2000"
          />
        </label>
        <label class="grid gap-1">
          <span>尚未解决的冲突（可空）</span>
          <Input.TextArea
            v-model:value="evidenceConflicts"
            :rows="2"
            :maxlength="2000"
          />
        </label>
        <label class="grid gap-1">
          <span>登记原因</span>
          <Input.TextArea
            v-model:value="evidenceReason"
            :rows="2"
            :maxlength="500"
          />
        </label>
        <Alert
          v-if="evidenceSaveError"
          type="error"
          show-icon
          :message="evidenceSaveError"
        />
        <Alert
          v-if="evidenceUncertain"
          type="warning"
          show-icon
          message="请关闭后核对证据列表，不要重复提交。"
        />
      </div>
      <template #footer>
        <Button :disabled="evidenceSaving" @click="runtime.closeEvidence()">
          关闭
        </Button>
        <Button
          type="primary"
          :loading="evidenceSaving"
          :disabled="!canAppendEvidence"
          @click="runtime.appendEvidence()"
        >
          登记
        </Button>
      </template>
    </Modal>
  </div>
</template>
