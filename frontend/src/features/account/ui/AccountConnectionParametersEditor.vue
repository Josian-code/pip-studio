<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { AppAlert, AppButton, AppFormItem, AppModal, AppSelect } from "@/shared/ui";
import { useAccountConnectionParameters } from "../model/runtime/useAccountConnectionParameters";
import type { AccountConnectionParameterField } from "../api";
import AccountConnectionFields from "./AccountConnectionFields.vue";
import AccountFieldLabel from "./AccountFieldLabel.vue";

import { accountConnectionGuide, accountConnectionHelpUrl, accountConnectionMethodLabel } from '../lib/account-connection-guide';

const props = defineProps<{ workspaceId: string | number | null; accountId: string | number | null; disabled?: boolean; revision?: number }>();
const emit = defineEmits<{ changed: []; "busy-change": [value: boolean]; "dirty-change": [value: boolean] }>();
const target = computed(() => props.workspaceId && props.accountId
  ? { workspaceId: String(props.workspaceId), accountId: String(props.accountId) } : null);
const runtime = useAccountConnectionParameters({
  target: () => target.value, disabled: () => Boolean(props.disabled), onChanged: () => emit("changed"),
});
const { state, method, methodKey, values, secrets, pending, recovery, loading, busy,
  error, actionError, success, disabled: controlsDisabled, canReject,
  selectMethod, isSecretConfigured, reload, recoverOperation, save, reject, requiresAttention, discard,
  currentMethod, needsDefinitionAdoption, adoptCurrentDefinition } = runtime;
const definitionOpen = ref(false);
const advancedParameters = ref(false);
const guide = computed(() => method.value ? accountConnectionGuide(method.value) : null);
const helpUrl = computed(() => accountConnectionHelpUrl(guide.value?.helpUrl));
const interactiveMethod = computed(() => Boolean(method.value && ['oauth', 'qrcode', 'localSession'].includes(method.value.type)));
const showParameterForm = computed(() => !interactiveMethod.value || advancedParameters.value);
const fields = computed(() => pending.value?.fields ?? method.value?.fields ?? []);
const connectionHelp = computed(() => [
  "用于连接平台账号，供后续发送作品使用。已配置的密钥留空即可保留。",
  ...(guide.value?.steps ?? []),
].join("\n"));
const configured = computed(() => Object.fromEntries(fields.value.filter((field) => field.secret).map((field) => [field.key, isSecretConfigured(field.key)])));
watch(methodKey, () => { advancedParameters.value = false; });
const methodOptions = computed(() => {
  const items = state.value?.methods.map((item) => ({ value: item.key, label: accountConnectionMethodLabel(item) })) ?? [];
  const adopted = state.value?.adoptedMethod;
  if (adopted && !items.some((item) => item.value === adopted.key)) items.unshift({ value: adopted.key, label: `${adopted.displayName}（定义已移除）` });
  return items;
});
const definitionRows = computed(() => {
  const oldFields = state.value?.adoptedMethod?.fields ?? [], newFields = currentMethod.value?.fields ?? [];
  const fields = [...new Set([...oldFields.map((field) => field.key), ...newFields.map((field) => field.key)])].flatMap((key) => {
    const old = oldFields.find((field) => field.key === key), next = newFields.find((field) => field.key === key);
    return JSON.stringify(old) === JSON.stringify(next) ? [] : [{ key, label: next?.label ?? old?.label ?? key,
      before: state.value?.adoptedMethod ? describeField(old) : "未记录，无法判断历史参数类型", after: describeField(next) }];
  });
  const labels: Record<string, string> = {
    oauth1: "OAuth 1 授权", oauth2: "OAuth 2 授权", apiKey: "访问密钥", appCredentials: "应用凭据", browserSession: "浏览器登录",
    form: "参数表单", redirect: "前往平台授权", qrcode: "扫码", interactiveLogin: "交互登录", none: "仅建档",
    serverApi: "API 直连", localWorker: "本地执行", appHandoff: "通过 App 继续", relay: "转交执行",
  };
  const summary = (value: string | string[] | null | undefined) => Array.isArray(value)
    ? value.map((key) => labels[key] || key).join("、") || "未单独声明" : value ? labels[value] || value : "未单独声明";
  const attributes = [
    { key: "authProtocol" as const, label: "授权方式" }, { key: "interaction" as const, label: "连接交互" },
    { key: "executionModes" as const, label: "执行方式" },
  ].flatMap((field) => {
    const before = state.value?.adoptedMethod?.[field.key], after = currentMethod.value?.[field.key];
    return JSON.stringify(before) === JSON.stringify(after) ? [] : [{ key: field.key, label: field.label,
      before: state.value?.adoptedMethod ? summary(before) : "历史定义未记录", after: summary(after) }];
  });
  return [...attributes, ...fields];
});
function describeField(field?: AccountConnectionParameterField) {
  if (!field) return "无此参数";
  return `${field.secret ? '加密参数' : '普通参数'} · ${field.required ? '必填' : '可选'} · 最长 ${field.maxLength} 字符`
    + (field.inputType === "select" ? ` · 选项：${field.options?.map((option) => option.label).join('、') || '无'}` : "");
}
function adoptDefinition() { adoptCurrentDefinition(); definitionOpen.value = false; }
watch(() => props.revision, () => { void reload(true); });
watch(busy, (value) => emit("busy-change", value), { flush: "sync" });
watch(requiresAttention, (value) => emit("dirty-change", value), { flush: "sync", immediate: true });
watch(target, () => { definitionOpen.value = false; });
defineExpose({ save, discard });
</script>

<template>
  <section class="space-y-4" aria-label="连接参数" :aria-busy="loading || busy">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h3 class="text-[18px] font-semibold leading-6"><AccountFieldLabel label="平台连接" :help="connectionHelp" /></h3>
      <a v-if="helpUrl" :href="helpUrl" target="_blank" rel="noopener noreferrer" class="text-[14px] text-studio-primary">参数获取指引 ↗</a>
    </div>
    <AppAlert v-if="error" type="warning" show-icon :message="error" />
    <AppButton v-if="error" size="small" :disabled="controlsDisabled || Boolean(pending)" @click="reload(true)">重新读取配置</AppButton>
    <AppAlert v-if="actionError" type="warning" show-icon :message="actionError" />
    <AppAlert v-if="success" type="success" show-icon :message="success" />
    <p v-if="!target" class="text-[14px] leading-5 text-studio-secondary">保存账号资料后配置平台连接。</p>
    <p v-else-if="loading && !state" class="text-[14px] leading-5 text-studio-secondary">正在读取平台连接参数</p>
    <template v-else-if="state">
      <AppFormItem v-if="methodOptions.length > 1" label="连接方式">
        <AppSelect :value="methodKey" :options="methodOptions" :disabled="controlsDisabled || Boolean(recovery)" @update:value="selectMethod" />
      </AppFormItem>
      <div v-if="needsDefinitionAdoption" class="space-y-3 rounded-lg bg-studio-muted p-4">
        <p v-if="state.adoptedMethod" class="text-[14px] leading-5 text-studio-secondary">平台连接要求有更新，请核对变化后继续。原配置仍保留。</p>
        <p v-else class="text-[14px] leading-5 text-studio-secondary">请按最新要求重新核对参数；历史配置无法直接沿用。</p>
        <AppButton :disabled="controlsDisabled || Boolean(recovery) || !currentMethod" @click="definitionOpen = true">查看变化</AppButton>
        <p v-if="!currentMethod" class="text-[14px] leading-5 text-studio-secondary">已采用方式不再提供。原配置保留，可选择其他已定义方式后重新配置。</p>
      </div>
      <template v-if="method">
        <AppAlert v-if="!method.connectionSupported && method.type !== 'none'" type="info" show-icon
          message="此平台的连接功能尚未开放。可以先完善账号画像，连接功能开放后再登录或授权。" />
        <AppButton v-if="interactiveMethod && method.fields.length" type="text" size="small" @click="advancedParameters = !advancedParameters">
          {{ advancedParameters ? '收起已有参数' : '已有连接参数？手动维护' }}
        </AppButton>
        <template v-if="showParameterForm || pending">
          <AccountConnectionFields :fields="fields" :values="pending?.values ?? values" v-model:secrets="secrets"
            :configured="configured" :disabled="controlsDisabled" :ordinary-readonly="Boolean(recovery)" @update:values="values = $event" />
          <div v-if="pending || recovery" class="flex flex-wrap justify-end gap-2">
            <AppButton v-if="pending && canReject" danger :disabled="controlsDisabled" @click="reject">取消本次配置</AppButton>
            <AppButton v-if="recovery && !pending" :loading="busy" :disabled="controlsDisabled" @click="recoverOperation">核对上次保存</AppButton>
          </div>
        </template>
        <AppButton v-if="!showParameterForm && recovery && !pending" :loading="busy" :disabled="controlsDisabled" @click="recoverOperation">核对上次保存</AppButton>
      </template>
      <p v-else-if="needsDefinitionAdoption" class="text-[14px] leading-5 text-studio-secondary">核对新定义前不展示或复用来源不明的历史参数。</p>
      <p v-else class="text-[14px] leading-5 text-studio-secondary">该平台尚未配置连接方式，账号画像和创作默认值仍可独立保存。</p>
    </template>
    <AppModal :open="definitionOpen" title="核对连接要求变化" size="lg"
      description="普通参数、必填要求或连接方式发生了变化。普通参数变为秘密时，原普通值不会复制到秘密字段；密钥只在当前页输入并加密保存。"
      @update:open="definitionOpen = $event">
      <p class="mb-4 text-[14px] leading-5 text-studio-secondary">{{ state?.adoptedMethod?.displayName ?? "历史定义未记录" }} → {{ currentMethod?.displayName }}</p>
      <AppAlert v-if="!state?.adoptedMethod" type="info" show-icon class="mb-4"
        message="无法确认历史字段的普通或秘密属性。采用新定义会清空普通参数草稿，必填秘密需要重新输入。" />
      <div class="max-h-80 space-y-4 overflow-y-auto">
        <div v-for="row in definitionRows" :key="row.key" class="rounded-lg border border-studio-line p-3 text-[14px] leading-5">
          <p class="font-medium">{{ row.label }}</p>
          <p class="mt-1 text-studio-secondary">已采用：{{ row.before }}</p>
          <p class="mt-1">新定义：{{ row.after }}</p>
        </div>
      </div>
      <p class="mt-4 text-[12px] leading-5 text-studio-secondary">采用后仍需点击保存。已有作品和发送记录保留，未执行的连接或发送准备将按服务端版本重新核验。</p>
      <template #footer>
        <AppButton @click="definitionOpen = false">保留当前配置</AppButton>
        <AppButton type="primary" :disabled="controlsDisabled || !currentMethod" @click="adoptDefinition">采用到本次配置草稿</AppButton>
      </template>
    </AppModal>
  </section>
</template>
