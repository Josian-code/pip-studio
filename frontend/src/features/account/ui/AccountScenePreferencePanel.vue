<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from "vue";
import { until } from "@vueuse/core";
import { AppAlert, AppButton, AppFormItem, AppInputNumber, AppSelect, AppTextarea } from "@/shared/ui";
import type { AccountScenePreference, SettingsOption } from "../api";
import { useAccountScenePreference } from "../model/runtime/useAccountScenePreference";

const props = defineProps<{ workspaceId: string | number | null; accountId: string | number | null; themeOptions: SettingsOption[];
  contentType: string; creating?: boolean; legacySpecs?: boolean; revision?: number; disabled?: boolean }>();
const emit = defineEmits<{ adopt: [value: AccountScenePreference]; "caption-saved": [value: AccountScenePreference]; "busy-change": [value: boolean]; "dirty-change": [value: boolean] }>();
const target = computed(() => props.workspaceId && props.accountId
  ? { workspaceId: String(props.workspaceId), accountId: String(props.accountId) } : null);
const { snapshot, form, loading, saving, error, save, reload, dirty, discard } = useAccountScenePreference(() => target.value, () => Boolean(props.creating),
  props.contentType === 'caption' ? ['stickerDefaultCaptionWords', 'stickerNotes'] : ['defaultTheme']);
const themes = computed(() => {
  const options = props.themeOptions.some((option) => option.value === "professional-clean") ? props.themeOptions
    : [{ label: "简洁专业", value: "professional-clean" }, ...props.themeOptions];
  return options.some((option) => option.value === form.defaultTheme) ? options
    : [{ label: form.defaultTheme ? `已有主题：${form.defaultTheme}` : "默认排版", value: form.defaultTheme }, ...options];
});
watch(() => props.revision, () => reload(true));
watch(() => loading.value || saving.value, (value) => emit("busy-change", value), { flush: "sync", immediate: true });
watch(dirty, (value) => emit("dirty-change", value), { flush: "sync", immediate: true });
const disposed = ref(false);
onScopeDispose(() => { disposed.value = true; });
async function savePending() {
  const current = target.value;
  reload(true);
  // 统一保存会刷新画像版本；先等旧规格重读完成，再用最新版本保存保留的草稿。
  await until(() => !loading.value || disposed.value || target.value !== current).toBe(true, { flush: "post" });
  return !disposed.value && target.value === current && !error.value && await save();
}
defineExpose({ save: savePending, discard });
async function saveCaption() {
  if (await savePending() && snapshot.value) emit("caption-saved", snapshot.value);
}
</script>

<template>
  <div class="contents" :aria-busy="loading || saving">
    <AppAlert v-if="error" type="warning" :message="error" class="sm:col-span-2" />
    <AppButton v-if="error" :disabled="loading || saving" @click="reload(true)">重新读取默认值</AppButton>
    <p v-if="loading" role="status">正在读取默认值</p>
    <template v-else-if="snapshot?.supported || creating">
        <AppFormItem v-if="contentType === 'article'" label="文章排版">
          <AppSelect v-model:value="form.defaultTheme" :options="themes" :disabled="saving || disabled" aria-label="文章排版" />
        </AppFormItem>
        <AppFormItem v-if="contentType === 'caption'" label="默认配文字数">
          <AppInputNumber v-model:value="form.stickerDefaultCaptionWords" :min="30" :max="1000" :precision="0" :disabled="saving || disabled" aria-label="配文字数" />
        </AppFormItem>
        <AppFormItem v-if="contentType === 'caption'" label="贴图补充要求（选填）" class="sm:col-span-2">
          <AppTextarea v-model:value="form.stickerNotes" :rows="2" :maxlength="8000" :disabled="saving || disabled" aria-label="贴图补充要求" placeholder="例如：每张图只讲一个要点，配文简短" />
        </AppFormItem>
        <AppButton v-if="contentType === 'caption'" :disabled="!dirty || loading || saving || disabled" @click="saveCaption">保存配文默认值</AppButton>
      <div v-if="contentType === 'image' && legacySpecs && snapshot && snapshot.version !== null" class="space-y-2 rounded-lg bg-studio-muted p-4 text-[14px] leading-5 sm:col-span-2">
        <p>历史贴图规格：{{ snapshot.stickerDefaultImageCount }} 张，{{ snapshot.stickerDefaultRatio.replace(':', ' × ') }} 像素。</p>
        <AppButton :disabled="loading || saving || disabled" @click="emit('adopt', snapshot)">查看并采用历史规格</AppButton>
      </div>
    </template>
  </div>
</template>
