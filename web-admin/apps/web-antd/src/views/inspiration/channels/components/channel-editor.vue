<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';

import {
  computed,
  nextTick,
  onBeforeUnmount,
  reactive,
  ref,
  toRaw,
  watch,
} from 'vue';

import {
  Alert,
  Avatar,
  Button,
  Col,
  Form,
  FormItem,
  Input,
  InputNumber,
  Row,
  Segmented,
  Select,
  Space,
  Spin,
  Switch,
  Table,
  Tag,
} from 'ant-design-vue';
import { Plus, Trash2 } from 'lucide-vue-next';
import { useVbenDrawer } from '@vben/common-ui';

import type {
  AdminChannel,
  AdminChannelConfigSchema,
  AdminChannelUpdatePayload,
  AdminSourcePreview,
} from '#/features/inspiration/api';
import {
  getAdminChannelConfigSchema,
  previewAdminChannelDraft,
} from '#/features/inspiration/api';
import {
  channelLifecycleOptions,
  inspirationTypeOptions,
  labelOf,
} from '#/features/inspiration/model';
import { getPipAssetUrl } from '#/lib/pip-entry';
import { channelOperationState } from '#/features/inspiration/model/channel-diagnosis';

import PlatformPicker from './platform-picker.vue';
import ChannelFieldLabel from './channel-field-label.vue';
import {
  channelCapability,
  channelCapabilityOptions,
  channelContentUseOptions,
  channelHelp,
  channelSubscriptionLabel,
  channelUpdateOptions,
} from '#/features/inspiration/model/channel-presentation';

const props = withDefaults(
  defineProps<{
    channel?: AdminChannel | null;
    disableOnOpen?: boolean;
    error?: string;
    loading?: boolean;
    open: boolean;
  }>(),
  {
    channel: null,
    error: '',
    loading: false,
  },
);

const emit = defineEmits<{
  submit: [AdminChannelUpdatePayload];
  'update:open': [boolean];
}>();
const [Drawer, drawerApi] = useVbenDrawer({
  class: 'w-full! sm:w-190! sm:max-w-full!',
  closeOnClickModal: true,
  closeOnPressEscape: true,
  destroyOnClose: true,
  footer: false,
  onBeforeClose: () => !props.loading && !draftLoading.value,
  onOpenChange: (open) => emit('update:open', open),
  title: '编辑渠道',
});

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
  defaultValue: string;
  description: string;
  example: string;
  key: string;
  originalKey: string;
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
const draftPreview = ref<AdminSourcePreview | null>(null);
const draftLoading = ref(false);
let draftRequestId = 0;
const initialSourceUrl = ref('');
const advancedOpen = ref(false);

const templateParameterTypeOptions = [
  { label: '文本', value: 'string' },
  { label: '数字', value: 'number' },
  { label: '整数', value: 'integer' },
  { label: '布尔', value: 'boolean' },
];

const editing = computed(() => Boolean(props.channel));
const executable = computed(() => form.entryType === 'executable_channel');
const workspace = computed(() => props.channel?.sourceScope === 'workspace');
const templateInstance = computed(() =>
  Boolean(props.channel?.templateChannelId),
);
const capabilityOptions = computed(() =>
  channelCapabilityOptions.map((option) => ({
    ...option,
    disabled: option.value !== 'subscription' && workspace.value,
  })),
);
const capability = computed({
  get: () => channelCapability(form),
  set: (value: string | number) => {
    if (
      !capabilityOptions.value.some(
        (option) => option.value === value && !option.disabled,
      )
    )
      return;
    form.hotlistEnabled = value !== 'subscription';
    form.subscriptionEnabled = value !== 'hotlist';
    if (form.hotlistEnabled) form.collectPolicy = 'always';
  },
});
const sourceLabel = computed(() => {
  if (!executable.value) return labelOf(form.entryType);
  if (templateInstance.value) return '模板实例';
  if (configSchema.value?.htmlToRss) return 'HTML 转 RSS';
  if (form.adapterCode === 'json_multi_source_adapter') return '多来源聚合';
  if (form.adapterCode === 'rss_hotlist_adapter') return 'RSS 热榜';
  return `${labelOf(form.collectMode)}${form.hotlistEnabled ? '热榜' : '订阅'}`;
});
const sourceAddressLabel = computed(() =>
  form.collectMode === 'html'
    ? '网页地址'
    : form.collectMode === 'rss' || form.adapterCode === 'rss_hotlist_adapter'
      ? 'Feed 地址'
      : '请求地址',
);
const configGroups = computed(() => {
  const fields = configSchema.value?.fields || [];
  const primary = fields.filter(
    (field) =>
      !executable.value ||
      field.required ||
      (field.configured && !field.writeOnly) ||
      (form.adapterCode === 'json_multi_source_adapter' &&
        field.fieldKey === 'sources'),
  );
  return [
    {
      key: 'main',
      title: executable.value ? '当前解析规则' : '模板来源',
      fields: primary,
    },
    {
      key: 'advanced',
      title: '更多解析与请求设置',
      fields: fields.filter((field) => !primary.includes(field)),
    },
  ].filter((group) => group.fields.length);
});
const policyOptions = computed(() =>
  channelUpdateOptions.filter(
    (option) => !form.hotlistEnabled || option.value === 'always',
  ),
);
const lifecycleOptions = computed(() => {
  const current = props.channel?.lifecycleStatus;
  const options = channelLifecycleOptions
    .filter(({ value }) => {
      if (current === 'disabled' || current === 'restricted')
        return value === 'disabled';
      if (value === 'active')
        return (
          executable.value &&
          current !== 'candidate' &&
          (current === 'active' || !props.channel?.manualRequired)
        );
      return true;
    })
    .map((option) => ({
      ...option,
      label:
        !executable.value && option.value === 'paused'
          ? '可使用'
          : option.label,
      disabled: false,
    }));
  if (current === 'candidate' || current === 'restricted')
    options.unshift({
      value: current,
      label:
        current === 'candidate' ? '待启用（需检查通过）' : '异常（需检查修复）',
      disabled: true,
    });
  return options;
});
const title = computed(() => `编辑渠道 · ${props.channel?.channelName || ''}`);
const logoUrl = computed(() =>
  getPipAssetUrl(props.channel?.platformLogoUrl, import.meta.env.BASE_URL),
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
  sourceUrl: [{ message: '请输入有效的网址', type: 'url' }],
};

function reset() {
  draftPreview.value = null;
  const channel = props.channel;
  form.platformId = channel?.platformId ?? null;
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
  const source = channel?.sourceUrlSummary || '';
  form.sourceUrl = source.includes('[redacted') ? '' : source;
  initialSourceUrl.value = form.sourceUrl;
  form.homeUrl = channel?.homeUrl || '';
  form.refreshIntervalSeconds = Number(channel?.refreshIntervalSeconds ?? 1800);
  form.priority = Number(channel?.priority ?? 100);
  form.lifecycleStatus = props.disableOnOpen ? 'disabled' : channel?.lifecycleStatus || 'candidate';
  form.complianceStatus = channel?.complianceStatus || 'review';
  form.manualRequired = Boolean(channel?.manualRequired);
  form.manualRequiredReason = channel?.manualRequiredReason || 'none';
  form.heatWeight = Number(channel?.heatWeight ?? 1);
  form.sortWeight = Number(channel?.sortWeight ?? 0);
  localError.value = '';
  advancedOpen.value = false;
  draftRequestId++;
  draftLoading.value = false;
  void nextTick(() => formRef.value?.clearValidate());
}

watch(() => [props.open, props.channel], reset, { immediate: true });
watch(
  () => props.open,
  (open) => {
    if (open) drawerApi.open();
    else drawerApi.setState({ isOpen: false });
  },
  { immediate: true },
);
watch(
  () => props.loading || draftLoading.value,
  (submitting) => drawerApi.setState({ submitting }),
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
      form.subscriptionCatalogVisible = false;
    }
  },
);

watch(
  () => form.hotlistEnabled || form.subscriptionEnabled,
  (enabled) => {
    if (!enabled) form.followable = false;
  },
);

function normalizedConfigValue(value: unknown, inputType: string) {
  if (value === undefined || value === null || value === '') return null;
  if (inputType === 'json') return JSON.parse(String(value));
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
  const result: Record<string, unknown> = {};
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
      defaultValue: String(definition.default ?? ''),
      description: String(definition.description || ''),
      example:
        definition.example === null || definition.example === undefined
          ? ''
          : String(definition.example),
      key,
      originalKey: key,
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
  const schema = structuredClone(
    toRaw(templateSchemaBase.value || {}),
  ) as Record<string, unknown>;
  const properties: Record<string, unknown> = {};
  const required: string[] = [];
  for (const parameter of templateParameters.value) {
    const key = parameter.key.trim();
    if (!key) continue;
    const definition: Record<string, unknown> = {
      ...parameter.raw,
      description: parameter.description.trim(),
      placeholder: parameter.placeholder.trim(),
      title: parameter.title.trim() || key,
      ...((parameter.raw.type !== null && parameter.raw.type !== undefined) ||
      !parameter.originalKey
        ? { type: parameter.type || 'string' }
        : {}),
    };
    for (const [field, value] of [
      ['example', parameter.example],
      ['default', parameter.defaultValue],
    ] as const) {
      if (value === String(parameter.raw[field] ?? '')) continue;
      if (!value.trim()) delete definition[field];
      else if (parameter.type === 'boolean') {
        if (!['true', 'false'].includes(value.trim()))
          throw new Error(
            `${parameter.title}的${field === 'default' ? '默认值' : '示例'}必须为 true 或 false`,
          );
        definition[field] = value.trim() === 'true';
      } else if (['number', 'integer'].includes(parameter.type)) {
        const number = Number(value);
        if (
          !Number.isFinite(number) ||
          (parameter.type === 'integer' && !Number.isInteger(number))
        )
          throw new Error(`${parameter.title}需要有效数字`);
        definition[field] = number;
      } else definition[field] = value.trim();
    }
    properties[key] = definition;
    if (parameter.required) required.push(key);
  }
  schema.type = 'object';
  schema.properties = properties;
  schema.required = required;
  return schema;
}

function addTemplateParameter() {
  templateParameters.value.push({
    defaultValue: '',
    description: '',
    example: '',
    key: '',
    originalKey: '',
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

function templateOptions(parameter: TemplateParameterEditorRow) {
  return Array.isArray(parameter.raw.options)
    ? parameter.raw.options
        .map((option) =>
          option && typeof option === 'object'
            ? `${String(option.label ?? option.value ?? '')} (${String(option.value ?? '')})`
            : String(option),
        )
        .join('、')
    : '';
}

function validateConfigFields() {
  if (configError.value) return configError.value;
  if (!configSchema.value) return '解析配置尚未加载完成，请稍候';
  for (const field of configSchema.value.fields || []) {
    if (
      editing.value &&
      configValues[field.fieldKey] === initialConfigValues.value[field.fieldKey]
    )
      continue;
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
  if (form.hotlistEnabled && form.collectPolicy !== 'always')
    return '热榜渠道需要持续采集';
  return '';
}

async function loadConfigSchema() {
  const currentRequestId = ++configRequestId;
  if (!props.open || !editing.value) {
    configLoading.value = false;
    return;
  }
  configLoading.value = true;
  configError.value = '';
  configSchema.value = null;
  templateParameters.value = [];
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
    const source = result.sourceUrlSummary || '';
    form.sourceUrl = source.includes('[redacted') ? '' : source;
    initialSourceUrl.value = form.sourceUrl;
    Object.keys(configValues).forEach((key) => delete configValues[key]);
    const initial: Record<string, boolean | null | number | string> = {};
    for (const field of result.fields || []) {
      const value =
        field.inputType === 'json' &&
        field.value !== null &&
        field.value !== undefined
          ? JSON.stringify(field.value, null, 2)
          : field.inputType === 'boolean' && field.value !== null
            ? String(field.value)
            : ((field.value as boolean | null | number | string) ?? '');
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
    props.channel?.version,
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
    platformId: form.platformId,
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
  if (!props.channel) throw new Error('编辑渠道不存在');
  const templateSchemaJson = JSON.stringify(buildTemplateSchema());

  const configPatch = configObject(true);
  return {
    ...commonPayload(),
    channelId: props.channel.channelId,
    complianceStatus: form.complianceStatus,
    followable: form.followable,
    hotlistCatalogVisible: form.hotlistCatalogVisible,
    lifecycleStatus: form.lifecycleStatus,
    manualRequired: form.manualRequired,
    manualRequiredReason: form.manualRequiredReason.trim(),
    subscriptionCatalogVisible: form.subscriptionCatalogVisible,
    version: Number(props.channel.version || 0),
    ...(form.sourceUrl.trim() !== initialSourceUrl.value &&
    form.sourceUrl.trim()
      ? { sourceUrl: form.sourceUrl.trim() }
      : {}),
    ...(form.entryType !== 'executable_channel' &&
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
  let validationError = '';
  try {
    validationError =
      validateBusinessFields() ||
      validateConfigFields() ||
      (executable.value ? '' : validateTemplateParameters());
    configObject(true);
    buildTemplateSchema();
  } catch (reason) {
    validationError =
      reason instanceof Error ? reason.message : '请检查解析配置中的 JSON 格式';
  }
  if (validationError) {
    localError.value = validationError;
    return;
  }
  emit('submit', buildPayload());
}

function close() {
  if (!props.loading && !draftLoading.value) void drawerApi.close();
}

async function previewDraft() {
  if (draftLoading.value || props.loading) return;
  draftLoading.value = true;
  localError.value = '';
  const request = ++draftRequestId;
  try {
    await formRef.value?.validate();
    const validationError = validateBusinessFields() || validateConfigFields();
    if (validationError) throw new Error(validationError);
    const result = await previewAdminChannelDraft(buildPayload());
    if (request === draftRequestId) draftPreview.value = result;
  } catch (reason) {
    if (request !== draftRequestId) return;
    draftPreview.value = null;
    localError.value =
      reason instanceof Error ? reason.message : '来源验证失败';
  } finally {
    if (request === draftRequestId) draftLoading.value = false;
  }
}
watch(
  () => [form.sourceUrl, JSON.stringify(configValues)],
  () => {
    draftPreview.value = null;
  },
);
onBeforeUnmount(() => {
  configRequestId++;
  draftRequestId++;
});
</script>

<template>
  <Drawer>
    <template #title>{{ title }}</template>
    <template #extra>
      <Space wrap>
        <Button :disabled="loading || draftLoading" @click="close">取消</Button>
        <Button
          type="primary"
          :loading="loading"
          :disabled="draftLoading || configLoading"
          @click="handleSubmit"
        >
          保存
        </Button>
      </Space>
    </template>

    <div class="space-y-6">
      <Alert v-if="error" :message="error" show-icon type="error" />
      <Alert v-if="localError" :message="localError" show-icon type="error" />
      <div class="flex min-w-0 items-start gap-3 border-b pb-5">
        <Avatar shape="square" :size="40" :src="logoUrl || undefined">
          {{ channel?.platformName?.slice(0, 1) || 'P' }}
        </Avatar>
        <div class="min-w-0">
          <div class="mb-2 break-words font-medium">
            {{ channel?.platformName || '未归属平台' }} ·
            {{ channel?.channelName }}
          </div>
          <Space wrap :size="4">
            <Tag>{{ sourceLabel }}</Tag>
            <Tag>{{
              workspace ? `工作区 ${channel?.workspaceId}` : '系统渠道'
            }}</Tag>
            <Tag v-if="channel" :color="channelOperationState(channel).color">{{
              channelOperationState(channel).label
            }}</Tag>
          </Space>
        </div>
      </div>

      <Form
        ref="formRef"
        :model="form"
        :rules="rules"
        :disabled="loading || draftLoading"
        layout="vertical"
        @finish="handleSubmit"
      >
        <section>
          <div class="mb-4 text-base font-semibold">基本信息</div>
          <Row :gutter="16">
            <Col :xs="24" :sm="12">
              <FormItem name="platformId">
                <template #label
                  ><ChannelFieldLabel
                    label="所属平台"
                    :help="channelHelp.platform"
                /></template>
                <PlatformPicker
                  v-model="form.platformId"
                  :initial-platform-key="channel?.platformKey"
                  :initial-platform-name="channel?.platformName"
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
              <FormItem>
                <template #label
                  ><ChannelFieldLabel label="灵感类型" :help="channelHelp.type"
                /></template>
                <Select
                  v-model:value="form.recommendedInspirationType"
                  :options="inspirationTypeOptions"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem label="渠道主页" name="homeUrl">
                <Input v-model:value="form.homeUrl" placeholder="https://..." />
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

        <section class="border-t pt-5">
          <h3 class="mb-4 text-sm font-semibold">前台展示与更新</h3>
          <Row :gutter="16">
            <Col :span="24">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="渠道用途"
                    :help="channelHelp.capability"
                /></template>
                <Segmented
                  v-if="executable"
                  v-model:value="capability"
                  :options="capabilityOptions"
                  :disabled="loading || draftLoading || configLoading"
                  aria-label="渠道用途"
                  block
                  class="max-w-lg"
                />
                <Tag v-else>订阅模板</Tag>
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    :label="executable ? '启停设置' : '模板使用'"
                    :help="
                      executable
                        ? channelHelp.lifecycle
                        : channelHelp.templateLifecycle
                    "
                /></template>
                <Select
                  v-model:value="form.lifecycleStatus"
                  :options="lifecycleOptions"
                />
              </FormItem>
            </Col>
            <Col v-if="executable" :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="更新方式"
                    :help="channelHelp.policy"
                /></template>
                <Select
                  v-model:value="form.collectPolicy"
                  :options="policyOptions"
                />
              </FormItem>
            </Col>
            <Col
              v-if="executable && form.collectPolicy !== 'manual'"
              :xs="24"
              :sm="12"
            >
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="更新间隔（秒）"
                    :help="channelHelp.interval"
                /></template>
                <InputNumber
                  v-model:value="form.refreshIntervalSeconds"
                  class="w-full"
                  :min="60"
                  :precision="0"
                />
              </FormItem>
            </Col>
            <Col v-if="executable" :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    :label="channelSubscriptionLabel(form)"
                    :help="channelHelp.followable"
                /></template>
                <Switch
                  v-model:checked="form.followable"
                  :disabled="!form.hotlistEnabled && !form.subscriptionEnabled"
                />
              </FormItem>
            </Col>
            <Col v-if="!workspace && form.hotlistEnabled" :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="热榜目录显示"
                    :help="channelHelp.hotlistCatalog"
                /></template>
                <Switch v-model:checked="form.hotlistCatalogVisible" />
              </FormItem>
            </Col>
            <Col
              v-if="!workspace && form.subscriptionEnabled"
              :xs="24"
              :sm="12"
            >
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="订阅目录显示"
                    :help="channelHelp.subscriptionCatalog"
                /></template>
                <Switch v-model:checked="form.subscriptionCatalogVisible" />
              </FormItem>
            </Col>
          </Row>
        </section>

        <details class="border-t py-4" :open="Boolean(configError)">
          <summary class="cursor-pointer text-sm font-semibold">
            来源与解析
          </summary>
          <div class="mt-4">
            <Row :gutter="16">
              <Col v-if="executable" :span="24">
                <FormItem name="sourceUrl">
                  <template #label
                    ><ChannelFieldLabel
                      :label="sourceAddressLabel"
                      :help="channelHelp.source"
                  /></template>
                  <Input
                    v-model:value="form.sourceUrl"
                    :disabled="
                      templateInstance ||
                      form.adapterCode === 'json_multi_source_adapter'
                    "
                    :placeholder="
                      configSchema?.sourceUrlConfigured
                        ? '已配置，留空保持原地址'
                        : 'https://...'
                    "
                  />
                  <div
                    v-if="configSchema?.sourceUrlSummary && !initialSourceUrl"
                    class="mt-2 break-all text-xs text-muted-foreground"
                  >
                    当前地址：{{ configSchema.sourceUrlSummary }}
                  </div>
                  <div
                    v-if="templateInstance"
                    class="mt-2 text-xs text-muted-foreground"
                  >
                    来源模板 {{ channel?.templateChannelId }} · 版本
                    {{ channel?.templateVersion }}
                  </div>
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
                <div v-for="group in configGroups" :key="group.key">
                  <button
                    v-if="group.key === 'advanced'"
                    type="button"
                    class="mb-4 cursor-pointer border-0 bg-transparent p-0 text-sm text-primary"
                    :aria-expanded="advancedOpen"
                    @click="advancedOpen = !advancedOpen"
                  >
                    {{ advancedOpen ? '收起更多设置' : group.title }}
                  </button>
                  <div v-else class="mb-4 text-sm font-medium">
                    {{ group.title }}
                  </div>
                  <Row
                    v-show="group.key !== 'advanced' || advancedOpen"
                    :gutter="16"
                  >
                    <Col
                      v-for="field in group.fields"
                      :key="field.fieldKey"
                      :xs="24"
                      :sm="field.inputType === 'json' ? 24 : 12"
                    >
                      <FormItem :required="field.required">
                        <template #label>
                          <ChannelFieldLabel
                            :label="field.label"
                            :help="
                              field.description ||
                              '当前来源使用的解析参数，仅修改此渠道；不确定时保留原值并请技术人员检查。'
                            "
                          />
                        </template>
                        <Input.TextArea
                          v-if="field.inputType === 'json'"
                          :value="String(configValues[field.fieldKey] ?? '')"
                          :rows="4"
                          :maxlength="16000"
                          :placeholder="
                            field.writeOnly && field.configured
                              ? '已配置，留空保持原值'
                              : '{}'
                          "
                          @update:value="
                            configValues[field.fieldKey] = String($event ?? '')
                          "
                        />
                        <InputNumber
                          v-else-if="field.inputType === 'number'"
                          class="w-full"
                          :min="0"
                          :value="
                            configValues[field.fieldKey] === '' ||
                            configValues[field.fieldKey] === null
                              ? undefined
                              : Number(configValues[field.fieldKey])
                          "
                          @update:value="
                            updateConfigNumber(field.fieldKey, $event)
                          "
                        />
                        <Select
                          v-else-if="
                            field.inputType === 'boolean' ||
                            field.inputType === 'select'
                          "
                          :allow-clear="!field.required"
                          :disabled="
                            !executable &&
                            ['providerType', 'requiresInstantiation'].includes(
                              field.fieldKey,
                            )
                          "
                          :options="configSelectOptions(field)"
                          :placeholder="field.placeholder || '请选择'"
                          :value="configSelectValue(field.fieldKey)"
                          @update:value="
                            updateConfigSelect(field.fieldKey, $event)
                          "
                        />
                        <Input
                          v-else
                          :placeholder="
                            field.writeOnly && field.configured
                              ? '已配置，留空保持原值'
                              : field.placeholder || ''
                          "
                          :value="String(configValues[field.fieldKey] ?? '')"
                          @update:value="
                            configValues[field.fieldKey] = String($event ?? '')
                          "
                        />
                      </FormItem>
                    </Col>
                  </Row>
                </div>
              </template>
            </Spin>
            <div v-if="executable" class="mb-6 mt-4">
              <Button
                :loading="draftLoading"
                :disabled="configLoading || loading"
                @click="previewDraft"
                >验证来源并查看样例</Button
              >
              <Table
                v-if="draftPreview"
                class="mt-4"
                size="small"
                row-key="url"
                :pagination="false"
                :scroll="{ x: 580, y: 280 }"
                :data-source="draftPreview.samples"
                :columns="[
                  { title: '条目', dataIndex: 'title' },
                  { title: '发布时间', dataIndex: 'publishedAt', width: 180 },
                ]"
              />
            </div>
          </div>
        </details>

        <details
          v-if="form.entryType !== 'executable_channel'"
          class="border-t py-4"
        >
          <summary class="cursor-pointer text-sm font-semibold">
            模板参数
          </summary>
          <div class="my-4 flex items-center justify-end gap-3">
            <Button @click="addTemplateParameter">
              <template #icon><Plus :size="16" /></template>
              新增参数
            </Button>
          </div>
          <div class="space-y-4">
            <div
              v-for="(parameter, index) in templateParameters"
              :key="index"
              class="border-b border-border pb-1"
            >
              <div class="mb-3 flex items-center justify-between">
                <span class="text-sm font-medium">参数 {{ index + 1 }}</span>
                <Button
                  danger
                  type="text"
                  aria-label="删除参数"
                  :disabled="Boolean(parameter.originalKey)"
                  :title="
                    parameter.originalKey
                      ? '现有参数属于模板路由协议，不能删除'
                      : '删除参数'
                  "
                  @click="removeTemplateParameter(index)"
                >
                  <template #icon><Trash2 :size="16" /></template>
                </Button>
              </div>
              <Row :gutter="16">
                <Col :xs="24" :sm="12">
                  <FormItem
                    label="参数 Key"
                    tooltip="来源路由使用的参数标识。已有 Key 不可修改，避免已生成渠道失效。"
                    ><Input
                      v-model:value="parameter.key"
                      :disabled="Boolean(parameter.originalKey)"
                  /></FormItem>
                </Col>
                <Col :xs="24" :sm="12">
                  <FormItem
                    label="显示名称"
                    tooltip="用户在前台填写模板时看到的字段名称，不改变来源参数标识。"
                    ><Input v-model:value="parameter.title"
                  /></FormItem>
                </Col>
                <Col :xs="24" :sm="8">
                  <FormItem
                    label="参数类型"
                    tooltip="来源要求的参数值类型。已有参数类型不可切换。"
                  >
                    <Select
                      v-model:value="parameter.type"
                      :disabled="Boolean(parameter.originalKey)"
                      :options="templateParameterTypeOptions"
                    />
                  </FormItem>
                </Col>
                <Col :xs="24" :sm="8">
                  <FormItem
                    label="必填参数"
                    tooltip="前台用户创建渠道时必须填写此项；已有渠道实例不受影响。"
                    ><Switch v-model:checked="parameter.required"
                  /></FormItem>
                </Col>
                <Col
                  v-if="
                    Array.isArray(templateSchemaBase.anyOfRequired) &&
                    templateSchemaBase.anyOfRequired.includes(parameter.key)
                  "
                  :span="24"
                >
                  <div class="mb-4 text-sm text-muted-foreground">
                    同组至少填写一项：{{
                      templateSchemaBase.anyOfRequired.join('、')
                    }}
                  </div>
                </Col>
                <Col :xs="24" :sm="8">
                  <FormItem
                    label="填写示例"
                    tooltip="展示给用户参考的示例，不会代替用户提交的参数。"
                    ><Input v-model:value="parameter.example"
                  /></FormItem>
                </Col>
                <Col :xs="24" :sm="12">
                  <FormItem
                    label="默认值"
                    tooltip="新建实例未填写时使用的默认参数值，不修改已有实例。"
                  >
                    <Input v-model:value="parameter.defaultValue" />
                  </FormItem>
                </Col>
                <Col v-if="parameter.raw.options" :span="24">
                  <FormItem label="来源可选值">
                    <span class="break-words">{{
                      templateOptions(parameter)
                    }}</span>
                  </FormItem>
                </Col>
                <Col :span="24">
                  <FormItem
                    label="输入提示"
                    tooltip="前台输入框为空时的提示文字。"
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
        </details>

        <details class="border-t py-4">
          <summary class="cursor-pointer text-sm font-semibold">
            高级运营设置
          </summary>
          <Row class="mt-4" :gutter="16">
            <Col v-if="form.hotlistEnabled" :xs="24" :sm="8">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="平台主热榜"
                    :help="channelHelp.primary"
                /></template>
                <Switch
                  v-model:checked="form.primaryHotlist"
                  :disabled="workspace || !form.hotlistEnabled"
                />
              </FormItem>
            </Col>
          </Row>
          <Row :gutter="16">
            <template v-if="executable && form.collectPolicy !== 'manual'">
              <Col :xs="24" :sm="12">
                <FormItem>
                  <template #label
                    ><ChannelFieldLabel
                      label="采集优先顺序"
                      :help="channelHelp.priority"
                  /></template>
                  <InputNumber
                    v-model:value="form.priority"
                    class="w-full"
                    :min="0"
                  />
                </FormItem>
              </Col>
            </template>
            <Col v-if="form.hotlistEnabled" :xs="24" :sm="12">
              <FormItem>
                <template #label>
                  <ChannelFieldLabel
                    label="热度权重"
                    :help="channelHelp.heat"
                  />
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
              <FormItem>
                <template #label
                  ><ChannelFieldLabel label="目录排序" :help="channelHelp.sort"
                /></template>
                <InputNumber
                  v-model:value="form.sortWeight"
                  class="w-full"
                  :precision="0"
                />
              </FormItem>
            </Col>
            <template v-if="editing">
              <Col :xs="24" :sm="12">
                <FormItem>
                  <template #label
                    ><ChannelFieldLabel
                      label="内容使用状态"
                      :help="channelHelp.compliance"
                  /></template>
                  <Select
                    v-model:value="form.complianceStatus"
                    :options="channelContentUseOptions"
                  />
                </FormItem>
              </Col>
              <Col v-if="form.manualRequired" :span="24">
                <FormItem label="故障处理"
                  ><span>请通过渠道详情中的一键检查修复恢复服务</span></FormItem
                >
              </Col>
            </template>
          </Row>
        </details>
      </Form>
    </div>
  </Drawer>
</template>
