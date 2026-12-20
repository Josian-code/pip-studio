<script setup lang="ts">
import { ChevronRight } from "lucide-vue-next";
import { useTaskFeedStore } from "../model/state/taskFeed.store";
const feed = useTaskFeedStore();
</script>

<template>
  <RouterLink
    v-if="feed.counts && (feed.counts.attention || feed.counts.ended)"
    :to="{ path: '/tasks', query: { bucket: feed.counts.attention ? 'attention' : 'ended' } }"
    class="flex items-center justify-between gap-2 border-b border-studio-line px-3 py-3 text-sm hover:text-studio-ai"
  >
    <span>{{ feed.counts.attention ? `${feed.counts.attention} 项任务待处理` : "查看最近任务结果" }}</span>
    <ChevronRight class="size-4" aria-hidden="true" />
  </RouterLink>
</template>
