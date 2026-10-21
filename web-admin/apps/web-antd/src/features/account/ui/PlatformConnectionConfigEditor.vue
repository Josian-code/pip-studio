<script setup lang="ts">
import type {
  PlatformConnectionConfig,
  PlatformConnectionField,
  PlatformConnectionMethod,
  AccountConnectionStrategy,
} from '../api/social-platform.api';

import { Alert, Button, Checkbox, Drawer, Dropdown, Input, InputNumber, Menu, Modal, Select, TabPane, Tabs, Tag, Tooltip } from 'ant-design-vue';
import { CircleHelp, Eye, Plus, Trash2 } from 'lucide-vue-next';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import PlatformConnectionFormPreview from './PlatformConnectionFormPreview.vue';
import { listAccountConnectionStrategies } from '../api/social-platform.api';

import {
  PLATFORM_CONNECTION_FIELD_OPTIONS,
  PLATFORM_CONNECTION_LIMITS,
  PLATFORM_CONNECTION_METHOD_OPTIONS,
  PLATFORM_CONNECTION_TEXT_LENGTH,
} from '../config/platform-connection.constant';
import {
  copyPlatformConnectionConfig,
  createPlatformConnectionMethod,
  upgradePlatformConnectionConfig,
} from '../lib/platform-connection-config';

interface FieldDraft extends PlatformConnectionField {
  editorId: string;
  options: { editorId: string; value: string; label: string }[];
}
interface MethodDraft extends Omit<PlatformConnectionMethod, 'fields'> {
  editorId: string;
  fields: FieldDraft[];
  guideSteps: string;
  guideUrl: string;
}

const props = withDefaults(
  defineProps<{ value?: PlatformConnectionConfig; disabled?: boolean; platformKey?: string }>(),
  { disabled: false, platformKey: '' },
);
const emit = defineEmits<{ 'update:value': [value: PlatformConnectionConfig] }>();
const methods = ref<MethodDraft[]>([]);
const activeMethodId = ref('');
const previewOpen = ref(false);
const activeMethod = computed(() => methods.value.find((method) => method.editorId === activeMethodId.value));
watch(() => methods.value.map((method) => method.editorId), (ids) => {
  if (!ids.includes(activeMethodId.value)) activeMethodId.value = ids[0] || '';
}, { immediate: true, flush: 'sync' });
const schemaVersion = ref<1 | 2>(1);
const activeSettings = computed(() => activeMethod.value && (schemaVersion.value === 2
  ? activeMethod.value
  : upgradePlatformConnectionConfig({ schemaVersion: 1, methods: [activeMethod.value] }).methods[0]!));
let deleteConfirmation: ReturnType<typeof Modal.confirm> | undefined;
const strategies = ref<AccountConnectionStrategy[]>([]);
const strategiesLoading = ref(false);
const strategiesError = ref('');
const availableStrategies = computed(() => strategies.value.filter((item) =>
  !props.platformKey || item.platformKeys.includes(props.platformKey)));
let strategiesController: AbortController | undefined;
let disposed = false;
const authOptions = [
  { value: 'apiKey', label: 'API Key / Token' }, { value: 'appCredentials', label: '应用凭据' },
  { value: 'oauth1', label: 'OAuth 1' }, { value: 'oauth2', label: 'OAuth 2' },
  { value: 'browserSession', label: '浏览器会话' }, { value: 'none', label: '仅建档，无授权协议' },
];
const interactionOptions = [
  { value: 'form', label: '填写参数' }, { value: 'redirect', label: '跳转授权' },
  { value: 'qrcode', label: '扫码' }, { value: 'interactiveLogin', label: '交互登录' },
  { value: 'none', label: '无需登录交互' },
];
const executionOptions = [
  { value: 'serverApi', label: '服务端 API' }, { value: 'localWorker', label: '本地 Worker' },
  { value: 'appHandoff', label: 'App 接力' }, { value: 'relay', label: '受控中继' },
];
const ownerOptions = [
  { value: 'account', label: '用户账号维护' },
  { value: 'systemApplication', label: '后台系统应用维护' },
];

async function loadStrategies() {
  strategiesController?.abort();
  const controller = new AbortController();
  strategiesController = controller;
  strategiesLoading.value = true;
  strategiesError.value = '';
  try {
    const result = await listAccountConnectionStrategies(controller.signal);
    if (!disposed && strategiesController === controller) strategies.value = result;
  } catch (error) {
    if (!disposed && strategiesController === controller && !controller.signal.aborted)
      strategiesError.value = error instanceof Error ? error.message : '已部署策略目录读取失败。';
  } finally {
    if (!disposed && strategiesController === controller) strategiesLoading.value = false;
  }
}
function strategyOptions(method: MethodDraft) {
  const options: { label: string; value: string; disabled?: boolean }[] =
    availableStrategies.value.map((item) => ({ value: item.key, label: item.displayName }));
  if (method.strategyKey && !options.some((item) => item.value === method.strategyKey))
    options.push({ value: method.strategyKey, label: `${method.strategyKey}（当前引用，未安装）`, disabled: true });
  return options;
}
function strategyInstalled(method: MethodDraft) {
  return availableStrategies.value.some((item) => item.key === method.strategyKey);
}
function friendlyMethodName(method: PlatformConnectionMethod) {
  if (method.displayName
      && !/对接参数|待接入|本地登录连接|应用凭据/.test(method.displayName)) return method.displayName;
  return {
    appCredentials: '填写 AppID / Secret', token: '填写 Token / API Key', oauth: '前往平台授权',
    qrcode: '扫码登录', localSession: '浏览器登录', none: '暂不连接',
  }[method.type];
}
function changeExecutionModes(method: MethodDraft, values: unknown[]) {
  if (props.disabled) return;
  upgradeDefinition();
  method.executionModes = values.filter((value) => executionOptions.some((option) => option.value === value)) as NonNullable<PlatformConnectionMethod['executionModes']>;
  commit();
}
function changeProtocol(method: MethodDraft, value: unknown) {
  if (props.disabled) return;
  upgradeDefinition();
  method.authProtocol = typeof value === 'string' && authOptions.some((option) => option.value === value)
    ? value as NonNullable<PlatformConnectionMethod['authProtocol']> : undefined;
  commit();
}
function changeInteraction(method: MethodDraft, value: unknown) {
  if (props.disabled) return;
  upgradeDefinition();
  method.interaction = typeof value === 'string' && interactionOptions.some((option) => option.value === value)
    ? value as NonNullable<PlatformConnectionMethod['interaction']> : undefined;
  commit();
}
function changeOwner(field: FieldDraft, value: unknown) {
  if (props.disabled) return;
  upgradeDefinition();
  field.valueOwner = value === 'account' || value === 'systemApplication' ? value : undefined;
  commit();
}
function upgradeDefinition() {
  if (schemaVersion.value === 2) return;
  const upgraded = upgradePlatformConnectionConfig(serialize());
  schemaVersion.value = 2;
  // 保留编辑对象，修改对接规则时不重建标签、参数和输入焦点。
  methods.value.forEach((method, index) => {
    const settings = upgraded.methods[index]!;
    method.authProtocol = settings.authProtocol;
    method.interaction = settings.interaction;
    method.executionModes = settings.executionModes;
    method.fields.forEach((field) => { field.valueOwner = 'account'; });
  });
}
onMounted(() => void loadStrategies());
onBeforeUnmount(() => {
  disposed = true;
  strategiesController?.abort();
  deleteConfirmation?.destroy();
});

function fieldDraft(field: PlatformConnectionField): FieldDraft {
  return {
    ...field,
    editorId: crypto.randomUUID(),
    options: (field.options || []).map((option) => ({
      ...option,
      editorId: crypto.randomUUID(),
    })),
  };
}
function methodDraft(method: PlatformConnectionMethod): MethodDraft {
  return {
    ...method,
    editorId: crypto.randomUUID(),
    fields: method.fields.map(fieldDraft),
    guideSteps: method.guide?.steps.join('\n') || '',
    guideUrl: method.guide?.helpUrl || '',
  };
}
function serialize(): PlatformConnectionConfig {
  return copyPlatformConnectionConfig({ schemaVersion: schemaVersion.value, methods: methods.value.map((method) => ({
    ...method, guide: method.guide || method.guideSteps.trim() || method.guideUrl.trim() ? {
      steps: method.guideSteps.split('\n').map((step) => step.trim()).filter(Boolean),
      helpUrl: method.guideUrl.trim() || null,
    } : undefined,
  })) });
}
function commit() {
  if (!props.disabled) emit('update:value', serialize());
}
watch(
  () => props.value,
  (value) => {
    const next = copyPlatformConnectionConfig(value);
    // 编辑标识不作为 DOM key；自身更新保留临时行身份与输入焦点。
    if (JSON.stringify(next) !== JSON.stringify(serialize())) {
      schemaVersion.value = next.schemaVersion;
      methods.value = next.methods.map(methodDraft);
    }
  },
  { immediate: true },
);

function addMethod(key: string | number) {
  const type = PLATFORM_CONNECTION_METHOD_OPTIONS.find((option) => option.value === key)?.value;
  if (!type || props.disabled || methods.value.length >= PLATFORM_CONNECTION_LIMITS.methods) return;
  const created = createPlatformConnectionMethod(type);
  const method = schemaVersion.value === 2
    ? upgradePlatformConnectionConfig({ schemaVersion: 1, methods: [created] }).methods[0]!
    : created;
  const usedKeys = new Set(methods.value.map((item) => item.key));
  let suffix = 1;
  while (usedKeys.has(method.key)) method.key = `${type}_${suffix++}`;
  const draft = methodDraft(method);
  methods.value.push(draft);
  activeMethodId.value = draft.editorId;
  commit();
}
function removeMethod(key: string | number | MouseEvent | KeyboardEvent, action: 'add' | 'remove') {
  if (props.disabled || action !== 'remove') return;
  const method = methods.value.find((item) => item.editorId === key);
  if (!method) return;
  deleteConfirmation?.destroy();
  deleteConfirmation = Modal.confirm({
    title: `删除接入方式“${friendlyMethodName(method)}”？`,
    content: '将移除此方式的参数定义和操作指引，保存对接配置后生效。已有账号及其凭据不会被删除。',
    okText: '删除',
    cancelText: '取消',
    okButtonProps: { danger: true },
    onOk: () => {
      if (props.disabled || disposed || !methods.value.includes(method)) return;
      methods.value = methods.value.filter((item) => item.editorId !== key);
      commit();
    },
  });
}
function addField(method: MethodDraft) {
  if (props.disabled || method.fields.length >= PLATFORM_CONNECTION_LIMITS.fields) return;
  const usedKeys = new Set(method.fields.map((field) => field.key));
  let suffix = 1;
  while (usedKeys.has(`field${suffix}`)) suffix++;
  method.fields.push(fieldDraft({
    key: `field${suffix}`,
    label: '',
    inputType: 'text',
    required: true,
    secret: false,
    maxLength: PLATFORM_CONNECTION_TEXT_LENGTH,
    ...(schemaVersion.value === 2 ? { valueOwner: 'account' as const } : {}),
  }));
  commit();
}
function removeField(method: MethodDraft, field: FieldDraft) {
  if (props.disabled) return;
  method.fields = method.fields.filter((item) => item.editorId !== field.editorId);
  commit();
}
function changeFieldType(field: FieldDraft) {
  field.secret = field.inputType === 'password';
  field.maxLength = field.secret
    ? PLATFORM_CONNECTION_LIMITS.fieldValue
    : PLATFORM_CONNECTION_TEXT_LENGTH;
  field.options = field.inputType === 'select'
    ? [{ editorId: crypto.randomUUID(), label: '', value: '' }]
    : [];
  commit();
}
function addOption(field: FieldDraft) {
  if (props.disabled || field.options.length >= PLATFORM_CONNECTION_LIMITS.options) return;
  field.options.push({ editorId: crypto.randomUUID(), label: '', value: '' });
  commit();
}
function removeOption(field: FieldDraft, editorId: string) {
  if (props.disabled) return;
  field.options = field.options.filter((item) => item.editorId !== editorId);
  commit();
}
</script>

<template>
  <section class="max-w-screen-xl space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h3 class="m-0 flex items-center gap-2 text-base font-semibold">接入方式
        <Tooltip title="一个平台可配置多种接入方式，同类方式也可分别命名和维护。每种方式有独立的规则、参数和指引，用户添加账号时选择其中一种。">
          <button type="button" aria-label="接入方式说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button>
        </Tooltip>
      </h3>
      <Dropdown v-if="!disabled" :disabled="methods.length >= PLATFORM_CONNECTION_LIMITS.methods" :trigger="['click']">
        <Button :disabled="methods.length >= PLATFORM_CONNECTION_LIMITS.methods">
          <template #icon><Plus :size="14" /></template>添加接入方式
        </Button>
        <template #overlay>
          <Menu @click="({ key }) => addMethod(key)">
            <Menu.Item v-for="option in PLATFORM_CONNECTION_METHOD_OPTIONS" :key="option.value">{{ option.label }}</Menu.Item>
          </Menu>
        </template>
      </Dropdown>
    </div>
    <p v-if="!methods.length" class="py-6 text-sm text-muted-foreground">尚未设置对接方式，请先添加。</p>
    <Tabs v-if="methods.length" v-model:active-key="activeMethodId" size="small" type="editable-card" hide-add :locale="{ removeAriaLabel: '删除接入方式' }" @edit="removeMethod">
      <TabPane v-for="(method, index) in methods" :key="method.editorId" :closable="!disabled">
        <template #tab><span class="inline-block max-w-48 truncate align-middle" :title="method.displayName">{{ friendlyMethodName(method) || `方式 ${index + 1}` }}</span></template>
        <template #closeIcon><Trash2 :size="14" :aria-label="`删除接入方式 ${friendlyMethodName(method)}`" /></template>
      </TabPane>
    </Tabs>
    <div v-if="activeMethod && activeSettings" :key="activeMethod.editorId" class="space-y-6">
      <section aria-label="对接规则" class="grid items-start gap-4 md:grid-cols-[128px_minmax(0,1fr)] md:gap-6">
        <h4 class="m-0 flex items-center gap-2 text-sm font-semibold">1. 对接规则
          <Tooltip title="定义这一种方式如何连接目标平台。连接器负责实际授权或检查，协议和运行环境需与连接器实现一致。">
            <button type="button" aria-label="对接规则说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button>
          </Tooltip>
        </h4>
        <div class="min-w-0 space-y-4">
          <div class="grid items-start gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <label class="grid min-w-0 gap-1.5 text-sm">方式名称
              <Input v-model:value="activeMethod.displayName" :disabled="disabled" :maxlength="128" placeholder="例如：开放平台授权" @change="commit" />
            </label>
            <label class="grid min-w-0 gap-1.5 text-sm">方式标识
              <Input v-model:value="activeMethod.key" :disabled="disabled" :maxlength="64" placeholder="例如：oauth" @change="commit" />
            </label>
            <label class="grid min-w-0 gap-1.5 text-sm">接入类型
              <Select v-model:value="activeMethod.type" aria-label="接入类型" :disabled="disabled" :options="PLATFORM_CONNECTION_METHOD_OPTIONS" @change="commit" />
            </label>
            <div class="grid min-w-0 gap-1.5 text-sm">
              <span class="flex flex-wrap items-center gap-2">连接器
                <Tooltip title="选择实际执行授权或连接检查的程序。未绑定时可先维护规则；保存配置不代表连接可用。新增协议、签名或接口映射仍需适配程序。">
                  <button type="button" aria-label="连接器说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button>
                </Tooltip>
                <Tag class="!m-0" :color="strategyInstalled(activeMethod) ? 'green' : 'default'">{{ strategiesLoading ? '读取中' : strategiesError ? '读取失败' : strategyInstalled(activeMethod) ? '已绑定' : activeMethod.strategyKey ? '未部署' : '未绑定' }}</Tag>
              </span>
              <Select :value="activeMethod.strategyKey || undefined" :disabled="disabled || strategiesLoading" aria-label="连接器"
                :loading="strategiesLoading" :options="strategyOptions(activeMethod)" allow-clear placeholder="选择已部署的连接器"
                @change="(value) => { if (!disabled && activeMethod) { activeMethod.strategyKey = typeof value === 'string' ? value : null; commit(); } }" />
            </div>
            <label class="grid min-w-0 gap-1.5 text-sm">授权协议
              <Select :value="activeSettings.authProtocol ?? undefined" aria-label="授权协议" :disabled="disabled" :options="authOptions" @change="changeProtocol(activeMethod, $event)" />
            </label>
            <div class="grid min-w-0 gap-1.5 text-sm">
              <span class="flex items-center gap-2">登录交互
                <Tooltip title="接入类型用于用户选择连接方式；登录交互是连接器实际呈现的操作。例如同为 OAuth，可跳转授权，也可扫码授权。">
                  <button type="button" aria-label="登录交互说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button>
                </Tooltip>
              </span>
              <Select :value="activeSettings.interaction ?? undefined" aria-label="登录交互" :disabled="disabled" :options="interactionOptions" @change="changeInteraction(activeMethod, $event)" />
            </div>
          </div>
          <Alert v-if="strategiesError" type="warning" show-icon :message="strategiesError">
            <template #action><Button size="small" :loading="strategiesLoading" @click="loadStrategies">重新读取</Button></template>
          </Alert>
          <div class="grid gap-2 text-sm">
            <span>运行环境</span>
            <Checkbox.Group :value="activeSettings.executionModes || []" aria-label="运行环境" :disabled="disabled" :options="executionOptions" @change="changeExecutionModes(activeMethod, $event)" />
          </div>
          <label class="grid gap-1.5 text-sm">适用说明
            <Input :value="activeMethod.description || ''" :disabled="disabled" :maxlength="1000" placeholder="选填，说明这种接入方式适合哪些账号"
              @update:value="(value) => { if (activeMethod) { activeMethod.description = value || null; commit(); } }" />
          </label>
        </div>
      </section>
      <section aria-label="参数配置" class="grid items-start gap-4 border-t border-border pt-6 md:grid-cols-[128px_minmax(0,1fr)] md:gap-6">
        <h4 class="m-0 flex items-center gap-2 text-sm font-semibold">2. 参数配置
          <Tooltip title="定义连接所需的字段及提供者。用户账号参数会展示在前台，后台系统应用参数不向用户索取。本页只维护定义，不填写实际密钥。">
            <button type="button" aria-label="参数配置说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button>
          </Tooltip>
        </h4>
        <div class="min-w-0 space-y-4">
          <div class="flex flex-wrap items-center justify-between gap-3">
            <span class="text-sm text-muted-foreground">{{ activeMethod.fields.length ? `共 ${activeMethod.fields.length} 个参数` : activeMethod.type === 'none' ? '仅维护账号资料，无需连接参数。' : '无需手动填写参数，登录或授权后自动获取。' }}</span>
            <Button v-if="!disabled" size="small" :disabled="activeMethod.fields.length >= PLATFORM_CONNECTION_LIMITS.fields" @click="addField(activeMethod)"><template #icon><Plus :size="14" /></template>添加参数</Button>
          </div>
          <div v-for="(field, index) in activeMethod.fields" :key="field.editorId" class="space-y-4 rounded-md border border-border p-4">
            <div class="flex items-center justify-between gap-3">
              <span class="text-sm font-medium">参数 {{ index + 1 }}<Tag v-if="field.valueOwner === 'systemApplication'" class="!mb-0 ml-2">后台维护</Tag></span>
              <Button v-if="!disabled" danger type="text" size="small" :aria-label="`移除参数 ${field.label || field.key}`" @click="removeField(activeMethod, field)"><Trash2 :size="14" /></Button>
            </div>
            <div class="grid items-start gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <label class="grid min-w-0 gap-1.5 text-sm">参数名称<Input v-model:value="field.label" :disabled="disabled" :maxlength="128" placeholder="例如：AppID" @change="commit" /></label>
              <label class="grid min-w-0 gap-1.5 text-sm">字段标识<Input v-model:value="field.key" :disabled="disabled" :maxlength="64" @change="commit" /></label>
              <label class="grid min-w-0 gap-1.5 text-sm">填写方式<Select v-model:value="field.inputType" :disabled="disabled" :options="[...PLATFORM_CONNECTION_FIELD_OPTIONS]" @change="changeFieldType(field)" /></label>
              <label class="grid min-w-0 gap-1.5 text-sm">由谁提供<Select :value="field.valueOwner || 'account'" :aria-label="`${field.label || field.key}由谁提供`" :disabled="disabled" :options="ownerOptions" @change="changeOwner(field, $event)" /></label>
              <label class="grid min-w-0 gap-1.5 text-sm">最大字符数<InputNumber v-model:value="field.maxLength" :disabled="disabled" :min="1" :max="4096" :precision="0" @change="commit" /></label>
              <div class="grid gap-1.5 text-sm"><span>是否必填</span><div class="flex h-8 items-center"><Checkbox v-model:checked="field.required" :disabled="disabled" @change="commit">必填</Checkbox></div></div>
              <label class="grid min-w-0 gap-1.5 text-sm sm:col-span-2">在哪里获取
                <Input :value="field.helpText || ''" :disabled="disabled" :maxlength="500" placeholder="例如：平台后台 → 开发设置 → 开发者 ID"
                  @update:value="(value) => { field.helpText = value || null; commit(); }" />
              </label>
              <label class="grid min-w-0 gap-1.5 text-sm">输入框提示<Input :value="field.placeholder || ''" :disabled="disabled" :maxlength="200" placeholder="选填" @update:value="(value) => { field.placeholder = value || null; commit(); }" /></label>
            </div>
            <template v-if="field.inputType === 'select'">
              <div v-for="option in field.options" :key="option.editorId" class="flex flex-wrap items-center gap-2">
                <Input v-model:value="option.label" class="min-w-0 flex-1" :disabled="disabled" :maxlength="128" aria-label="选项名称" placeholder="选项名称" @change="commit" />
                <Input v-model:value="option.value" class="min-w-0 flex-1" :disabled="disabled" :maxlength="255" aria-label="选项值" placeholder="选项值" @change="commit" />
                <Button v-if="!disabled" danger :aria-label="`移除选项 ${option.label || option.value}`" @click="removeOption(field, option.editorId)">移除</Button>
              </div>
              <Button v-if="!disabled" :disabled="field.options.length >= PLATFORM_CONNECTION_LIMITS.options" size="small" @click="addOption(field)">添加选项</Button>
            </template>
          </div>
        </div>
      </section>
      <section aria-label="用户操作指引" class="grid items-start gap-4 border-t border-border pt-6 md:grid-cols-[128px_minmax(0,1fr)] md:gap-6">
        <h4 class="m-0 flex items-center gap-2 text-sm font-semibold">3. 用户指引
          <Tooltip title="这些步骤和帮助链接展示在用户添加账号页面。按操作顺序写清去哪里授权、扫码或获取参数。">
            <button type="button" aria-label="用户指引说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button>
          </Tooltip>
        </h4>
        <div class="grid min-w-0 gap-4">
          <div class="grid gap-1.5">
            <div class="flex flex-wrap items-center justify-between gap-3">
              <label :for="`guide-${activeMethod.editorId}`" class="text-sm">操作步骤</label>
              <Button size="small" @click="previewOpen = true"><template #icon><Eye :size="14" /></template>预览用户表单</Button>
            </div>
            <Input.TextArea :id="`guide-${activeMethod.editorId}`" v-model:value="activeMethod.guideSteps" :disabled="disabled" :rows="3" :maxlength="2407" placeholder="每行一步，最多 8 步" @change="commit" />
          </div>
          <label class="grid gap-1.5 text-sm">帮助页面
            <Input v-model:value="activeMethod.guideUrl" :disabled="disabled" :maxlength="2048" placeholder="https://..." @change="commit" />
          </label>
        </div>
      </section>
    </div>
    <Drawer v-model:open="previewOpen" title="用户表单预览" width="min(480px, 100vw)">
      <PlatformConnectionFormPreview :config="serialize()" />
    </Drawer>
  </section>
</template>
<style scoped>
:deep(.ant-input-number) { width: 100%; }
</style>
