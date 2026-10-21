<script setup lang="ts">
import type { PlatformConnectionConfig } from '../api/social-platform.api';
import { Input, Select } from 'ant-design-vue';
import { computed, ref, watch } from 'vue';
import { PLATFORM_CONNECTION_METHOD_OPTIONS } from '../config/platform-connection.constant';
import { connectionHelpUrl } from '../lib/platform-connection-config';
const props = defineProps<{ config: PlatformConnectionConfig }>();
const methodKey = ref('');
watch(() => props.config.methods.map((item) => item.key), (keys) => {
  if (!keys.includes(methodKey.value)) methodKey.value = keys[0] || '';
}, { immediate: true });
const method = computed(() => props.config.methods.find((item) => item.key === methodKey.value));
const fields = computed(() => method.value?.fields.filter((field) => field.valueOwner !== 'systemApplication') || []);
const interactive = computed(() => method.value && ['oauth', 'qrcode', 'localSession'].includes(method.value.type));
const methodName = computed(() => method.value && (/对接参数|待接入|本地登录连接|应用凭据/.test(method.value.displayName)
  ? PLATFORM_CONNECTION_METHOD_OPTIONS.find((item) => item.value === method.value?.type)?.label : method.value.displayName));
const helpUrl = computed(() => connectionHelpUrl(method.value?.guide?.helpUrl));
</script>
<template>
  <section class="space-y-4">
    <h3 class="m-0 text-sm font-semibold">用户将看到</h3>
    <Select v-if="config.methods.length > 1" v-model:value="methodKey" class="w-full" aria-label="预览连接方式"
      :options="config.methods.map((item) => ({ value: item.key, label: item.displayName || item.key }))" />
    <template v-if="method">
      <p class="text-sm font-medium">{{ methodName }}</p>
      <p v-if="method.description" class="text-sm text-muted-foreground">{{ method.description }}</p>
      <ol v-if="method.guide?.steps.length" class="list-decimal space-y-2 pl-5 text-sm">
        <li v-for="(step, index) in method.guide.steps" :key="index">{{ step }}</li>
      </ol>
      <a v-if="helpUrl" :href="helpUrl" target="_blank" rel="noopener noreferrer" class="inline-block text-sm text-primary">查看获取方法 ↗</a>
      <details v-if="interactive && fields.length" class="text-sm">
        <summary class="cursor-pointer text-muted-foreground">已有连接参数？手动维护</summary>
        <p class="mt-2 text-xs text-muted-foreground">{{ fields.map((field) => field.label).join('、') }}</p>
      </details>
      <label v-for="field in interactive ? [] : fields" :key="field.key" class="grid gap-1.5 text-sm">
        {{ field.label || field.key }}{{ field.required ? ' *' : '' }}
        <Select v-if="field.inputType === 'select'" disabled :options="field.options" :placeholder="field.placeholder || '请选择'" />
        <Input v-else disabled :type="field.secret ? 'password' : 'text'" :placeholder="field.placeholder || `填写${field.label || field.key}`" />
        <span v-if="field.helpText" class="text-xs text-muted-foreground">{{ field.helpText }}</span>
        <span v-if="field.secret" class="text-xs text-muted-foreground">下一步安全填写，保存后不回显。</span>
      </label>
      <p v-if="!fields.length || interactive" class="text-sm text-muted-foreground">{{ method.type === 'none' ? '可先配置账号画像，稍后连接平台。' : '接入完成后，按指引登录或授权，无需手动填写密钥。' }}</p>
    </template>
  </section>
</template>
