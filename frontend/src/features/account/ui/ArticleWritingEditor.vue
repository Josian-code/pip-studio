<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { AppSelect, AppTextarea } from "@/shared/ui";
import { ARTICLE_WRITING_OPTIONS, articleWritingHint } from "../lib/articleWriting";

const props = defineProps<{ value: string | null; inherited?: string; disabled?: boolean }>();
const emit = defineEmits<{ "update:value": [value: string | null] }>();
const custom = ref(false);
const selected = computed(() => custom.value ? "custom" : props.value == null && props.inherited !== undefined ? "inherit"
  : props.value && !ARTICLE_WRITING_OPTIONS.includes(props.value) ? "custom" : props.value || "");
const options = computed(() => [
  ...(props.inherited !== undefined ? [{ value: "inherit", label: `使用账号默认 · ${props.inherited || "自动安排"}` }] : []),
  { value: "", label: "自动安排" },
  ...ARTICLE_WRITING_OPTIONS.map((value) => ({ value, label: value })),
  { value: "custom", label: "自定义写法或大纲" },
]);
watch(() => props.value, () => { if (props.value == null) custom.value = false; });
function choose(value: unknown) {
  if (props.disabled) return;
  custom.value = value === "custom";
  if (!custom.value) emit("update:value", value === "inherit" ? null : String(value ?? ""));
}
</script>

<template>
  <div class="grid gap-3">
    <AppSelect :value="selected" :options="options" :disabled="disabled" aria-label="文章写法" @update:value="choose" />
    <p class="text-[13px] leading-5 text-studio-secondary">{{ articleWritingHint(selected === 'inherit' ? inherited : selected) }}</p>
    <AppTextarea v-if="selected === 'custom'" :value="value ?? inherited ?? ''" :rows="4" :maxlength="8000"
      :disabled="disabled" aria-label="自定义写法或大纲" placeholder="写下组织方式或已有大纲，例如：先给结论，再用两个真实案例解释，最后给出操作清单。"
      @update:value="emit('update:value', $event)" />
  </div>
</template>
