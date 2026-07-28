<script setup lang="ts">
import { Inbox } from "lucide-vue-next";

withDefaults(
  defineProps<{
    title?: string | undefined;
    description?: string | undefined;
  }>(),
  {
    title: "暂无数据",
    description: "创建第一条内容后，这里会展示最新状态。",
  }
);
</script>

<template>
  <div
    class="grid place-items-center rounded-studioXl border border-dashed border-studio-line bg-white px-6 py-10 text-center"
  >
    <Inbox class="mb-3 size-8 text-studio-faint" aria-hidden="true" />
    <h3 class="text-base font-semibold text-studio-text">{{ title }}</h3>
    <p class="mt-1 max-w-sm text-sm leading-6 text-studio-secondary">{{ description }}</p>
    <div v-if="$slots['default']" class="mt-4">
      <slot />
    </div>
  </div>
</template>
