<script setup lang="ts">
import type {
  CreationContentType,
  PlatformDictionaryRefreshRun,
  PlatformDictionarySavePayload,
  PlatformDictionarySnapshot,
  PlatformMediaPolicy,
  PlatformMediaPolicySavePayload,
  PlatformStyleTemplate,
  PlatformStyleTemplateSavePayload,
} from '../api/social-platform.api';

import {
  Alert,
  Button,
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
import { RefreshCw } from 'lucide-vue-next';
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';

import {
  listPlatformDictionaries,
  listPlatformDictionaryRefreshRuns,
  getPlatformDictionaryRefreshRun,
  listPlatformMediaPolicies,
  listPlatformStyleTemplates,
  refreshPlatformDictionary,
  savePlatformDictionary,
  savePlatformMediaPolicy,
  savePlatformStyleTemplate,
} from '../api/social-platform.api';

const props = defineProps<{
  canRead: boolean;
  canEdit: boolean;
  contentType: CreationContentType;
  platformKey: string;
  sceneKey: string;
}>();

type ResourceTab = 'dictionary' | 'media' | 'style';
const activeTab = ref<ResourceTab>('dictionary');
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const saveError = ref('');
const page = reactive<Record<ResourceTab, number>>({
  dictionary: 1,
  media: 1,
  style: 1,
});
const total = reactive<Record<ResourceTab, number>>({
  dictionary: 0,
  media: 0,
  style: 0,
});
const dictionaries = ref<PlatformDictionarySnapshot[]>([]);
const mediaPolicies = ref<PlatformMediaPolicy[]>([]);
const styleTemplates = ref<PlatformStyleTemplate[]>([]);
const dictionaryRefreshRun = ref<PlatformDictionaryRefreshRun | null>(null);
const dictionaryRefreshRuns = ref<PlatformDictionaryRefreshRun[]>([]);
const dictionaryRefreshRunTotal = ref(0);
const dictionaryRefreshLoading = ref(false);
const recoveredRequestId = ref('');
const editorOpen = ref(false);
const editorKind = ref<ResourceTab>('dictionary');
const copyingStyle = ref(false);
let requestNo = 0;
let saveNo = 0;

function refreshStorageKey() {
  return `pip-platform-dictionary-refresh:${props.platformKey}:${props.sceneKey}`;
}

function rememberRefreshRequest(requestId: string | null) {
  recoveredRequestId.value = requestId || '';
  try {
    if (requestId) sessionStorage.setItem(refreshStorageKey(), requestId);
    else sessionStorage.removeItem(refreshStorageKey());
  } catch {
    // sessionStorage 不可用时仍保留当前页面内的恢复能力。
  }
}

function storedRefreshRequest() {
  try {
    return sessionStorage.getItem(refreshStorageKey()) || '';
  } catch {
    return '';
  }
}

const dictionaryForm = reactive<PlatformDictionarySavePayload>({
  platformKey: props.platformKey,
  sceneKey: props.sceneKey,
  dictionaryKey: '',
  externalVersion: '',
  source: '',
  valuesJson: '[]',
  status: 'active',
  snapshotId: null,
  expectedVersion: null,
  expiresAt: '',
  reason: '',
});

const mediaForm = reactive<PlatformMediaPolicySavePayload>({
  sceneKey: props.sceneKey,
  ruleBundleId: null,
  role: '',
  mimeTypesJson: '[]',
  containerTypesJson: '[]',
  codecsJson: '[]',
  minCount: 0,
  maxCount: 1,
  maxBytes: null,
  minWidthPx: null,
  maxWidthPx: null,
  minHeightPx: null,
  maxHeightPx: null,
  minDurationMs: null,
  maxDurationMs: null,
  minBitrateKbps: null,
  maxBitrateKbps: null,
  acquisitionMode: 'platformUpload',
  processingPolicyJson: '{}',
  rightsPolicyJson: '{}',
  status: 'active',
  policyId: null,
  expectedVersion: null,
  reason: '',
});

const styleForm = reactive<PlatformStyleTemplateSavePayload>({
  platformKey: props.platformKey,
  sceneKey: props.sceneKey,
  contentType: props.contentType,
  templateKey: '',
  templateVersion: 1,
  schemaJson: '{}',
  previewJson: '{}',
  adapterKey: '',
  minAdapterVersion: 1,
  maxAdapterVersion: 1,
  status: 'draft',
  templateId: null,
  expectedVersion: null,
  reason: '',
});

const editorTitle = computed(() => {
  if (editorKind.value === 'dictionary') return '追加字段字典快照';
  if (editorKind.value === 'media') return '保存媒体策略';
  return copyingStyle.value ? '复制为新样式模板版本' : '新增样式模板版本';
});

const dictionaryColumns = [
  { title: '字典键', dataIndex: 'dictionaryKey', key: 'dictionaryKey' },
  { title: '外部版本', dataIndex: 'externalVersion', key: 'externalVersion' },
  { title: '来源', dataIndex: 'source', key: 'source' },
  { title: '状态', dataIndex: 'status', key: 'status' },
  { title: '失效时间', dataIndex: 'expiresAt', key: 'expiresAt' },
  { title: '值预览', dataIndex: 'valuesJson', key: 'valuesJson' },
  { title: '操作', key: 'action' },
];
const dictionaryRefreshColumns = [
  { title: '状态', dataIndex: 'status', key: 'status' },
  { title: '来源', dataIndex: 'source', key: 'source' },
  { title: '开始时间', dataIndex: 'startedAt', key: 'startedAt' },
  { title: '结束时间', dataIndex: 'finishedAt', key: 'finishedAt' },
  { title: '错误', dataIndex: 'errorMessage', key: 'errorMessage' },
];
const mediaColumns = [
  { title: '角色', dataIndex: 'role', key: 'role' },
  { title: 'MIME', dataIndex: 'mimeTypesJson', key: 'mimeTypesJson' },
  { title: '数量', key: 'count' },
  { title: '尺寸', key: 'size' },
  { title: '获取方式', dataIndex: 'acquisitionMode', key: 'acquisitionMode' },
  { title: '状态', dataIndex: 'status', key: 'status' },
  { title: '操作', key: 'action' },
];
const styleColumns = [
  { title: '模板键', dataIndex: 'templateKey', key: 'templateKey' },
  { title: '版本', dataIndex: 'templateVersion', key: 'templateVersion' },
  { title: '适配器', key: 'adapter' },
  { title: '状态', dataIndex: 'status', key: 'status' },
  { title: 'Schema', dataIndex: 'schemaJson', key: 'schemaJson' },
  { title: '操作', key: 'action' },
];

function errorText(cause: unknown) {
  return cause instanceof Error
    ? cause.message
    : '平台场景资源操作失败，请刷新重试。';
}

function parseJson(value: string, label: string, objectOnly = false) {
  try {
    const parsed: unknown = JSON.parse(value);
    if (
      parsed === null ||
      typeof parsed !== 'object' ||
      (objectOnly && Array.isArray(parsed))
    ) {
      throw new Error();
    }
    return JSON.stringify(parsed);
  } catch {
    throw new Error(
      `${label}必须是合法 JSON ${objectOnly ? '对象' : '数组或对象'}`,
    );
  }
}

function jsonPreview(value: string) {
  return value.length > 120 ? `${value.slice(0, 120)}…` : value;
}

async function refreshDictionary(row: unknown) {
  if (!props.canEdit || dictionaryRefreshLoading.value) return;
  const value = row as PlatformDictionarySnapshot;
  dictionaryRefreshLoading.value = true;
  error.value = '';
  const requestId = crypto.randomUUID();
  try {
    dictionaryRefreshRun.value = await refreshPlatformDictionary({
      platformKey: value.platformKey,
      sceneKey: value.sceneKey,
      dictionaryKey: value.dictionaryKey,
      requestId,
    });
    rememberRefreshRequest(dictionaryRefreshRun.value.requestId);
    await load('dictionary', page.dictionary);
  } catch (cause) {
    error.value = errorText(cause);
  } finally {
    dictionaryRefreshLoading.value = false;
  }
}

async function recoverDictionaryRefresh() {
  const requestId =
    dictionaryRefreshRun.value?.requestId || storedRefreshRequest();
  if (!requestId || dictionaryRefreshLoading.value) return;
  dictionaryRefreshLoading.value = true;
  error.value = '';
  try {
    dictionaryRefreshRun.value = await getPlatformDictionaryRefreshRun(requestId);
    rememberRefreshRequest(dictionaryRefreshRun.value.requestId);
    await load('dictionary', page.dictionary);
  } catch (cause) {
    error.value = errorText(cause);
  } finally {
    dictionaryRefreshLoading.value = false;
  }
}

async function load(kind: ResourceTab = activeTab.value, nextPage = page[kind]) {
  if (!props.canRead) return;
  const current = ++requestNo;
  loading.value = true;
  error.value = '';
  try {
    if (kind === 'dictionary') {
      const result = await listPlatformDictionaries({
        platformKey: props.platformKey,
        sceneKey: props.sceneKey,
        page: nextPage,
        pageSize: 20,
      });
      if (current !== requestNo) return;
      dictionaries.value = result.records;
      total.dictionary = result.totalCount;
      const runs = await listPlatformDictionaryRefreshRuns({
        platformKey: props.platformKey,
        sceneKey: props.sceneKey,
        page: nextPage,
        pageSize: 20,
      });
      if (current !== requestNo) return;
      dictionaryRefreshRuns.value = runs.records;
      dictionaryRefreshRunTotal.value = runs.totalCount;
    } else if (kind === 'media') {
      const result = await listPlatformMediaPolicies({
        sceneKey: props.sceneKey,
        page: nextPage,
        pageSize: 20,
      });
      if (current !== requestNo) return;
      mediaPolicies.value = result.records;
      total.media = result.totalCount;
    } else {
      const result = await listPlatformStyleTemplates({
        sceneKey: props.sceneKey,
        page: nextPage,
        pageSize: 20,
      });
      if (current !== requestNo) return;
      styleTemplates.value = result.records;
      total.style = result.totalCount;
    }
    page[kind] = nextPage;
  } catch (cause) {
    if (current === requestNo) error.value = errorText(cause);
  } finally {
    if (current === requestNo) loading.value = false;
  }
}

function resetDictionary() {
  Object.assign(dictionaryForm, {
    platformKey: props.platformKey,
    sceneKey: props.sceneKey,
    dictionaryKey: '',
    externalVersion: '',
    source: '',
    valuesJson: '[]',
    status: 'active',
    snapshotId: null,
    expectedVersion: null,
    expiresAt: '',
    reason: '',
  });
}

function resetMedia() {
  Object.assign(mediaForm, {
    sceneKey: props.sceneKey,
    ruleBundleId: null,
    role: '',
    mimeTypesJson: '[]',
    containerTypesJson: '[]',
    codecsJson: '[]',
    minCount: 0,
    maxCount: 1,
    maxBytes: null,
    minWidthPx: null,
    maxWidthPx: null,
    minHeightPx: null,
    maxHeightPx: null,
    minDurationMs: null,
    maxDurationMs: null,
    minBitrateKbps: null,
    maxBitrateKbps: null,
    acquisitionMode: 'platformUpload',
    processingPolicyJson: '{}',
    rightsPolicyJson: '{}',
    status: 'active',
    policyId: null,
    expectedVersion: null,
    reason: '',
  });
}

function resetStyle() {
  Object.assign(styleForm, {
    platformKey: props.platformKey,
    sceneKey: props.sceneKey,
    contentType: props.contentType,
    templateKey: '',
    templateVersion: 1,
    schemaJson: '{}',
    previewJson: '{}',
    adapterKey: '',
    minAdapterVersion: 1,
    maxAdapterVersion: 1,
    status: 'draft',
    templateId: null,
    expectedVersion: null,
    reason: '',
  });
}

function openCreate(kind: ResourceTab) {
  if (!props.canEdit) return;
  editorKind.value = kind;
  copyingStyle.value = false;
  saveError.value = '';
  if (kind === 'dictionary') resetDictionary();
  if (kind === 'media') resetMedia();
  if (kind === 'style') resetStyle();
  editorOpen.value = true;
}

function openEdit(
  kind: ResourceTab,
  row: unknown,
) {
  if (!props.canEdit) return;
  editorKind.value = kind;
  copyingStyle.value = kind === 'style';
  saveError.value = '';
  if (kind === 'dictionary') {
    const value = row as PlatformDictionarySnapshot;
    Object.assign(dictionaryForm, {
      platformKey: value.platformKey,
      sceneKey: value.sceneKey,
      dictionaryKey: value.dictionaryKey,
      externalVersion: value.externalVersion,
      source: value.source,
      valuesJson: value.valuesJson,
      status: value.status,
      snapshotId: null,
      expectedVersion: null,
      expiresAt: value.expiresAt ?? '',
      reason: '',
    });
  } else if (kind === 'media') {
    const value = row as PlatformMediaPolicy;
    Object.assign(mediaForm, {
      ...value,
      policyId: value.id,
      expectedVersion: value.version,
      reason: '',
    });
  } else {
    const value = row as PlatformStyleTemplate;
    Object.assign(styleForm, {
      ...value,
      templateVersion: value.templateVersion + 1,
      templateId: null,
      expectedVersion: null,
      reason: '',
    });
  }
  editorOpen.value = true;
}

async function submit() {
  const current = ++saveNo;
  saving.value = true;
  saveError.value = '';
  try {
    if (editorKind.value === 'dictionary') {
      await savePlatformDictionary({
        ...dictionaryForm,
        valuesJson: parseJson(dictionaryForm.valuesJson, '字典值'),
      });
    } else if (editorKind.value === 'media') {
      await savePlatformMediaPolicy({
        ...mediaForm,
        mimeTypesJson: parseJson(mediaForm.mimeTypesJson, 'MIME 类型'),
        containerTypesJson: parseJson(mediaForm.containerTypesJson, '容器类型'),
        codecsJson: parseJson(mediaForm.codecsJson, '编码类型'),
        processingPolicyJson: parseJson(
          mediaForm.processingPolicyJson,
          '处理策略',
        ),
        rightsPolicyJson: parseJson(mediaForm.rightsPolicyJson, '权利策略'),
      });
    } else {
      await savePlatformStyleTemplate({
        ...styleForm,
        schemaJson: parseJson(styleForm.schemaJson, '模板 Schema', true),
        previewJson: parseJson(styleForm.previewJson, '模板预览', true),
      });
    }
    editorOpen.value = false;
    await load(editorKind.value, 1);
  } catch (cause) {
    if (current === saveNo) saveError.value = errorText(cause);
  } finally {
    if (current === saveNo) saving.value = false;
  }
}

onMounted(() => {
  const requestId = storedRefreshRequest();
  if (requestId) {
    recoveredRequestId.value = requestId;
    dictionaryRefreshRun.value = {
      id: '',
      requestId,
      platformKey: props.platformKey,
      sceneKey: props.sceneKey,
      dictionaryKey: '',
      source: '',
      previousSnapshotId: null,
      newSnapshotId: null,
      status: 'running',
      errorCode: null,
      errorMessage: null,
      startedAt: '',
      finishedAt: null,
      version: null,
    };
    if (props.canRead) void recoverDictionaryRefresh();
  }
  if (props.canRead) void load('dictionary', 1);
});
onBeforeUnmount(() => {
  requestNo++;
  saveNo++;
});
</script>

<template>
  <div class="grid min-w-0 gap-3">
    <Alert
      type="info"
      show-icon
      message="资源属于场景规则的输入。保存不会自动激活规则；生效仍需经过规则校验、评审和版本治理。"
    />
    <Alert v-if="error" type="error" show-icon :message="error" />
    <Tabs v-model:active-key="activeTab" @change="load(activeTab, 1)">
      <TabPane key="dictionary" tab="字段字典">
        <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
          <p class="text-sm text-muted-foreground">
            平台分类、标签等动态值按快照保存，旧值不静默覆盖。
          </p>
          <div class="flex gap-2">
            <Button :loading="loading" @click="load('dictionary', page.dictionary)">
              <template #icon><RefreshCw :size="16" /></template>
              刷新
            </Button>
            <Button
              v-if="dictionaryRefreshRun"
              :loading="dictionaryRefreshLoading"
              @click="recoverDictionaryRefresh"
            >
              恢复上次刷新结果
            </Button>
            <Button v-if="canEdit" type="primary" @click="openCreate('dictionary')">
              追加快照
            </Button>
          </div>
        </div>
        <Alert
          v-if="dictionaryRefreshRun"
          class="mb-3"
          :type="
            dictionaryRefreshRun.status === 'succeeded'
              ? 'success'
              : dictionaryRefreshRun.status === 'running'
                ? 'info'
                : 'warning'
          "
          show-icon
          :message="`刷新 ${dictionaryRefreshRun.status}`"
          :description="
            dictionaryRefreshRun.errorMessage
              ? `${dictionaryRefreshRun.errorMessage}（requestId: ${dictionaryRefreshRun.requestId}）`
              : `requestId: ${dictionaryRefreshRun.requestId}`
          "
        />
        <Table
          :data-source="dictionaries"
          :loading="loading && activeTab === 'dictionary'"
          :pagination="false"
          :scroll="{ x: 1000 }"
          row-key="id"
          :columns="dictionaryColumns"
        >
          <template #bodyCell="{ column, record }">
            <Tag
              v-if="column.key === 'status'"
              :color="record.status === 'active' ? 'green' : 'default'"
            >
              {{ record.status }}
            </Tag>
            <code
              v-else-if="column.key === 'valuesJson'"
              class="max-w-80 truncate text-xs"
            >
              {{ jsonPreview(record.valuesJson) }}
            </code>
            <Button
              v-else-if="column.key === 'action' && canEdit"
              type="link"
              @click="openEdit('dictionary', record)"
            >
              追加为新快照
            </Button>
            <Button
              v-if="column.key === 'action' && canEdit"
              type="link"
              :loading="dictionaryRefreshLoading"
              @click="refreshDictionary(record)"
            >
              立即刷新
            </Button>
          </template>
        </Table>
        <Pagination
          class="mt-3 text-right"
          :current="page.dictionary"
          :page-size="20"
          :total="total.dictionary"
          :show-size-changer="false"
          @change="load('dictionary', $event)"
        />
        <section class="mt-4 grid gap-2 border-t border-border pt-4">
          <h4 class="text-sm font-semibold">刷新历史</h4>
          <Table
            :data-source="dictionaryRefreshRuns"
            :columns="dictionaryRefreshColumns"
            :loading="dictionaryRefreshLoading"
            :pagination="false"
            :scroll="{ x: 800 }"
            row-key="id"
          >
            <template #bodyCell="{ column, record }">
              <Tag
                v-if="column.key === 'status'"
                :color="
                  record.status === 'succeeded'
                    ? 'green'
                    : record.status === 'running'
                      ? 'blue'
                      : 'orange'
                "
              >
                {{ record.status }}
              </Tag>
              <span v-else-if="column.key === 'errorMessage'">
                {{ record.errorMessage || '-' }}
              </span>
            </template>
          </Table>
          <Pagination
            :current="page.dictionary"
            :page-size="20"
            :total="dictionaryRefreshRunTotal"
            :show-size-changer="false"
            @change="load('dictionary', $event)"
          />
        </section>
      </TabPane>
      <TabPane key="media" tab="媒体策略">
        <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
          <p class="text-sm text-muted-foreground">
            按媒体角色维护格式、数量、尺寸和处理边界。
          </p>
          <div class="flex gap-2">
            <Button :loading="loading" @click="load('media', page.media)">
              <template #icon><RefreshCw :size="16" /></template>
              刷新
            </Button>
            <Button v-if="canEdit" type="primary" @click="openCreate('media')">
              新增策略
            </Button>
          </div>
        </div>
        <Table
          :data-source="mediaPolicies"
          :loading="loading && activeTab === 'media'"
          :pagination="false"
          :scroll="{ x: 1100 }"
          row-key="id"
          :columns="mediaColumns"
        >
          <template #bodyCell="{ column, record }">
            <span v-if="column.key === 'count'">
              {{ record.minCount }}–{{ record.maxCount }}
            </span>
            <span v-else-if="column.key === 'size'">
              {{ record.minWidthPx ?? '-' }}×{{ record.minHeightPx ?? '-' }} 至
              {{ record.maxWidthPx ?? '-' }}×{{ record.maxHeightPx ?? '-' }}
            </span>
            <code v-else-if="column.key === 'mimeTypesJson'" class="text-xs">
              {{ record.mimeTypesJson }}
            </code>
            <Tag
              v-else-if="column.key === 'status'"
              :color="record.status === 'active' ? 'green' : 'default'"
            >
              {{ record.status }}
            </Tag>
            <Button
              v-else-if="column.key === 'action' && canEdit"
              type="link"
              @click="openEdit('media', record)"
            >
              编辑
            </Button>
          </template>
        </Table>
        <Pagination
          class="mt-3 text-right"
          :current="page.media"
          :page-size="20"
          :total="total.media"
          :show-size-changer="false"
          @change="load('media', $event)"
        />
      </TabPane>
      <TabPane key="style" tab="样式模板">
        <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
          <p class="text-sm text-muted-foreground">
            模板版本独立维护，已确认发布包不会被原地改写。
          </p>
          <div class="flex gap-2">
            <Button :loading="loading" @click="load('style', page.style)">
              <template #icon><RefreshCw :size="16" /></template>
              刷新
            </Button>
            <Button v-if="canEdit" type="primary" @click="openCreate('style')">
              新增模板版本
            </Button>
          </div>
        </div>
        <Table
          :data-source="styleTemplates"
          :loading="loading && activeTab === 'style'"
          :pagination="false"
          :scroll="{ x: 1100 }"
          row-key="id"
          :columns="styleColumns"
        >
          <template #bodyCell="{ column, record }">
            <span v-if="column.key === 'adapter'">
              {{ record.adapterKey }} v{{ record.minAdapterVersion }}–{{
                record.maxAdapterVersion
              }}
            </span>
            <Tag
              v-else-if="column.key === 'status'"
              :color="record.status === 'active' ? 'green' : 'default'"
            >
              {{ record.status }}
            </Tag>
            <code
              v-else-if="column.key === 'schemaJson'"
              class="max-w-80 truncate text-xs"
            >
              {{ jsonPreview(record.schemaJson) }}
            </code>
            <Button
              v-else-if="column.key === 'action' && canEdit"
              type="link"
              @click="openEdit('style', record)"
            >
              复制为新版本
            </Button>
          </template>
        </Table>
        <Pagination
          class="mt-3 text-right"
          :current="page.style"
          :page-size="20"
          :total="total.style"
          :show-size-changer="false"
          @change="load('style', $event)"
        />
      </TabPane>
    </Tabs>

    <Modal
      v-model:open="editorOpen"
      :title="editorTitle"
      :width="760"
      :confirm-loading="saving"
      @ok="submit"
    >
      <div class="grid max-h-[calc(100dvh-240px)] gap-3 overflow-y-auto">
        <Alert v-if="saveError" type="error" show-icon :message="saveError" />
        <template v-if="editorKind === 'dictionary'">
          <label class="grid gap-1">字典键<Input v-model:value="dictionaryForm.dictionaryKey" /></label>
          <label class="grid gap-1">外部版本<Input v-model:value="dictionaryForm.externalVersion" /></label>
          <label class="grid gap-1">来源策略<Input v-model:value="dictionaryForm.source" /></label>
          <label class="grid gap-1">
            失效时间
            <Input
              v-model:value="dictionaryForm.expiresAt"
              placeholder="可选，例如 2026-12-31T00:00:00Z"
            />
          </label>
          <label class="grid gap-1">
            状态
            <Select
              v-model:value="dictionaryForm.status"
              :options="[
                { label: '启用', value: 'active' },
                { label: '退役', value: 'retired' },
              ]"
            />
          </label>
          <label class="grid gap-1">
            字典值 JSON
            <Input.TextArea v-model:value="dictionaryForm.valuesJson" :rows="8" class="font-mono" />
          </label>
          <label class="grid gap-1">变更原因<Input.TextArea v-model:value="dictionaryForm.reason" :rows="2" /></label>
        </template>
        <template v-else-if="editorKind === 'media'">
          <label class="grid gap-1">媒体角色<Input v-model:value="mediaForm.role" /></label>
          <div class="grid gap-3 sm:grid-cols-2">
            <label class="grid gap-1">最少数量<InputNumber v-model:value="mediaForm.minCount" class="w-full" :min="0" /></label>
            <label class="grid gap-1">最多数量<InputNumber v-model:value="mediaForm.maxCount" class="w-full" :min="0" /></label>
            <label class="grid gap-1">最大字节数<InputNumber :value="mediaForm.maxBytes ?? undefined" class="w-full" :min="0" @update:value="mediaForm.maxBytes = typeof $event === 'number' ? $event : null" /></label>
            <label class="grid gap-1">获取方式<Input v-model:value="mediaForm.acquisitionMode" /></label>
            <label class="grid gap-1">最小宽度<InputNumber :value="mediaForm.minWidthPx ?? undefined" class="w-full" :min="0" @update:value="mediaForm.minWidthPx = typeof $event === 'number' ? $event : null" /></label>
            <label class="grid gap-1">最大宽度<InputNumber :value="mediaForm.maxWidthPx ?? undefined" class="w-full" :min="0" @update:value="mediaForm.maxWidthPx = typeof $event === 'number' ? $event : null" /></label>
            <label class="grid gap-1">最小高度<InputNumber :value="mediaForm.minHeightPx ?? undefined" class="w-full" :min="0" @update:value="mediaForm.minHeightPx = typeof $event === 'number' ? $event : null" /></label>
            <label class="grid gap-1">最大高度<InputNumber :value="mediaForm.maxHeightPx ?? undefined" class="w-full" :min="0" @update:value="mediaForm.maxHeightPx = typeof $event === 'number' ? $event : null" /></label>
          </div>
          <label class="grid gap-1">MIME JSON<Input v-model:value="mediaForm.mimeTypesJson" /></label>
          <label class="grid gap-1">容器类型 JSON<Input v-model:value="mediaForm.containerTypesJson" /></label>
          <label class="grid gap-1">编码 JSON<Input v-model:value="mediaForm.codecsJson" /></label>
          <label class="grid gap-1">处理策略 JSON<Input.TextArea v-model:value="mediaForm.processingPolicyJson" :rows="3" class="font-mono" /></label>
          <label class="grid gap-1">权利策略 JSON<Input.TextArea v-model:value="mediaForm.rightsPolicyJson" :rows="3" class="font-mono" /></label>
          <label class="grid gap-1">
            状态
            <Select
              v-model:value="mediaForm.status"
              :options="[
                { label: '启用', value: 'active' },
                { label: '草稿', value: 'draft' },
                { label: '退役', value: 'retired' },
              ]"
            />
          </label>
          <label class="grid gap-1">变更原因<Input.TextArea v-model:value="mediaForm.reason" :rows="2" /></label>
        </template>
        <template v-else>
          <label class="grid gap-1">模板键<Input v-model:value="styleForm.templateKey" /></label>
          <div class="grid gap-3 sm:grid-cols-2">
            <label class="grid gap-1">模板版本<InputNumber v-model:value="styleForm.templateVersion" class="w-full" :min="1" /></label>
            <label class="grid gap-1">适配器键<Input v-model:value="styleForm.adapterKey" /></label>
            <label class="grid gap-1">最低适配器版本<InputNumber v-model:value="styleForm.minAdapterVersion" class="w-full" :min="1" /></label>
            <label class="grid gap-1">最高适配器版本<InputNumber v-model:value="styleForm.maxAdapterVersion" class="w-full" :min="1" /></label>
          </div>
          <label class="grid gap-1">模板 Schema JSON<Input.TextArea v-model:value="styleForm.schemaJson" :rows="7" class="font-mono" /></label>
          <label class="grid gap-1">预览 JSON<Input.TextArea v-model:value="styleForm.previewJson" :rows="4" class="font-mono" /></label>
          <label class="grid gap-1">
            状态
            <Select
              v-model:value="styleForm.status"
              :options="[
                { label: '草稿', value: 'draft' },
                { label: '启用', value: 'active' },
                { label: '退役', value: 'retired' },
              ]"
            />
          </label>
          <label class="grid gap-1">变更原因<Input.TextArea v-model:value="styleForm.reason" :rows="2" /></label>
        </template>
      </div>
    </Modal>
  </div>
</template>
