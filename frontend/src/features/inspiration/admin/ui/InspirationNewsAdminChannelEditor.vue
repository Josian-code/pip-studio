<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { Plus, Trash2 } from "lucide-vue-next";
import { AppButton, AppDrawer, AppForm, AppFormItem, AppInput, AppInputNumber, AppSelect, AppSwitch, AppTextarea } from "@/shared/ui";
import { getAdminChannelConfigSchema, type AdminChannel, type AdminChannelConfigSchema, type AdminChannelCreatePayload, type AdminChannelUpdatePayload } from "../api";
import {
  authModeOptions,
  channelLifecycleOptions,
  collectModeOptions,
  collectPolicyOptions,
  complianceStatusOptions,
  entryTypeOptions,
  inspirationTypeOptions,
  sourceKindOptions,
} from "../model";
import InspirationNewsAdminPlatformPicker from "./InspirationNewsAdminPlatformPicker.vue";

const props = withDefaults(
  defineProps<{
    error?: string;
    initialPlatformId?: number | null;
    initialPlatformKey?: string | null;
    initialPlatformName?: string | null;
    loading?: boolean;
    open: boolean;
    channel?: AdminChannel | null;
  }>(),
  { error: "", initialPlatformId: null, initialPlatformKey: null, initialPlatformName: null, loading: false, channel: null },
);

const emit = defineEmits<{
  "update:open": [value: boolean];
  submit: [payload: AdminChannelCreatePayload | AdminChannelUpdatePayload];
}>();

const form = reactive({
  platformId: null as number | null,
  channelKey: "",
  channelName: "",
  channelDescription: "",
  iconSourceUrl: "",
  iconStorageKey: "",
  sourceKind: "rss",
  hotlistEnabled: false,
  subscriptionEnabled: true,
  recommendedInspirationType: "article",
  entryType: "executable_channel",
  primaryHotlist: false,
  regionOverride: "",
  languageOverride: "",
  timezoneOverride: "",
  hotlistCatalogVisible: false,
  subscriptionCatalogVisible: false,
  followable: false,
  collectPolicy: "manual",
  collectMode: "rss",
  adapterCode: "none",
  authMode: "none",
  sourceUrl: "",
  homeUrl: "",
  configSchemaVersion: "inspiration-channel-v1",
  refreshIntervalSeconds: 1800,
  priority: 100,
  lifecycleStatus: "candidate",
  complianceStatus: "review",
  manualRequired: false,
  manualRequiredReason: "none",
  heatWeight: 1,
  sortWeight: 0,
  reason: "",
});
const configSchema = ref<AdminChannelConfigSchema | null>(null);
const configValues = reactive<Record<string, string | number | boolean | null>>({});
const initialConfigValues = ref<Record<string, string | number | boolean | null>>({});
const configLoading = ref(false);
const configError = ref("");
interface TemplateParameterEditorRow {
  key: string;
  title: string;
  type: string;
  required: boolean;
  description: string;
  placeholder: string;
  example: string;
  raw: Record<string, unknown>;
}
const templateParameters = ref<TemplateParameterEditorRow[]>([]);
const templateSchemaBase = ref<Record<string, unknown>>({ type: "object", properties: {}, required: [] });
const initialTemplateSchemaJson = ref("{}");
let configRequestId = 0;

const editing = computed(() => Boolean(props.channel));
const title = computed(() => (editing.value ? `编辑渠道 · ${props.channel?.channelName || ""}` : "新增系统渠道"));

function reset() {
  const channel = props.channel;
  form.platformId = channel?.platformId ?? props.initialPlatformId ?? null;
  form.channelKey = channel?.channelKey || "";
  form.channelName = channel?.channelName || "";
  form.channelDescription = channel?.channelDescription || "";
  form.iconSourceUrl = "";
  form.iconStorageKey = "";
  form.sourceKind = channel?.sourceKind || "rss";
  form.hotlistEnabled = Boolean(channel?.hotlistEnabled);
  form.subscriptionEnabled = Boolean(channel?.subscriptionEnabled);
  form.recommendedInspirationType = channel?.recommendedInspirationType || "article";
  form.entryType = channel?.entryType || "executable_channel";
  form.primaryHotlist = Boolean(channel?.primaryHotlist);
  form.regionOverride = channel?.regionOverride || "";
  form.languageOverride = channel?.languageOverride || "";
  form.timezoneOverride = channel?.timezoneOverride || "";
  form.hotlistCatalogVisible = Boolean(channel?.hotlistCatalogVisible);
  form.subscriptionCatalogVisible = Boolean(channel?.subscriptionCatalogVisible);
  form.followable = Boolean(channel?.followable);
  form.collectPolicy = channel?.collectPolicy || "manual";
  form.collectMode = channel?.collectMode || "rss";
  form.adapterCode = channel?.adapterCode || "none";
  form.authMode = channel?.authMode || "none";
  form.sourceUrl = "";
  form.homeUrl = channel?.homeUrl || "";
  form.configSchemaVersion = channel?.configSchemaVersion || "inspiration-channel-v1";
  form.refreshIntervalSeconds = Number(channel?.refreshIntervalSeconds ?? 1800);
  form.priority = Number(channel?.priority ?? 100);
  form.lifecycleStatus = channel?.lifecycleStatus || "candidate";
  form.complianceStatus = channel?.complianceStatus || "review";
  form.manualRequired = Boolean(channel?.manualRequired);
  form.manualRequiredReason = channel?.manualRequiredReason || "none";
  form.heatWeight = Number(channel?.heatWeight ?? 1);
  form.sortWeight = Number(channel?.sortWeight ?? 0);
  form.reason = "";
}

watch(() => [props.open, props.channel, props.initialPlatformId, props.initialPlatformKey, props.initialPlatformName], reset, { immediate: true });

function normalizedConfigValue(value: unknown, inputType: string) {
  if (value === undefined || value === null || value === "") return null;
  if (inputType === "number") {
    const number = Number(value);
    return Number.isFinite(number) ? number : null;
  }
  if (inputType === "boolean") {
    if (value === true || value === "true") return true;
    if (value === false || value === "false") return false;
    return null;
  }
  return String(value).trim() || null;
}

function configObject(onlyChanged: boolean) {
  const result: Record<string, string | number | boolean | null> = {};
  for (const field of configSchema.value?.fields || []) {
    const current = normalizedConfigValue(configValues[field.fieldKey], field.inputType);
    const initial = normalizedConfigValue(initialConfigValues.value[field.fieldKey], field.inputType);
    if (onlyChanged && JSON.stringify(current) === JSON.stringify(initial)) continue;
    if (!onlyChanged && current === null) continue;
    result[field.fieldKey] = current;
  }
  return result;
}

function configSelectOptions(field: { inputType: string; options?: string[] }) {
  if (field.inputType === "boolean") {
    return [
      ...(editing.value ? [{ label: "保持现状", value: "" }] : []),
      { label: "启用", value: "true" },
      { label: "关闭", value: "false" },
    ];
  }
  return (field.options || []).map((value) => ({ label: value, value }));
}

function numberConfigValue(key: string) {
  const value = configValues[key];
  return typeof value === "number" ? value : value === "" || value == null ? null : Number(value);
}

function selectConfigValue(key: string) {
  const value = configValues[key];
  return typeof value === "boolean" ? String(value) : typeof value === "string" || typeof value === "number" ? value : "";
}

function textConfigValue(key: string) {
  const value = configValues[key];
  return value == null ? "" : String(value);
}

function hydrateTemplateSchema(value: Record<string, unknown> | undefined) {
  const base = value && typeof value === "object" ? structuredClone(value) : { type: "object", properties: {}, required: [] };
  const properties = base["properties"] && typeof base["properties"] === "object" && !Array.isArray(base["properties"])
    ? base["properties"] as Record<string, Record<string, unknown>>
    : {};
  const required = new Set(Array.isArray(base["required"]) ? base["required"].map(String) : []);
  templateSchemaBase.value = base;
  templateParameters.value = Object.entries(properties).map(([key, definition]) => ({
    key,
    title: String(definition["title"] || key),
    type: String(definition["type"] || "string"),
    required: required.has(key),
    description: String(definition["description"] || ""),
    placeholder: String(definition["placeholder"] || ""),
    example: definition["example"] == null ? "" : String(definition["example"]),
    raw: structuredClone(definition),
  }));
  initialTemplateSchemaJson.value = JSON.stringify(buildTemplateSchema());
}

function buildTemplateSchema() {
  const schema = structuredClone(templateSchemaBase.value || {}) as Record<string, unknown>;
  const properties: Record<string, unknown> = {};
  const required: string[] = [];
  for (const parameter of templateParameters.value) {
    const key = parameter.key.trim();
    if (!key) continue;
    properties[key] = {
      ...parameter.raw,
      type: parameter.type || "string",
      title: parameter.title.trim() || key,
      description: parameter.description.trim(),
      placeholder: parameter.placeholder.trim(),
      ...(parameter.example.trim() ? { example: parameter.example.trim() } : {}),
    };
    if (parameter.required) required.push(key);
  }
  schema["type"] = "object";
  schema["properties"] = properties;
  schema["required"] = required;
  return schema;
}

function addTemplateParameter() {
  templateParameters.value.push({ key: "", title: "", type: "string", required: false, description: "", placeholder: "", example: "", raw: {} });
}

function removeTemplateParameter(index: number) {
  templateParameters.value.splice(index, 1);
}

async function loadConfigSchema() {
  if (!props.open) return;
  const currentRequest = ++configRequestId;
  configLoading.value = true;
  configError.value = "";
  try {
    const result = await getAdminChannelConfigSchema({
      ...(props.channel?.channelId ? { channelId: props.channel.channelId } : {}),
      sourceKind: form.sourceKind,
      collectMode: form.collectMode,
      entryType: form.entryType,
    });
    if (currentRequest !== configRequestId) return;
    configSchema.value = result;
    Object.keys(configValues).forEach((key) => delete configValues[key]);
    const initial: Record<string, string | number | boolean | null> = {};
    for (const field of result.fields || []) {
      const value = field.inputType === "boolean" && field.value != null ? String(field.value) : (field.value ?? "");
      configValues[field.fieldKey] = value;
      initial[field.fieldKey] = value;
    }
    initialConfigValues.value = initial;
    form.configSchemaVersion = result.schemaVersion || form.configSchemaVersion;
    hydrateTemplateSchema(result.templateSchema);
  } catch (reason) {
    if (currentRequest === configRequestId) {
      configError.value = reason instanceof Error ? reason.message : "结构化采集配置加载失败";
    }
  } finally {
    if (currentRequest === configRequestId) configLoading.value = false;
  }
}

watch(
  () => [props.open, props.channel?.channelId, form.sourceKind, form.collectMode, form.entryType],
  loadConfigSchema,
  { immediate: true },
);

function commonPayload() {
  return {
    platformId: Number(form.platformId),
    channelName: form.channelName.trim(),
    channelDescription: form.channelDescription.trim(),
    sourceKind: form.sourceKind,
    hotlistEnabled: form.hotlistEnabled,
    subscriptionEnabled: form.subscriptionEnabled,
    recommendedInspirationType: form.recommendedInspirationType,
    entryType: form.entryType,
    primaryHotlist: form.primaryHotlist,
    regionOverride: form.regionOverride.trim(),
    languageOverride: form.languageOverride.trim(),
    timezoneOverride: form.timezoneOverride.trim(),
    collectPolicy: form.collectPolicy,
    collectMode: form.collectMode,
    adapterCode: form.adapterCode.trim(),
    authMode: form.authMode,
    homeUrl: form.homeUrl.trim(),
    configSchemaVersion: form.configSchemaVersion.trim(),
    refreshIntervalSeconds: Number(form.refreshIntervalSeconds),
    priority: Number(form.priority),
    heatWeight: Number(form.heatWeight),
    sortWeight: Number(form.sortWeight),
  };
}

function payload() {
  const templateSchema = buildTemplateSchema();
  const templateSchemaJson = JSON.stringify(templateSchema);
  if (!props.channel) {
    return {
      ...commonPayload(),
      channelKey: form.channelKey.trim(),
      iconSourceUrl: form.iconSourceUrl.trim(),
      iconStorageKey: form.iconStorageKey.trim(),
      sourceUrl: form.sourceUrl.trim(),
      templateSchemaJson: form.entryType === "executable_channel" ? "{}" : templateSchemaJson,
      configJson: JSON.stringify(configObject(false)),
      credentialProfileKey: "none",
    } satisfies AdminChannelCreatePayload;
  }
  const common = commonPayload();
  const configPatch = configObject(true);
  return {
    ...common,
    channelId: props.channel.channelId,
    version: Number(props.channel.version || 0),
    hotlistCatalogVisible: form.hotlistCatalogVisible,
    subscriptionCatalogVisible: form.subscriptionCatalogVisible,
    followable: form.followable,
    lifecycleStatus: form.lifecycleStatus,
    complianceStatus: form.complianceStatus,
    manualRequired: form.manualRequired,
    manualRequiredReason: form.manualRequiredReason.trim(),
    reason: form.reason.trim(),
    ...(form.iconSourceUrl.trim() ? { iconSourceUrl: form.iconSourceUrl.trim() } : {}),
    ...(form.iconStorageKey.trim() ? { iconStorageKey: form.iconStorageKey.trim() } : {}),
    ...(form.sourceUrl.trim() ? { sourceUrl: form.sourceUrl.trim() } : {}),
    ...(form.entryType !== "executable_channel" && templateSchemaJson !== initialTemplateSchemaJson.value ? { templateSchemaJson } : {}),
    ...(Object.keys(configPatch).length ? { configPatchJson: JSON.stringify(configPatch) } : {}),
  } satisfies AdminChannelUpdatePayload;
}

function handleSubmit() {
  if (!form.platformId || !form.channelName.trim() || (!editing.value && !form.channelKey.trim()) || !form.adapterCode.trim()) return;
  emit("submit", payload());
}
</script>

<template>
  <AppDrawer :open="open" :title="title" :width="720" @update:open="emit('update:open', $event)">
    <div class="grid gap-4">
      <div v-if="error" class="rounded-studioSm border border-red-200 bg-red-50 px-4 py-3 text-sm leading-5 text-studio-red">{{ error }}</div>
      <div class="rounded-studioSm border border-studio-line bg-studio-muted px-4 py-3 text-xs leading-5 text-studio-secondary">
        渠道是采集、热榜、订阅和状态治理的核心对象。来源形式、采集模式、目录类型和业务能力必须分别填写。
      </div>

      <AppForm class="grid gap-5" @finish="handleSubmit">
        <section class="grid gap-4">
          <h3 class="editor-section-title">基础身份</h3>
          <div class="grid gap-4 sm:grid-cols-2">
            <AppFormItem label="所属平台">
              <InspirationNewsAdminPlatformPicker
                v-model="form.platformId"
                :initial-platform-key="props.channel?.platformKey || initialPlatformKey"
                :initial-platform-name="props.channel?.platformName || initialPlatformName"
                placeholder="搜索平台名称或 Platform Key"
              />
            </AppFormItem>
            <AppFormItem label="Channel Key">
              <AppInput v-model:value="form.channelKey" :disabled="editing" placeholder="例如 bilibili.hot" />
            </AppFormItem>
            <AppFormItem label="渠道名称">
              <AppInput v-model:value="form.channelName" placeholder="用户看到的渠道名称" />
            </AppFormItem>
            <AppFormItem label="推荐灵感类型">
              <AppSelect v-model:value="form.recommendedInspirationType" :options="inspirationTypeOptions" />
            </AppFormItem>
            <AppFormItem label="图标来源地址">
              <AppInput v-model:value="form.iconSourceUrl" :placeholder="editing ? '留空表示保持现有图标来源' : 'https://...'" />
            </AppFormItem>
            <AppFormItem label="图标本地存储 Key">
              <AppInput v-model:value="form.iconStorageKey" :placeholder="editing ? '留空表示保持现有本地图标' : '可选，本地资源 Key'" />
            </AppFormItem>
          </div>
          <AppFormItem label="渠道描述"><AppTextarea v-model:value="form.channelDescription" :rows="3" /></AppFormItem>
        </section>

        <section class="grid gap-4">
          <h3 class="editor-section-title">能力与目录</h3>
          <div class="grid gap-3 sm:grid-cols-2">
            <div class="editor-switch-row"><div><strong>热榜能力</strong><small>参与热榜采集和全网归一化</small></div><AppSwitch v-model:checked="form.hotlistEnabled" /></div>
            <div class="editor-switch-row"><div><strong>订阅能力</strong><small>进入订阅发现和用户订阅</small></div><AppSwitch v-model:checked="form.subscriptionEnabled" /></div>
            <div class="editor-switch-row"><div><strong>主热榜</strong><small>同一平台只能有一个主热榜</small></div><AppSwitch v-model:checked="form.primaryHotlist" /></div>
            <div class="editor-switch-row"><div><strong>允许关注</strong><small>只影响用户是否可创建新订阅</small></div><AppSwitch v-model:checked="form.followable" /></div>
            <div class="editor-switch-row"><div><strong>热榜目录可见</strong><small>不等同于热榜能力</small></div><AppSwitch v-model:checked="form.hotlistCatalogVisible" /></div>
            <div class="editor-switch-row"><div><strong>订阅目录可见</strong><small>不等同于订阅能力</small></div><AppSwitch v-model:checked="form.subscriptionCatalogVisible" /></div>
          </div>
          <div class="grid gap-4 sm:grid-cols-2">
            <AppFormItem label="入口类型"><AppSelect v-model:value="form.entryType" :options="entryTypeOptions" /></AppFormItem>
            <AppFormItem label="来源形式"><AppSelect v-model:value="form.sourceKind" :options="sourceKindOptions" /></AppFormItem>
            <AppFormItem label="采集模式"><AppSelect v-model:value="form.collectMode" :options="collectModeOptions" /></AppFormItem>
            <AppFormItem label="采集策略"><AppSelect v-model:value="form.collectPolicy" :options="collectPolicyOptions" /></AppFormItem>
          </div>
        </section>

        <section class="grid gap-4">
          <h3 class="editor-section-title">来源与配置</h3>
          <div class="grid gap-4 sm:grid-cols-2">
            <AppFormItem label="Adapter Code"><AppInput v-model:value="form.adapterCode" placeholder="无 Adapter 填 none" /></AppFormItem>
            <AppFormItem label="认证模式"><AppSelect v-model:value="form.authMode" :options="authModeOptions" :disabled="true" /><small class="editor-field-help">本期不在渠道页面创建或显示密钥；已有认证渠道只展示脱敏状态。</small></AppFormItem>
            <AppFormItem label="来源地址"><AppInput v-model:value="form.sourceUrl" :placeholder="editing ? '留空表示保持现有脱敏地址' : 'RSS/JSON/HTML 来源地址'" /></AppFormItem>
            <AppFormItem label="平台官网"><AppInput v-model:value="form.homeUrl" placeholder="https://..." /></AppFormItem>
            <AppFormItem label="来源配置状态"><AppInput :value="configSchema?.sourceUrlConfigured ? '已配置，地址已脱敏' : '未配置'" disabled /></AppFormItem>
            <AppFormItem label="凭据状态"><AppInput :value="configSchema?.credentialStatus || 'not_required'" disabled /></AppFormItem>
            <AppFormItem label="配置 Schema 版本"><AppInput v-model:value="form.configSchemaVersion" disabled /></AppFormItem>
          </div>
          <div v-if="configError" class="editor-config-error">{{ configError }}</div>
          <div v-else-if="configLoading" class="editor-config-state">正在加载结构化采集配置…</div>
          <div v-else-if="configSchema?.fields?.length" class="editor-config-grid">
            <AppFormItem v-for="field in configSchema.fields" :key="field.fieldKey" :label="`${field.label}${field.required ? ' *' : ''}`">
              <AppInputNumber v-if="field.inputType === 'number'" :value="numberConfigValue(field.fieldKey)" :min="0" :precision="0" @update:value="configValues[field.fieldKey] = $event" />
              <AppSelect v-else-if="field.inputType === 'boolean' || field.inputType === 'select'" :value="selectConfigValue(field.fieldKey)" :options="configSelectOptions(field)" :placeholder="field.placeholder || '请选择'" @update:value="configValues[field.fieldKey] = $event == null ? '' : String($event)" />
              <AppInput v-else :value="textConfigValue(field.fieldKey)" :placeholder="editing && field.value == null ? '留空表示保持现有配置' : field.placeholder || ''" @update:value="configValues[field.fieldKey] = String($event ?? '')" />
              <small v-if="field.description" class="editor-field-help">{{ field.description }}</small>
            </AppFormItem>
          </div>
          <div class="editor-config-summary">
            <strong>高级配置摘要</strong>
            <span>已配置 {{ configSchema?.configuredFieldCount ?? 0 }} 个字段</span>
            <small v-if="configSchema?.advancedFieldKeys?.length">受控表单未展开但会原样保留：{{ configSchema.advancedFieldKeys.join("、") }}</small>
            <small v-else>所有已知配置均由结构化字段维护，后台不回显任意原始 JSON。</small>
          </div>
          <div v-if="form.entryType !== 'executable_channel'" class="editor-template-section">
            <div class="editor-template-heading">
              <div><strong>模板参数</strong><small>参数 Schema 由表单生成，不直接编辑 JSON。</small></div>
              <AppButton size="small" :icon="Plus" @click="addTemplateParameter">新增参数</AppButton>
            </div>
            <div v-for="(parameter, index) in templateParameters" :key="`${parameter.key}-${index}`" class="editor-template-row">
              <div class="editor-template-row-head">
                <strong>参数 {{ index + 1 }}</strong>
                <AppButton type="text" size="small" :icon="Trash2" title="删除参数" @click="removeTemplateParameter(index)" />
              </div>
              <div class="editor-template-grid">
                <AppFormItem label="参数 Key"><AppInput v-model:value="parameter.key" placeholder="例如 uid" /></AppFormItem>
                <AppFormItem label="显示名称"><AppInput v-model:value="parameter.title" placeholder="例如 用户 ID" /></AppFormItem>
                <AppFormItem label="参数类型"><AppSelect v-model:value="parameter.type" :options="[{ label: '文本', value: 'string' }, { label: '数字', value: 'number' }, { label: '布尔', value: 'boolean' }]" /></AppFormItem>
                <div class="editor-switch-row compact"><div><strong>必填参数</strong><small>实例化时必须填写</small></div><AppSwitch v-model:checked="parameter.required" /></div>
                <AppFormItem label="输入提示"><AppInput v-model:value="parameter.placeholder" placeholder="例如：填写主页地址中的 UID" /></AppFormItem>
                <AppFormItem label="填写示例"><AppInput v-model:value="parameter.example" placeholder="例如：12345678" /></AppFormItem>
              </div>
              <AppFormItem label="查找说明"><AppTextarea v-model:value="parameter.description" :rows="2" placeholder="告诉用户去哪里找到这个参数" /></AppFormItem>
            </div>
            <div v-if="!templateParameters.length" class="editor-config-state">当前模板没有参数。无需参数时可以保持为空。</div>
          </div>
        </section>

        <section class="grid gap-4">
          <h3 class="editor-section-title">运行与治理</h3>
          <div class="grid gap-4 sm:grid-cols-2">
            <AppFormItem label="刷新间隔（秒）"><AppInputNumber v-model:value="form.refreshIntervalSeconds" :min="60" :precision="0" /></AppFormItem>
            <AppFormItem label="优先级"><AppInputNumber v-model:value="form.priority" :min="0" :precision="0" /></AppFormItem>
            <AppFormItem label="热度权重"><AppInputNumber v-model:value="form.heatWeight" :min="0.1" :max="10" :step="0.1" :precision="4" /></AppFormItem>
            <AppFormItem label="排序权重"><AppInputNumber v-model:value="form.sortWeight" :min="-999999" :precision="0" /></AppFormItem>
            <AppFormItem label="渠道生命周期"><AppSelect v-model:value="form.lifecycleStatus" :options="channelLifecycleOptions" /></AppFormItem>
            <AppFormItem label="合规状态"><AppSelect v-model:value="form.complianceStatus" :options="complianceStatusOptions" /></AppFormItem>
          </div>
          <div class="editor-switch-row"><div><strong>需要人工介入</strong><small>启用后必须填写稳定的人工原因码</small></div><AppSwitch v-model:checked="form.manualRequired" /></div>
          <AppFormItem label="人工介入原因码"><AppInput v-model:value="form.manualRequiredReason" placeholder="例如 missing_token、manual_review" /></AppFormItem>
          <AppFormItem v-if="editing" label="变更原因（高风险变更必填）"><AppTextarea v-model:value="form.reason" :rows="3" placeholder="说明来源、能力或状态变更原因" /></AppFormItem>
        </section>

        <AppButton html-type="submit" type="primary" block :loading="loading">
          {{ editing ? "预览变更影响" : "创建候选渠道" }}
        </AppButton>
      </AppForm>
    </div>
  </AppDrawer>
</template>

<style scoped>
.editor-section-title { margin: 0; color: var(--studio-ui-text, #1d1d1f); font-size: 14px; font-weight: 700; line-height: 20px; }
.editor-switch-row { display: flex; min-height: 64px; align-items: center; justify-content: space-between; gap: 16px; padding: 12px 14px; border: 1px solid var(--studio-ui-line, #e5e7eb); border-radius: 8px; background: #fafbfc; }
.editor-switch-row > div { display: grid; gap: 3px; }
.editor-switch-row strong { color: var(--studio-ui-text, #1d1d1f); font-size: 13px; font-weight: 600; }
.editor-switch-row small { color: var(--studio-ui-text-secondary, #6b7280); font-size: 12px; line-height: 17px; }
.editor-field-help { display: block; margin-top: 5px; color: #858a94; font-size: 12px; line-height: 17px; }
.editor-config-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.editor-config-state, .editor-config-error, .editor-config-summary { padding: 12px 14px; border: 1px solid #e5e7eb; border-radius: 8px; background: #fafbfc; color: #6b7280; font-size: 12px; line-height: 18px; }
.editor-config-error { border-color: #fecaca; background: #fef2f2; color: #b91c1c; }
.editor-config-summary { display: grid; gap: 3px; }
.editor-config-summary strong { color: #343840; font-size: 13px; }
.editor-config-summary small { color: #858a94; }
.editor-template-section { display: grid; gap: 12px; }
.editor-template-heading, .editor-template-row-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.editor-template-heading > div { display: grid; gap: 3px; }
.editor-template-heading strong, .editor-template-row-head strong { color: #343840; font-size: 13px; }
.editor-template-heading small { color: #858a94; font-size: 12px; }
.editor-template-row { display: grid; gap: 12px; padding: 14px; border: 1px solid #e5e7eb; border-radius: 8px; background: #fafbfc; }
.editor-template-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px 16px; }
.editor-switch-row.compact { min-height: 56px; }
@media (max-width: 640px) { .editor-config-grid { grid-template-columns: 1fr; } }
</style>
