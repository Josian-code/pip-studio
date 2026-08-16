<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Card,
  Col,
  Divider,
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
  TypographyText,
} from 'ant-design-vue';
import { Plus, Trash2 } from 'lucide-vue-next';

import type {
  AdminChannel,
  AdminChannelConfigSchema,
  AdminChannelCreatePayload,
  AdminChannelUpdatePayload,
} from '#/features/inspiration/api';
import { getAdminChannelConfigSchema } from '#/features/inspiration/api';
import {
  authModeOptions,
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
  adapterCode: 'none',
  authMode: 'none',
  channelDescription: '',
  channelKey: '',
  channelName: '',
  collectMode: 'rss',
  collectPolicy: 'manual',
  complianceStatus: 'review',
  configSchemaVersion: 'inspiration-channel-v1',
  entryType: 'executable_channel',
  followable: false,
  heatWeight: 1,
  homeUrl: '',
  hotlistCatalogVisible: false,
  hotlistEnabled: false,
  iconSourceUrl: '',
  iconStorageKey: '',
  languageOverride: '',
  lifecycleStatus: 'candidate',
  manualRequired: false,
  manualRequiredReason: 'none',
  platformId: null as null | number,
  primaryHotlist: false,
  priority: 100,
  recommendedInspirationType: 'article',
  refreshIntervalSeconds: 1800,
  regionOverride: '',
  reason: '',
  sortWeight: 0,
  sourceKind: 'rss',
  sourceUrl: '',
  subscriptionCatalogVisible: false,
  subscriptionEnabled: true,
  timezoneOverride: '',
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

const editing = computed(() => Boolean(props.channel));
const title = computed(() =>
  editing.value
    ? `编辑渠道 · ${props.channel?.channelName || ''}`
    : '新增系统渠道',
);

function reset() {
  const channel = props.channel;
  form.platformId = channel?.platformId ?? props.initialPlatformId ?? null;
  form.channelKey = channel?.channelKey || '';
  form.channelName = channel?.channelName || '';
  form.channelDescription = channel?.channelDescription || '';
  form.iconSourceUrl = '';
  form.iconStorageKey = '';
  form.sourceKind = channel?.sourceKind || 'rss';
  form.hotlistEnabled = Boolean(channel?.hotlistEnabled);
  form.subscriptionEnabled = Boolean(channel?.subscriptionEnabled);
  form.recommendedInspirationType =
    channel?.recommendedInspirationType || 'article';
  form.entryType = channel?.entryType || 'executable_channel';
  form.primaryHotlist = Boolean(channel?.primaryHotlist);
  form.regionOverride = channel?.regionOverride || '';
  form.languageOverride = channel?.languageOverride || '';
  form.timezoneOverride = channel?.timezoneOverride || '';
  form.hotlistCatalogVisible = Boolean(channel?.hotlistCatalogVisible);
  form.subscriptionCatalogVisible = Boolean(
    channel?.subscriptionCatalogVisible,
  );
  form.followable = Boolean(channel?.followable);
  form.collectPolicy = channel?.collectPolicy || 'manual';
  form.collectMode = channel?.collectMode || 'rss';
  form.adapterCode = channel?.adapterCode || 'none';
  form.authMode = channel?.authMode || 'none';
  form.sourceUrl = '';
  form.homeUrl = channel?.homeUrl || '';
  form.configSchemaVersion =
    channel?.configSchemaVersion || 'inspiration-channel-v1';
  form.refreshIntervalSeconds = Number(channel?.refreshIntervalSeconds ?? 1800);
  form.priority = Number(channel?.priority ?? 100);
  form.lifecycleStatus = channel?.lifecycleStatus || 'candidate';
  form.complianceStatus = channel?.complianceStatus || 'review';
  form.manualRequired = Boolean(channel?.manualRequired);
  form.manualRequiredReason = channel?.manualRequiredReason || 'none';
  form.heatWeight = Number(channel?.heatWeight ?? 1);
  form.sortWeight = Number(channel?.sortWeight ?? 0);
  form.reason = '';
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
      ...(editing.value ? [{ label: '保持现状', value: '' }] : []),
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
  const schema = structuredClone(templateSchemaBase.value || {}) as Record<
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
    form.configSchemaVersion = result.schemaVersion || form.configSchemaVersion;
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
    authMode: form.authMode,
    channelDescription: form.channelDescription.trim(),
    channelName: form.channelName.trim(),
    collectMode: form.collectMode,
    collectPolicy: form.collectPolicy,
    configSchemaVersion: form.configSchemaVersion.trim(),
    entryType: form.entryType,
    heatWeight: Number(form.heatWeight),
    homeUrl: form.homeUrl.trim(),
    hotlistEnabled: form.hotlistEnabled,
    languageOverride: form.languageOverride.trim(),
    platformId: Number(form.platformId),
    primaryHotlist: form.primaryHotlist,
    priority: Number(form.priority),
    recommendedInspirationType: form.recommendedInspirationType,
    refreshIntervalSeconds: Number(form.refreshIntervalSeconds),
    regionOverride: form.regionOverride.trim(),
    sortWeight: Number(form.sortWeight),
    sourceKind: form.sourceKind,
    subscriptionEnabled: form.subscriptionEnabled,
    timezoneOverride: form.timezoneOverride.trim(),
  };
}

function buildPayload() {
  const templateSchemaJson = JSON.stringify(buildTemplateSchema());
  if (!props.channel) {
    return {
      ...commonPayload(),
      channelKey: form.channelKey.trim(),
      configJson: JSON.stringify(configObject(false)),
      credentialProfileKey: 'none',
      iconSourceUrl: form.iconSourceUrl.trim(),
      iconStorageKey: form.iconStorageKey.trim(),
      sourceUrl: form.sourceUrl.trim(),
      templateSchemaJson:
        form.entryType === 'executable_channel' ? '{}' : templateSchemaJson,
    } satisfies AdminChannelCreatePayload;
  }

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
    reason: form.reason.trim(),
    subscriptionCatalogVisible: form.subscriptionCatalogVisible,
    version: Number(props.channel.version || 0),
    ...(form.iconSourceUrl.trim()
      ? { iconSourceUrl: form.iconSourceUrl.trim() }
      : {}),
    ...(form.iconStorageKey.trim()
      ? { iconStorageKey: form.iconStorageKey.trim() }
      : {}),
    ...(form.sourceUrl.trim() ? { sourceUrl: form.sourceUrl.trim() } : {}),
    ...(form.entryType !== 'executable_channel' &&
    templateSchemaJson !== initialTemplateSchemaJson.value
      ? { templateSchemaJson }
      : {}),
    ...(Object.keys(configPatch).length
      ? { configPatchJson: JSON.stringify(configPatch) }
      : {}),
  } satisfies AdminChannelUpdatePayload;
}

function handleSubmit() {
  if (
    !form.platformId ||
    !form.channelName.trim() ||
    (!editing.value && !form.channelKey.trim()) ||
    !form.adapterCode.trim()
  ) {
    return;
  }
  emit('submit', buildPayload());
}
</script>

<template>
  <Drawer
    :destroy-on-close="true"
    :open="open"
    :title="title"
    width="900"
    @close="emit('update:open', false)"
  >
    <Form layout="vertical" @finish="handleSubmit">
      <div class="space-y-5">
        <Alert v-if="error" :message="error" show-icon type="error" />
        <Alert
          description="来源形式、采集模式、目录类型和业务能力分别维护；受保护配置在编辑时留空即保持现状。"
          message="渠道是采集、热榜、订阅和状态治理的核心对象"
          show-icon
          type="info"
        />

        <Divider orientation="left">基础身份</Divider>
        <Row :gutter="16">
          <Col :md="12" :xs="24">
            <FormItem label="所属平台" required>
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
          <Col :md="12" :xs="24">
            <FormItem label="Channel Key" required>
              <Input
                v-model:value="form.channelKey"
                :disabled="editing"
                placeholder="例如 bilibili.hot"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="渠道名称" required>
              <Input
                v-model:value="form.channelName"
                placeholder="用户看到的渠道名称"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="推荐灵感类型">
              <Select
                v-model:value="form.recommendedInspirationType"
                :options="inspirationTypeOptions"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="图标来源地址">
              <Input
                v-model:value="form.iconSourceUrl"
                :placeholder="editing ? '留空表示保持现状' : 'https://...'"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="图标本地存储 Key">
              <Input
                v-model:value="form.iconStorageKey"
                :placeholder="
                  editing ? '留空表示保持现状' : '可选，本地资源 Key'
                "
              />
            </FormItem>
          </Col>
        </Row>
        <FormItem label="渠道描述">
          <Input.TextArea v-model:value="form.channelDescription" :rows="3" />
        </FormItem>

        <Divider orientation="left">能力与目录</Divider>
        <Row :gutter="16">
          <Col :md="12" :xs="24">
            <Card size="small" title="热榜能力">
              <template #extra
                ><Switch v-model:checked="form.hotlistEnabled"
              /></template>
              参与热榜采集和全网归一化。
            </Card>
          </Col>
          <Col :md="12" :xs="24">
            <Card size="small" title="订阅能力">
              <template #extra
                ><Switch v-model:checked="form.subscriptionEnabled"
              /></template>
              进入订阅发现和用户订阅。
            </Card>
          </Col>
        </Row>
        <Row v-if="editing" :gutter="16">
          <Col :md="8" :xs="24">
            <FormItem label="热榜目录可见">
              <Switch v-model:checked="form.hotlistCatalogVisible" />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="订阅目录可见">
              <Switch v-model:checked="form.subscriptionCatalogVisible" />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="允许新关注">
              <Switch v-model:checked="form.followable" />
            </FormItem>
          </Col>
        </Row>
        <Row :gutter="16">
          <Col :md="12" :xs="24">
            <FormItem label="目录类型">
              <Select
                v-model:value="form.entryType"
                :options="entryTypeOptions"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="平台主热榜">
              <Switch v-model:checked="form.primaryHotlist" />
            </FormItem>
          </Col>
        </Row>

        <Divider orientation="left">来源与采集</Divider>
        <Row :gutter="16">
          <Col :md="8" :xs="24">
            <FormItem label="来源形式">
              <Select
                v-model:value="form.sourceKind"
                :options="sourceKindOptions"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="采集模式">
              <Select
                v-model:value="form.collectMode"
                :options="collectModeOptions"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="采集策略">
              <Select
                v-model:value="form.collectPolicy"
                :options="collectPolicyOptions"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="Adapter Code" required>
              <Input
                v-model:value="form.adapterCode"
                placeholder="none 或已注册 Code"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="认证模式">
              <Select
                v-model:value="form.authMode"
                :options="authModeOptions"
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="来源地址">
              <Input
                v-model:value="form.sourceUrl"
                :placeholder="
                  editing
                    ? '留空表示保持现有脱敏地址'
                    : 'RSS/JSON/HTML 来源地址'
                "
              />
            </FormItem>
          </Col>
          <Col :md="12" :xs="24">
            <FormItem label="来源主页">
              <Input v-model:value="form.homeUrl" placeholder="https://..." />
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
          <template v-else>
            <Row v-if="configSchema?.fields?.length" :gutter="16">
              <Col
                v-for="field in configSchema.fields"
                :key="field.fieldKey"
                :md="12"
                :xs="24"
              >
                <FormItem
                  :label="field.label"
                  :required="field.required"
                  :help="field.description || undefined"
                >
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
            <Alert
              :description="
                configSchema?.advancedFieldKeys?.length
                  ? `未展开字段会原样保留：${configSchema.advancedFieldKeys.join('、')}`
                  : '所有已知配置均由结构化字段维护，后台不回显任意原始 JSON。'
              "
              :message="`结构化配置 · 已配置 ${configSchema?.configuredFieldCount ?? 0} 个字段`"
              type="info"
            />
          </template>
        </Spin>

        <template v-if="form.entryType !== 'executable_channel'">
          <Divider orientation="left">模板参数</Divider>
          <div class="space-y-3">
            <div class="flex justify-end">
              <Button @click="addTemplateParameter">
                <template #icon><Plus class="size-4" /></template>
                新增参数
              </Button>
            </div>
            <Card
              v-for="(parameter, index) in templateParameters"
              :key="`${parameter.key}-${index}`"
              size="small"
              :title="`参数 ${index + 1}`"
            >
              <template #extra>
                <Button
                  danger
                  type="text"
                  @click="removeTemplateParameter(index)"
                >
                  <template #icon><Trash2 class="size-4" /></template>
                </Button>
              </template>
              <Row :gutter="16">
                <Col :md="12" :xs="24">
                  <FormItem label="参数 Key"
                    ><Input v-model:value="parameter.key"
                  /></FormItem>
                </Col>
                <Col :md="12" :xs="24">
                  <FormItem label="显示名称"
                    ><Input v-model:value="parameter.title"
                  /></FormItem>
                </Col>
                <Col :md="12" :xs="24">
                  <FormItem label="参数类型">
                    <Select
                      v-model:value="parameter.type"
                      :options="[
                        { label: '文本', value: 'string' },
                        { label: '数字', value: 'number' },
                        { label: '布尔', value: 'boolean' },
                      ]"
                    />
                  </FormItem>
                </Col>
                <Col :md="12" :xs="24">
                  <FormItem label="必填参数"
                    ><Switch v-model:checked="parameter.required"
                  /></FormItem>
                </Col>
                <Col :md="12" :xs="24">
                  <FormItem label="输入提示"
                    ><Input v-model:value="parameter.placeholder"
                  /></FormItem>
                </Col>
                <Col :md="12" :xs="24">
                  <FormItem label="填写示例"
                    ><Input v-model:value="parameter.example"
                  /></FormItem>
                </Col>
              </Row>
              <FormItem label="查找说明">
                <Input.TextArea
                  v-model:value="parameter.description"
                  :rows="2"
                />
              </FormItem>
            </Card>
            <TypographyText v-if="!templateParameters.length" type="secondary">
              当前模板没有参数。无需参数时可以保持为空。
            </TypographyText>
          </div>
        </template>

        <Divider orientation="left">运行与治理</Divider>
        <Row :gutter="16">
          <Col :md="8" :xs="24">
            <FormItem label="刷新间隔（秒）">
              <InputNumber
                v-model:value="form.refreshIntervalSeconds"
                class="w-full"
                :min="60"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="优先级">
              <InputNumber
                v-model:value="form.priority"
                class="w-full"
                :min="0"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="热度权重">
              <InputNumber
                v-model:value="form.heatWeight"
                class="w-full"
                :max="10"
                :min="0.1"
                :step="0.1"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="排序权重">
              <InputNumber v-model:value="form.sortWeight" class="w-full" />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="渠道生命周期">
              <Select
                v-model:value="form.lifecycleStatus"
                :options="channelLifecycleOptions"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="合规状态">
              <Select
                v-model:value="form.complianceStatus"
                :options="complianceStatusOptions"
              />
            </FormItem>
          </Col>
          <Col :md="8" :xs="24">
            <FormItem label="需要人工介入"
              ><Switch v-model:checked="form.manualRequired"
            /></FormItem>
          </Col>
          <Col :md="16" :xs="24">
            <FormItem label="人工介入原因码">
              <Input
                v-model:value="form.manualRequiredReason"
                placeholder="例如 missing_token、manual_review"
              />
            </FormItem>
          </Col>
        </Row>
        <Row :gutter="16">
          <Col :md="8" :xs="24"
            ><FormItem label="区域覆盖"
              ><Input v-model:value="form.regionOverride" /></FormItem
          ></Col>
          <Col :md="8" :xs="24"
            ><FormItem label="语言覆盖"
              ><Input v-model:value="form.languageOverride" /></FormItem
          ></Col>
          <Col :md="8" :xs="24"
            ><FormItem label="时区覆盖"
              ><Input v-model:value="form.timezoneOverride" /></FormItem
          ></Col>
        </Row>
        <FormItem v-if="editing" label="变更原因（高风险变更必填）">
          <Input.TextArea v-model:value="form.reason" :rows="3" />
        </FormItem>

        <Space class="flex justify-end">
          <Button @click="emit('update:open', false)">取消</Button>
          <Button html-type="submit" :loading="loading" type="primary">
            {{ editing ? '预览变更影响' : '创建候选渠道' }}
          </Button>
        </Space>
      </div>
    </Form>
  </Drawer>
</template>
