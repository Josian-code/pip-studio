<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';

import { computed, nextTick, reactive, ref, toRaw, watch } from 'vue';

import {
  Alert,
  Button,
  Col,
  Drawer,
  Form,
  FormItem,
  Input,
  InputNumber,
  Row,
  Select,
  Space,
  Spin,
  Switch,
  Tooltip,
} from 'ant-design-vue';
import { CircleHelp, Plus, Trash2 } from 'lucide-vue-next';

import type {
  AdminChannel,
  AdminChannelConfigSchema,
  AdminChannelCreatePayload,
  AdminChannelUpdatePayload,
} from '#/features/inspiration/api';
import { getAdminChannelConfigSchema } from '#/features/inspiration/api';
import {
  channelLifecycleOptions,
  collectModeOptions,
  collectPolicyOptions,
  complianceStatusOptions,
  entryTypeOptions,
  inspirationTypeOptions,
  sourceKindOptions,
} from '#/features/inspiration/model';

import PlatformPicker from './platform-picker.vue';

const props = withDefaults(
  defineProps<{
    channel?: AdminChannel | null;
    error?: string;
    initialPlatformId?: null | number;
    initialPlatformKey?: null | string;
    initialPlatformName?: null | string;
    loading?: boolean;
    open: boolean;
  }>(),
  {
    channel: null,
    error: '',
    initialPlatformId: null,
    initialPlatformKey: null,
    initialPlatformName: null,
    loading: false,
  },
);

const emit = defineEmits<{
  submit: [AdminChannelCreatePayload | AdminChannelUpdatePayload];
  'update:open': [boolean];
}>();

const form = reactive({
  adapterCode: 'generic_rss',
  channelDescription: '',
  channelKey: '',
  channelName: '',
  collectMode: 'rss',
  collectPolicy: 'manual',
  complianceStatus: 'review',
  entryType: 'executable_channel',
  followable: false,
  heatWeight: 1,
  homeUrl: '',
  hotlistCatalogVisible: false,
  hotlistEnabled: false,
  lifecycleStatus: 'candidate',
  manualRequired: false,
  manualRequiredReason: 'none',
  platformId: null as null | number,
  primaryHotlist: false,
  priority: 100,
  recommendedInspirationType: 'article',
  refreshIntervalSeconds: 1800,
  reason: '',
  sortWeight: 0,
  sourceKind: 'rss',
  sourceUrl: '',
  subscriptionCatalogVisible: false,
  subscriptionEnabled: true,
});

const configSchema = ref<AdminChannelConfigSchema | null>(null);
const configValues = reactive<Record<string, boolean | null | number | string>>(
  {},
);
const initialConfigValues = ref<
  Record<string, boolean | null | number | string>
>({});
const configLoading = ref(false);
const configError = ref('');
let configRequestId = 0;

interface TemplateParameterEditorRow {
  description: string;
  example: string;
  key: string;
  placeholder: string;
  raw: Record<string, unknown>;
  required: boolean;
  title: string;
  type: string;
}

const templateParameters = ref<TemplateParameterEditorRow[]>([]);
const templateSchemaBase = ref<Record<string, unknown>>({
  properties: {},
  required: [],
  type: 'object',
});
const initialTemplateSchemaJson = ref('{}');
const localError = ref('');

const templateParameterTypeOptions = [
  { label: '文本', value: 'string' },
  { label: '数字', value: 'number' },
  { label: '布尔', value: 'boolean' },
];

const editing = computed(() => Boolean(props.channel));
const executable = computed(() => form.entryType === 'executable_channel');
const entryTypeLocked = computed(
  () => editing.value && props.channel?.entryType !== 'executable_channel',
);
const lifecycleOptions = computed(() => {
  const current = props.channel?.lifecycleStatus;
  if (current === 'disabled') {
    return channelLifecycleOptions.filter(
      (option) => option.value === 'disabled',
    );
  }
  if (current === 'restricted') {
    return channelLifecycleOptions.filter(
      (option) => option.value !== 'active',
    );
  }
  return channelLifecycleOptions;
});
const title = computed(() =>
  editing.value
    ? `编辑渠道 · ${props.channel?.channelName || ''}`
    : '新增系统渠道',
);

const formRef = ref<FormInstance>();
const rules: Record<string, Rule[]> = {
  adapterCode: [{ message: '请输入 Adapter Code', required: true }],
  channelKey: [
    { message: '请输入 Channel Key', required: true },
    {
      message: '只能使用小写字母、数字和 . _ : -',
      pattern: /^[a-z0-9][a-z0-9._:-]*$/,
    },
  ],
  channelName: [{ message: '请输入渠道名称', required: true }],
  homeUrl: [{ message: '请输入有效的网址', type: 'url' }],
  platformId: [{ message: '请选择所属平台', required: true }],
  sourceUrl: [{ message: '请输入有效的网址', type: 'url' }],
};

function reset() {
  const channel = props.channel;
  form.platformId = channel?.platformId ?? props.initialPlatformId ?? null;
  form.channelKey = channel?.channelKey || '';
  form.channelName = channel?.channelName || '';
  form.channelDescription = channel?.channelDescription || '';
  form.sourceKind = channel?.sourceKind || 'rss';
  form.hotlistEnabled = Boolean(channel?.hotlistEnabled);
  form.subscriptionEnabled = Boolean(channel?.subscriptionEnabled);
  form.recommendedInspirationType =
    channel?.recommendedInspirationType || 'article';
  form.entryType = channel?.entryType || 'executable_channel';
  form.primaryHotlist = Boolean(channel?.primaryHotlist);
  form.hotlistCatalogVisible = Boolean(channel?.hotlistCatalogVisible);
  form.subscriptionCatalogVisible = Boolean(
    channel?.subscriptionCatalogVisible,
  );
  form.followable = Boolean(channel?.followable);
  form.collectPolicy = channel?.collectPolicy || 'manual';
  form.collectMode = channel?.collectMode || 'rss';
  form.adapterCode = channel?.adapterCode || 'generic_rss';
  form.sourceUrl = '';
  form.homeUrl = channel?.homeUrl || '';
  form.refreshIntervalSeconds = Number(channel?.refreshIntervalSeconds ?? 1800);
  form.priority = Number(channel?.priority ?? 100);
  form.lifecycleStatus = channel?.lifecycleStatus || 'candidate';
  form.complianceStatus = channel?.complianceStatus || 'review';
  form.manualRequired = Boolean(channel?.manualRequired);
  form.manualRequiredReason = channel?.manualRequiredReason || 'none';
  form.heatWeight = Number(channel?.heatWeight ?? 1);
  form.sortWeight = Number(channel?.sortWeight ?? 0);
  form.reason = '';
  localError.value = '';
  void nextTick(() => formRef.value?.clearValidate());
}

watch(
  () => [
    props.open,
    props.channel,
    props.initialPlatformId,
    props.initialPlatformKey,
    props.initialPlatformName,
  ],
  reset,
  { immediate: true },
);

watch(
  () => form.hotlistEnabled,
  (enabled) => {
    if (!enabled) {
      form.hotlistCatalogVisible = false;
      form.primaryHotlist = false;
    }
  },
);

watch(
  () => form.subscriptionEnabled,
  (enabled) => {
    if (!enabled) {
      form.followable = false;
      form.subscriptionCatalogVisible = false;
    }
  },
);

function normalizedConfigValue(value: unknown, inputType: string) {
  if (value === undefined || value === null || value === '') return null;
  if (inputType === 'number') {
    const number = Number(value);
    return Number.isFinite(number) ? number : null;
  }
  if (inputType === 'boolean') {
    if (value === true || value === 'true') return true;
    if (value === false || value === 'false') return false;
    return null;
  }
  return String(value).trim() || null;
}

function configObject(onlyChanged: boolean) {
  const result: Record<string, boolean | null | number | string> = {};
  for (const field of configSchema.value?.fields || []) {
    const current = normalizedConfigValue(
      configValues[field.fieldKey],
      field.inputType,
    );
    const initial = normalizedConfigValue(
      initialConfigValues.value[field.fieldKey],
      field.inputType,
    );
    if (onlyChanged && JSON.stringify(current) === JSON.stringify(initial)) {
      continue;
    }
    if (!onlyChanged && current === null) continue;
    result[field.fieldKey] = current;
  }
  return result;
}

function configSelectOptions(field: { inputType: string; options?: string[] }) {
  if (field.inputType === 'boolean') {
    return [
      { label: '启用', value: 'true' },
      { label: '关闭', value: 'false' },
    ];
  }
  return (field.options || []).map((value) => ({ label: value, value }));
}

function configSelectValue(fieldKey: string) {
  const value = configValues[fieldKey];
  if (value === null || value === undefined || value === '') return undefined;
  return typeof value === 'boolean' ? String(value) : value;
}

function updateConfigNumber(fieldKey: string, value: unknown) {
  configValues[fieldKey] = typeof value === 'number' ? value : null;
}

function updateConfigSelect(fieldKey: string, value: unknown) {
  configValues[fieldKey] =
    typeof value === 'number' || typeof value === 'string' ? value : '';
}

function hydrateTemplateSchema(value?: Record<string, unknown>) {
  const base =
    value && typeof value === 'object'
      ? structuredClone(value)
      : { properties: {}, required: [], type: 'object' };
  const properties =
    base.properties &&
    typeof base.properties === 'object' &&
    !Array.isArray(base.properties)
      ? (base.properties as Record<string, Record<string, unknown>>)
      : {};
  const required = new Set(
    Array.isArray(base.required) ? base.required.map(String) : [],
  );
  templateSchemaBase.value = base;
  templateParameters.value = Object.entries(properties).map(
    ([key, definition]) => ({
      description: String(definition.description || ''),
      example:
        definition.example === null || definition.example === undefined
          ? ''
          : String(definition.example),
      key,
      placeholder: String(definition.placeholder || ''),
      raw: structuredClone(definition),
      required: required.has(key),
      title: String(definition.title || key),
      type: String(definition.type || 'string'),
    }),
  );
  initialTemplateSchemaJson.value = JSON.stringify(buildTemplateSchema());
}

function buildTemplateSchema() {
  const schema = structuredClone(toRaw(templateSchemaBase.value || {})) as Record<
    string,
    unknown
  >;
  const properties: Record<string, unknown> = {};
  const required: string[] = [];
  for (const parameter of templateParameters.value) {
    const key = parameter.key.trim();
    if (!key) continue;
    properties[key] = {
      ...parameter.raw,
      description: parameter.description.trim(),
      ...(parameter.example.trim()
        ? { example: parameter.example.trim() }
        : {}),
      placeholder: parameter.placeholder.trim(),
      title: parameter.title.trim() || key,
      type: parameter.type || 'string',
    };
    if (parameter.required) required.push(key);
  }
  schema.type = 'object';
  schema.properties = properties;
  schema.required = required;
  return schema;
}

function addTemplateParameter() {
  templateParameters.value.push({
    description: '',
    example: '',
    key: '',
    placeholder: '',
    raw: {},
    required: false,
    title: '',
    type: 'string',
  });
}

function removeTemplateParameter(index: number) {
  templateParameters.value.splice(index, 1);
}

function validateConfigFields() {
  if (configError.value) return configError.value;
  if (!configSchema.value) return '解析配置尚未加载完成，请稍候';
  for (const field of configSchema.value.fields || []) {
    if (
      field.required &&
      normalizedConfigValue(configValues[field.fieldKey], field.inputType) ===
        null
    ) {
      return `请填写${field.label}`;
    }
  }
  return '';
}

function validateTemplateParameters() {
  const keys = new Set<string>();
  for (const [index, parameter] of templateParameters.value.entries()) {
    const key = parameter.key.trim();
    if (!key) return `模板参数 ${index + 1} 请输入参数 Key`;
    if (keys.has(key)) return `模板参数 Key 重复：${key}`;
    if (!parameter.title.trim()) return `模板参数 ${index + 1} 请输入显示名称`;
    keys.add(key);
  }
  return '';
}

function validateBusinessFields() {
  if (!form.hotlistEnabled && !form.subscriptionEnabled) {
    return '热榜能力和订阅能力至少开启一项';
  }
  if (form.primaryHotlist && !form.hotlistEnabled) {
    return '开启热榜能力后才能设置平台主热榜';
  }
  if (form.collectPolicy === 'on_follow' && !form.subscriptionEnabled) {
    return '订阅能力关闭后不能使用订阅后采集';
  }
  return '';
}

async function loadConfigSchema() {
  if (!props.open) return;
  const currentRequestId = ++configRequestId;
  configLoading.value = true;
  configError.value = '';
  try {
    const result = await getAdminChannelConfigSchema({
      ...(props.channel?.channelId
        ? { channelId: props.channel.channelId }
        : {}),
      collectMode: form.collectMode,
      entryType: form.entryType,
      sourceKind: form.sourceKind,
    });
    if (currentRequestId !== configRequestId) return;
    configSchema.value = result;
    Object.keys(configValues).forEach((key) => delete configValues[key]);
    const initial: Record<string, boolean | null | number | string> = {};
    for (const field of result.fields || []) {
      const value =
        field.inputType === 'boolean' && field.value !== null
          ? String(field.value)
          : (field.value ?? '');
      configValues[field.fieldKey] = value;
      initial[field.fieldKey] = value;
    }
    initialConfigValues.value = initial;
    hydrateTemplateSchema(result.templateSchema);
  } catch (reason) {
    if (currentRequestId === configRequestId) {
      configError.value =
        reason instanceof Error ? reason.message : '结构化采集配置加载失败';
    }
  } finally {
    if (currentRequestId === configRequestId) configLoading.value = false;
  }
}

watch(
  () => [
    props.open,
    props.channel?.channelId,
    form.sourceKind,
    form.collectMode,
    form.entryType,
  ],
  loadConfigSchema,
  { immediate: true },
);

function commonPayload() {
  return {
    adapterCode: form.adapterCode.trim(),
    channelDescription: form.channelDescription.trim(),
    channelName: form.channelName.trim(),
    collectMode: form.collectMode,
    collectPolicy: form.collectPolicy,
    entryType: form.entryType,
    heatWeight: Number(form.heatWeight),
    homeUrl: form.homeUrl.trim(),
    hotlistEnabled: form.hotlistEnabled,
    platformId: Number(form.platformId),
    primaryHotlist: form.primaryHotlist,
    priority: Number(form.priority),
    recommendedInspirationType: form.recommendedInspirationType,
    refreshIntervalSeconds: Number(form.refreshIntervalSeconds),
    sortWeight: Number(form.sortWeight),
    sourceKind: form.sourceKind,
    subscriptionEnabled: form.subscriptionEnabled,
  };
}

function buildPayload() {
  const templateSchemaJson = JSON.stringify(buildTemplateSchema());
  if (!props.channel) {
    return {
      ...commonPayload(),
      channelKey: form.channelKey.trim(),
      configJson: JSON.stringify(configObject(false)),
      sourceUrl: form.sourceUrl.trim(),
      templateSchemaJson:
        form.entryType === 'executable_channel' ? '{}' : templateSchemaJson,
    } satisfies AdminChannelCreatePayload;
  }

  const configPatch = configObject(true);
  const clearsTemplateSchema =
    props.channel.entryType !== 'executable_channel' &&
    form.entryType === 'executable_channel';
  return {
    ...commonPayload(),
    channelId: props.channel.channelId,
    complianceStatus: form.complianceStatus,
    followable: form.followable,
    hotlistCatalogVisible: form.hotlistCatalogVisible,
    lifecycleStatus: form.lifecycleStatus,
    manualRequired: form.manualRequired,
    manualRequiredReason: form.manualRequiredReason.trim(),
    reason: form.reason.trim(),
    subscriptionCatalogVisible: form.subscriptionCatalogVisible,
    version: Number(props.channel.version || 0),
    ...(form.sourceUrl.trim() ? { sourceUrl: form.sourceUrl.trim() } : {}),
    ...(clearsTemplateSchema
      ? { templateSchemaJson: '{}' }
      : form.entryType !== 'executable_channel' &&
          templateSchemaJson !== initialTemplateSchemaJson.value
        ? { templateSchemaJson }
        : {}),
    ...(Object.keys(configPatch).length
      ? { configPatchJson: JSON.stringify(configPatch) }
      : {}),
  } satisfies AdminChannelUpdatePayload;
}

async function handleSubmit() {
  localError.value = '';
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  const validationError =
    validateBusinessFields() ||
    validateConfigFields() ||
    (executable.value ? '' : validateTemplateParameters());
  if (validationError) {
    localError.value = validationError;
    return;
  }
  emit('submit', buildPayload());
}

function close() {
  if (!props.loading) emit('update:open', false);
}
</script>

<template>
  <Drawer
    destroy-on-close
    :open="open"
    :title="title"
    width="min(820px, 100vw)"
    @close="close"
  >
    <template #extra>
      <Space>
        <Button :disabled="loading" @click="close">取消</Button>
        <Button type="primary" :loading="loading" @click="handleSubmit">
          {{ editing ? '预览变更影响' : '创建候选渠道' }}
        </Button>
      </Space>
    </template>

    <div class="space-y-6">
      <Alert v-if="error" :message="error" show-icon type="error" />
      <Alert v-if="localError" :message="localError" show-icon type="error" />

      <Form
        ref="formRef"
        :model="form"
        :rules="rules"
        layout="vertical"
        @finish="handleSubmit"
      >
        <section>
          <div class="mb-4 text-base font-semibold">渠道资料</div>
          <Row :gutter="16">
            <Col :xs="24" :sm="12">
              <FormItem label="所属平台" name="platformId">
                <PlatformPicker
                  v-model="form.platformId"
                  :initial-platform-key="
                    channel?.platformKey || initialPlatformKey
                  "
                  :initial-platform-name="
                    channel?.platformName || initialPlatformName
                  "
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="渠道名称" name="channelName">
                <Input
                  v-model:value="form.channelName"
                  placeholder="用户看到的渠道名称"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="Channel Key" name="channelKey">
                <Input
                  v-model:value="form.channelKey"
                  :disabled="editing"
                  placeholder="例如 bilibili.hot"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="推荐灵感类型">
                <Select
                  v-model:value="form.recommendedInspirationType"
                  :options="inspirationTypeOptions"
                />
              </FormItem>
            </Col>
            <Col :span="24">
              <FormItem label="渠道描述">
                <Input.TextArea
                  v-model:value="form.channelDescription"
                  :maxlength="4000"
                  placeholder="说明这个渠道提供什么内容"
                  :rows="3"
                  show-count
                />
              </FormItem>
            </Col>
          </Row>
        </section>

        <section>
          <div class="mb-4 text-base font-semibold">能力与目录</div>
          <Row :gutter="16">
            <Col :xs="24" :sm="12">
              <FormItem label="热榜能力">
                <div class="flex min-h-8 items-center gap-3">
                  <Switch v-model:checked="form.hotlistEnabled" />
                  <span class="text-sm text-muted-foreground"
                    >参与热点采集</span
                  >
                </div>
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="订阅能力">
                <div class="flex min-h-8 items-center gap-3">
                  <Switch v-model:checked="form.subscriptionEnabled" />
                  <span class="text-sm text-muted-foreground"
                    >允许用户订阅</span
                  >
                </div>
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label>
                  目录类型
                  <Tooltip
                    v-if="entryTypeLocked"
                    title="参数模板的目录类型由模板身份决定，编辑时不可修改"
                  >
                    <CircleHelp
                      class="ml-1 inline-block size-3.5 text-muted-foreground"
                    />
                  </Tooltip>
                </template>
                <Select
                  v-model:value="form.entryType"
                  :disabled="entryTypeLocked"
                  :options="entryTypeOptions"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="平台主热榜">
                <div class="flex min-h-8 items-center gap-3">
                  <Switch
                    v-model:checked="form.primaryHotlist"
                    :disabled="!form.hotlistEnabled"
                  />
                  <span class="text-sm text-muted-foreground"
                    >每个平台仅一个</span
                  >
                </div>
              </FormItem>
            </Col>
            <template v-if="editing">
              <Col :xs="24" :sm="8">
                <FormItem label="热榜目录显示">
                  <Switch
                    v-model:checked="form.hotlistCatalogVisible"
                    :disabled="!form.hotlistEnabled"
                  />
                </FormItem>
              </Col>
              <Col :xs="24" :sm="8">
                <FormItem label="订阅目录显示">
                  <Switch
                    v-model:checked="form.subscriptionCatalogVisible"
                    :disabled="!form.subscriptionEnabled"
                  />
                </FormItem>
              </Col>
              <Col :xs="24" :sm="8">
                <FormItem label="允许新订阅">
                  <Switch
                    v-model:checked="form.followable"
                    :disabled="
                      !form.subscriptionEnabled &&
                      form.entryType === 'executable_channel'
                    "
                  />
                </FormItem>
              </Col>
            </template>
          </Row>
        </section>

        <section>
          <div class="mb-4 text-base font-semibold">来源与解析</div>
          <Row :gutter="16">
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label>
                  来源形式
                  <Tooltip title="来源的协议或页面形式，用于选择对应解析配置">
                    <CircleHelp
                      class="ml-1 inline-block size-3.5 text-muted-foreground"
                    />
                  </Tooltip>
                </template>
                <Select
                  v-model:value="form.sourceKind"
                  :options="sourceKindOptions"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label>
                  采集方式
                  <Tooltip title="决定解析配置字段和采集适配方式">
                    <CircleHelp
                      class="ml-1 inline-block size-3.5 text-muted-foreground"
                    />
                  </Tooltip>
                </template>
                <Select
                  v-model:value="form.collectMode"
                  :options="collectModeOptions"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="来源地址" name="sourceUrl">
                <Input
                  v-model:value="form.sourceUrl"
                  :placeholder="
                    editing ? '留空表示保持现有来源地址' : 'https://...'
                  "
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="渠道主页" name="homeUrl">
                <Input v-model:value="form.homeUrl" placeholder="https://..." />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem name="adapterCode">
                <template #label>
                  采集适配器
                  <Tooltip title="执行采集时使用的适配器标识">
                    <CircleHelp
                      class="ml-1 inline-block size-3.5 text-muted-foreground"
                    />
                  </Tooltip>
                </template>
                <Input
                  v-model:value="form.adapterCode"
                  placeholder="例如 generic_json"
                />
              </FormItem>
            </Col>
          </Row>

          <Spin :spinning="configLoading">
            <Alert
              v-if="configError"
              :message="configError"
              show-icon
              type="error"
            />
            <template v-else-if="configSchema?.fields?.length">
              <div
                class="mb-4 mt-2 flex items-center gap-1 text-sm font-medium"
              >
                <span>解析配置</span>
                <Tooltip
                  title="只显示当前采集方式支持的字段，未展开字段会保留原值"
                >
                  <CircleHelp class="size-3.5 text-muted-foreground" />
                </Tooltip>
              </div>
              <Row :gutter="16">
                <Col
                  v-for="field in configSchema.fields"
                  :key="field.fieldKey"
                  :xs="24"
                  :sm="12"
                >
                  <FormItem :required="field.required">
                    <template #label>
                      {{ field.label }}
                      <Tooltip
                        v-if="field.description"
                        :title="field.description"
                      >
                        <CircleHelp
                          class="ml-1 inline-block size-3.5 text-muted-foreground"
                        />
                      </Tooltip>
                    </template>
                    <InputNumber
                      v-if="field.inputType === 'number'"
                      class="w-full"
                      :min="0"
                      :value="
                        configValues[field.fieldKey] === '' ||
                        configValues[field.fieldKey] === null
                          ? undefined
                          : Number(configValues[field.fieldKey])
                      "
                      @update:value="updateConfigNumber(field.fieldKey, $event)"
                    />
                    <Select
                      v-else-if="
                        field.inputType === 'boolean' ||
                        field.inputType === 'select'
                      "
                      :allow-clear="!field.required"
                      :options="configSelectOptions(field)"
                      :placeholder="field.placeholder || '请选择'"
                      :value="configSelectValue(field.fieldKey)"
                      @update:value="updateConfigSelect(field.fieldKey, $event)"
                    />
                    <Input
                      v-else
                      :placeholder="field.placeholder || ''"
                      :value="String(configValues[field.fieldKey] ?? '')"
                      @update:value="
                        configValues[field.fieldKey] = String($event ?? '')
                      "
                    />
                  </FormItem>
                </Col>
              </Row>
              <div
                v-if="configSchema.advancedFieldKeys?.length"
                class="text-xs text-muted-foreground"
              >
                未在本页展开的配置会保留：{{
                  configSchema.advancedFieldKeys.join('、')
                }}
              </div>
            </template>
          </Spin>
        </section>

        <section v-if="form.entryType !== 'executable_channel'">
          <div class="mb-4 flex items-center justify-between gap-3">
            <div class="text-base font-semibold">模板参数</div>
            <Button @click="addTemplateParameter">
              <template #icon><Plus :size="16" /></template>
              新增参数
            </Button>
          </div>
          <div class="space-y-4">
            <div
              v-for="(parameter, index) in templateParameters"
              :key="`${parameter.key}-${index}`"
              class="border-b border-border pb-1"
            >
              <div class="mb-3 flex items-center justify-between">
                <span class="text-sm font-medium">参数 {{ index + 1 }}</span>
                <Button
                  danger
                  type="text"
                  @click="removeTemplateParameter(index)"
                >
                  <template #icon><Trash2 :size="16" /></template>
                </Button>
              </div>
              <Row :gutter="16">
                <Col :xs="24" :sm="12">
                  <FormItem label="参数 Key"
                    ><Input v-model:value="parameter.key"
                  /></FormItem>
                </Col>
                <Col :xs="24" :sm="12">
                  <FormItem label="显示名称"
                    ><Input v-model:value="parameter.title"
                  /></FormItem>
                </Col>
                <Col :xs="24" :sm="8">
                  <FormItem label="参数类型">
                    <Select
                      v-model:value="parameter.type"
                      :options="templateParameterTypeOptions"
                    />
                  </FormItem>
                </Col>
                <Col :xs="24" :sm="8">
                  <FormItem label="必填参数"
                    ><Switch v-model:checked="parameter.required"
                  /></FormItem>
                </Col>
                <Col :xs="24" :sm="8">
                  <FormItem label="填写示例"
                    ><Input v-model:value="parameter.example"
                  /></FormItem>
                </Col>
                <Col :span="24">
                  <FormItem label="输入提示"
                    ><Input v-model:value="parameter.placeholder"
                  /></FormItem>
                </Col>
                <Col :span="24">
                  <FormItem label="参数说明">
                    <Input.TextArea
                      v-model:value="parameter.description"
                      :rows="2"
                    />
                  </FormItem>
                </Col>
              </Row>
            </div>
            <div
              v-if="!templateParameters.length"
              class="py-2 text-sm text-muted-foreground"
            >
              当前模板没有参数。
            </div>
          </div>
        </section>

        <section>
          <div class="mb-4 text-base font-semibold">运行与治理</div>
          <Row :gutter="16">
            <template v-if="executable">
              <Col :xs="24" :sm="12">
                <FormItem label="采集策略">
                  <Select
                    v-model:value="form.collectPolicy"
                    :options="collectPolicyOptions"
                  />
                </FormItem>
              </Col>
              <Col :xs="24" :sm="12">
                <FormItem label="采集间隔（秒）">
                  <InputNumber
                    v-model:value="form.refreshIntervalSeconds"
                    class="w-full"
                    :min="60"
                  />
                </FormItem>
              </Col>
              <Col :xs="24" :sm="12">
                <FormItem label="调度优先级">
                  <InputNumber
                    v-model:value="form.priority"
                    class="w-full"
                    :min="0"
                  />
                </FormItem>
              </Col>
            </template>
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label>
                  热度权重
                  <Tooltip title="权重越大，热点排序越靠前">
                    <CircleHelp
                      class="ml-1 inline-block size-3.5 text-muted-foreground"
                    />
                  </Tooltip>
                </template>
                <InputNumber
                  v-model:value="form.heatWeight"
                  class="w-full"
                  :max="1"
                  :min="0.1"
                  :precision="4"
                  :step="0.1"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="目录排序值">
                <InputNumber
                  v-model:value="form.sortWeight"
                  class="w-full"
                  :precision="0"
                />
              </FormItem>
            </Col>
            <template v-if="editing">
              <Col :xs="24" :sm="12">
                <FormItem label="生命周期">
                  <Select
                    v-model:value="form.lifecycleStatus"
                    :options="lifecycleOptions"
                  />
                </FormItem>
              </Col>
              <Col :xs="24" :sm="12">
                <FormItem label="合规状态">
                  <Select
                    v-model:value="form.complianceStatus"
                    :options="complianceStatusOptions"
                  />
                </FormItem>
              </Col>
              <Col :xs="24" :sm="12">
                <FormItem label="需要人工介入">
                  <div class="flex min-h-8 items-center">
                    <Switch v-model:checked="form.manualRequired" />
                  </div>
                </FormItem>
              </Col>
              <Col :xs="24" :sm="12">
                <FormItem label="人工介入原因">
                  <Input
                    v-model:value="form.manualRequiredReason"
                    :disabled="!form.manualRequired"
                    placeholder="例如 missing_token"
                  />
                </FormItem>
              </Col>
              <Col :span="24">
                <FormItem label="变更原因">
                  <Input.TextArea
                    v-model:value="form.reason"
                    :maxlength="500"
                    placeholder="涉及来源、能力、目录或运行状态的变更需要填写原因"
                    :rows="3"
                    show-count
                  />
                </FormItem>
              </Col>
            </template>
          </Row>
        </section>
      </Form>
    </div>
  </Drawer>
</template>
