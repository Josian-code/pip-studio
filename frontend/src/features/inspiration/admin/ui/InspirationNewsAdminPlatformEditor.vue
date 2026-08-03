<script setup lang="ts">
import { computed, reactive, watch } from "vue";
import { AppButton, AppDrawer, AppForm, AppFormItem, AppInput, AppInputNumber, AppSelect, AppSwitch, AppTextarea } from "@/shared/ui";
import type { AdminPlatform, AdminPlatformCreatePayload, AdminPlatformUpdatePayload } from "../api";
import { platformLifecycleOptions, platformTypeOptions, regionOptions } from "../model";

const props = withDefaults(
  defineProps<{
    error?: string;
    loading?: boolean;
    open: boolean;
    platform?: AdminPlatform | null;
  }>(),
  { error: "", loading: false, platform: null },
);

const emit = defineEmits<{
  "update:open": [value: boolean];
  submit: [payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload];
}>();

const form = reactive({
  platformKey: "",
  platformName: "",
  platformType: "other",
  region: "global",
  language: "zh-CN",
  timezone: "Asia/Shanghai",
  homeUrl: "",
  logoSourceUrl: "",
  logoStorageKey: "",
  aliasesText: "",
  catalogVisible: false,
  lifecycleStatus: "active",
  heatWeight: 1,
  sortWeight: 0,
  reason: "",
});

const editing = computed(() => Boolean(props.platform));
const title = computed(() => (editing.value ? `编辑平台 · ${props.platform?.platformName || ""}` : "新增平台"));

function reset() {
  const platform = props.platform;
  form.platformKey = platform?.platformKey || "";
  form.platformName = platform?.platformName || "";
  form.platformType = platform?.platformType || "other";
  form.region = platform?.region || "global";
  form.language = platform?.language || "zh-CN";
  form.timezone = platform?.timezone || "Asia/Shanghai";
  form.homeUrl = platform?.homeUrl || "";
  form.logoSourceUrl = "";
  form.logoStorageKey = "";
  form.aliasesText = (platform?.aliases || []).join(", ");
  form.catalogVisible = Boolean(platform?.catalogVisible);
  form.lifecycleStatus = platform?.lifecycleStatus || "active";
  form.heatWeight = Number(platform?.heatWeight ?? 1);
  form.sortWeight = Number(platform?.sortWeight ?? 0);
  form.reason = "";
}

watch(() => [props.open, props.platform], reset, { immediate: true });

function aliases() {
  return form.aliasesText.split(",").map((item) => item.trim()).filter(Boolean);
}

function payload() {
  const common = {
    platformKey: form.platformKey.trim(),
    platformName: form.platformName.trim(),
    platformType: form.platformType,
    region: form.region,
    language: form.language.trim(),
    timezone: form.timezone.trim(),
    homeUrl: form.homeUrl.trim(),
    logoSourceUrl: form.logoSourceUrl.trim(),
    logoStorageKey: form.logoStorageKey.trim(),
    aliases: aliases(),
    catalogVisible: form.catalogVisible,
    lifecycleStatus: form.lifecycleStatus,
    heatWeight: Number(form.heatWeight),
    sortWeight: Number(form.sortWeight),
  } satisfies AdminPlatformCreatePayload;
  if (!props.platform) return common;
  return {
    ...common,
    version: Number(props.platform.version || 0),
    ...(form.logoSourceUrl.trim() ? { logoSourceUrl: form.logoSourceUrl.trim() } : {}),
    ...(form.logoStorageKey.trim() ? { logoStorageKey: form.logoStorageKey.trim() } : {}),
    reason: form.reason.trim(),
  } satisfies AdminPlatformUpdatePayload;
}

function handleSubmit() {
  if (!form.platformKey.trim() || !form.platformName.trim() || !form.language.trim() || !form.timezone.trim()) return;
  emit("submit", payload());
}
</script>

<template>
  <AppDrawer :open="open" :title="title" :width="620" @update:open="emit('update:open', $event)">
    <div class="grid gap-4">
      <div v-if="error" class="rounded-studioSm border border-red-200 bg-red-50 px-4 py-3 text-sm leading-5 text-studio-red">{{ error }}</div>
      <div class="rounded-studioSm border border-studio-line bg-studio-muted px-4 py-3 text-xs leading-5 text-studio-secondary">
        平台是主数据和用户入口。热榜、订阅和运行能力由所属渠道聚合，不能在此处直接维护平台能力开关。
      </div>

      <AppForm class="grid gap-4" @finish="handleSubmit">
        <div class="grid gap-4 sm:grid-cols-2">
          <AppFormItem label="Platform Key">
            <AppInput v-model:value="form.platformKey" :disabled="editing" placeholder="例如 bilibili" />
          </AppFormItem>
          <AppFormItem label="平台名称">
            <AppInput v-model:value="form.platformName" placeholder="用户看到的平台名称" />
          </AppFormItem>
          <AppFormItem label="平台类型">
            <AppSelect v-model:value="form.platformType" :options="platformTypeOptions" />
          </AppFormItem>
          <AppFormItem label="默认区域">
            <AppSelect v-model:value="form.region" :options="regionOptions" />
          </AppFormItem>
          <AppFormItem label="默认语言">
            <AppInput v-model:value="form.language" placeholder="例如 zh-CN" />
          </AppFormItem>
          <AppFormItem label="默认时区">
            <AppInput v-model:value="form.timezone" placeholder="例如 Asia/Shanghai" />
          </AppFormItem>
          <AppFormItem label="平台官网">
            <AppInput v-model:value="form.homeUrl" placeholder="https://..." />
          </AppFormItem>
          <AppFormItem label="Logo 来源地址">
            <AppInput v-model:value="form.logoSourceUrl" :placeholder="editing ? '留空表示保持现有 Logo 来源' : '可选，优先使用本地 Logo'" />
          </AppFormItem>
          <AppFormItem label="Logo 本地存储 Key">
            <AppInput v-model:value="form.logoStorageKey" :placeholder="editing ? '留空表示保持现有本地 Logo' : '可选，部署后使用本地资源'" />
          </AppFormItem>
          <AppFormItem label="别名">
            <AppInput v-model:value="form.aliasesText" placeholder="多个别名用英文逗号分隔" />
          </AppFormItem>
          <AppFormItem label="平台权重">
            <AppInputNumber v-model:value="form.heatWeight" :min="0.1" :max="10" :step="0.1" :precision="4" />
          </AppFormItem>
          <AppFormItem label="排序权重">
            <AppInputNumber v-model:value="form.sortWeight" :min="-999999" :step="1" :precision="0" />
          </AppFormItem>
        </div>

        <div class="grid gap-3 rounded-studioSm border border-studio-line p-4">
          <div class="flex items-center justify-between gap-4">
            <div><strong class="text-sm text-studio-text">目录可见</strong><p class="mt-1 text-xs text-studio-secondary">隐藏只影响前台入口，不等同于暂停所属渠道采集。</p></div>
            <AppSwitch v-model:checked="form.catalogVisible" />
          </div>
          <AppFormItem label="平台生命周期">
            <AppSelect v-model:value="form.lifecycleStatus" :options="platformLifecycleOptions" />
          </AppFormItem>
        </div>

        <AppFormItem v-if="editing" label="变更原因（高风险变更必填）">
          <AppTextarea v-model:value="form.reason" :rows="3" placeholder="说明本次变更原因和预期影响" />
        </AppFormItem>
        <AppButton html-type="submit" type="primary" block :loading="loading">
          {{ editing ? "预览变更影响" : "创建平台" }}
        </AppButton>
      </AppForm>
    </div>
  </AppDrawer>
</template>
