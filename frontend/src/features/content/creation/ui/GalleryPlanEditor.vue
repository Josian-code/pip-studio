<script setup lang="ts">
import { computed } from "vue";
import { ArrowDown, ArrowUp } from "lucide-vue-next";
import { AppButton, AppInput, AppTextarea } from "@/shared/ui";
import type { CreativeGalleryPlan } from "../api/creative-brief.api";

const props = defineProps<{ count: number; value?: CreativeGalleryPlan | null; disabled?: boolean }>();
const emit = defineEmits<{ "update:value": [plan: CreativeGalleryPlan | null] }>();
const size = computed(() => Math.max(1, Math.min(20, Math.floor(props.count || 1))));
const pages = computed(() => {
  const current = props.value?.pages ?? [];
  return Array.from({ length: Math.max(size.value, current.length) }, (_, i) => current[i] ?? "");
});
const overflow = computed(() => pages.value.slice(size.value).some((text) => text.trim()));

function update(change: CreativeGalleryPlan) {
  if (props.disabled) return;
  const draft = { ...props.value, ...change };
  emit("update:value", draft.title || draft.caption || draft.pages?.some(Boolean) ? draft : null);
}
function editPage(index: number, text: string) {
  const next = [...pages.value];
  next[index] = text;
  while (next.length > 0 && !next[next.length - 1]) next.pop();
  update({ pages: next });
}
function move(index: number, destination: number) {
  if (destination < 0 || destination >= pages.value.length) return;
  const next = [...pages.value];
  next.splice(destination, 0, ...next.splice(index, 1));
  update({ pages: next });
}
function label(index: number) {
  if (index >= size.value) return "超出";
  if (size.value === 1) return "单图";
  if (index === 0) return "首图";
  if (index === size.value - 1) return "尾图";
  return "图 " + (index + 1);
}
</script>

<template>
  <section class="mt-5 grid min-w-0 gap-3" aria-label="组图内容">
    <h3 class="text-base font-semibold">组图内容 <span class="text-sm font-normal text-studio-secondary">选填</span></h3>
    <AppInput :value="value?.title ?? ''" :disabled="disabled" :maxlength="1000" aria-label="组图标题"
      placeholder="对外标题，可在出图后补写" @update:value="update({ title: $event })" />
    <AppTextarea :value="value?.caption ?? ''" :disabled="disabled" :maxlength="8000" :rows="2" aria-label="组图配文"
      placeholder="整组图共用的配文，发布时显示在图片外" @update:value="update({ caption: $event })" />
    <details :open="Boolean(value?.pages?.length) || overflow">
      <summary class="cursor-pointer py-2 text-sm font-medium">逐图文案 · {{ size }} 张</summary>
      <p class="mb-3 text-sm leading-5 text-studio-secondary">每张图说一件事。留空时按主题安排画面，出图后请核对文字和数字。</p>
      <p v-if="overflow" class="mb-3 text-sm" role="alert">超出的文案已保留。恢复张数、上移或清空多出的文案后再生成。</p>
      <div v-for="(copy, index) in pages" :key="index" class="mb-2 flex min-w-0 items-center gap-2">
        <span class="w-10 shrink-0 text-sm text-studio-secondary">{{ label(index) }}</span>
        <AppInput :value="copy" :disabled="disabled" :maxlength="160" :aria-label="`第 ${index+1} 张图的文案`"
          :placeholder="index === 0 ? '一句话点明主题' : index === size - 1 ? '结论或提醒' : '一个要点或细节'"
          @update:value="editPage(index, $event)" />
        <template v-if="pages.length > 1">
          <AppButton :icon="ArrowUp" size="icon" :disabled="disabled || index === 0" :aria-label="`上移图 ${index+1}`" @click="move(index, index-1)" />
          <AppButton :icon="ArrowDown" size="icon" :disabled="disabled || index === pages.length - 1" :aria-label="`下移图 ${index+1}`" @click="move(index, index+1)" />
        </template>
      </div>
    </details>
  </section>
</template>
