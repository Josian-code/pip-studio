<script setup lang="ts">
import { computed } from "vue";
import type { ContentDocument } from "../api/content-revision.api";
import { changedArticleDetails } from "../lib/article-revision-check";

const props = defineProps<{ original: ContentDocument; candidate: ContentDocument }>();
const changes = computed(() => changedArticleDetails(props.original, props.candidate));
</script>

<template>
  <details v-if="changes.length" class="mb-3 max-h-60 overflow-y-auto rounded-lg border border-studio-line p-3" open>
    <summary class="cursor-pointer text-sm font-semibold">请核对 {{ changes.length }} 处数字、时间或限定用词的变化</summary>
    <div v-for="change in changes" :key="change.index" class="mt-3 grid gap-1 break-words text-sm">
      <p class="text-studio-secondary">原文 {{ change.before }}</p>
      <p>改后 {{ change.after || "（已删除）" }}</p>
    </div>
  </details>
</template>
