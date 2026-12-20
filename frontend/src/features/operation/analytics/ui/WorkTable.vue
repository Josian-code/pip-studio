<script setup lang="ts">
import { findPlatformEntry, PlatformLogo } from "@/entities/platform";
import { ChevronRight, NotebookPen } from "lucide-vue-next";
import type { Work } from "../api/analytics.api";
import { useAnalyticsStore } from "../model/analytics.store";
import { accountLabel, format, interactions, kinds, metrics, reason } from "../lib/analytics";
defineProps<{ works: Work[] }>();
defineEmits<{ detail: [groupId: string, postId?: string] }>();
const store = useAnalyticsStore();
const platform = (id: string) => findPlatformEntry(store.accountMap.get(id)?.platformKey);
</script>

<template>
  <div class="overflow-hidden rounded-studioLg border border-studio-line bg-studio-surface">
    <div
      class="hidden grid-cols-[minmax(220px,2fr)_1.3fr_1fr_repeat(4,0.65fr)_28px] items-center gap-3 bg-studio-muted px-5 py-3 text-right text-xs text-studio-secondary lg:grid"
    >
      <span class="text-left">作品 / 发布日</span><span class="text-left">平台账号</span><span>阅读 / 观看 / 播放</span>
      <span v-for="key in interactions" :key="key">{{ metrics[key] }}</span>
    </div>
    <article v-for="work in works" :key="work.groupId" class="border-b border-studio-line last:border-0">
      <div v-if="work.posts > 1" class="flex items-center gap-2 px-5 pt-4">
        <button
          type="button"
          class="truncate text-left font-semibold hover:text-studio-blue"
          @click="$emit('detail', work.groupId)"
        >
          {{ work.title }}
        </button>
        <span class="shrink-0 rounded-studioXs bg-studio-muted px-2 py-1 text-xs text-studio-secondary"
          >{{ work.posts }} 个版本</span
        >
      </div>
      <button
        v-for="post in work.versions"
        :key="post.postId"
        type="button"
        class="grid w-full grid-cols-4 items-center gap-3 px-5 py-4 text-left tabular-nums transition hover:bg-studio-muted lg:grid-cols-[minmax(220px,2fr)_1.3fr_1fr_repeat(4,0.65fr)_28px] lg:text-right"
        @click="$emit('detail', work.groupId, post.postId)"
      >
        <span class="col-span-4 min-w-0 text-left lg:col-span-1">
          <span class="block truncate font-medium" :title="post.title">{{ post.title }}</span>
          <span class="mt-1 block text-xs text-studio-secondary"
            >{{ post.publishedOn }} 发布
            <span v-if="reason(post, store.filters.period, store.filters.endDate)">
              · {{ reason(post, store.filters.period, store.filters.endDate) }}</span
            >
          </span>
        </span>
        <span
          class="col-span-2 flex min-w-0 items-center gap-2 text-left lg:col-span-1"
          :title="accountLabel(store.accountMap.get(post.accountId))"
        >
          <PlatformLogo v-if="platform(post.accountId)" size="small" :entry="platform(post.accountId)!" />
          <span class="min-w-0">
            <span class="block truncate">{{ store.accountMap.get(post.accountId)?.platformName }}</span>
            <span class="mt-1 block truncate text-xs text-studio-secondary">{{
              store.accountMap.get(post.accountId)?.name
            }}</span>
          </span>
        </span>
        <span class="col-span-2 text-right lg:col-span-1">
          <span class="font-semibold">{{ format(post.values.views, store.filters.period) }}</span>
          <span class="ml-1 text-xs text-studio-secondary">{{ kinds[post.viewKind] }}</span>
        </span>
        <span v-for="key in interactions" :key="key" class="min-w-0 break-all">
          <span class="mb-1 block text-xs text-studio-secondary lg:hidden">{{ metrics[key] }}</span>
          {{ format(post.values[key], store.filters.period) }}
        </span>
        <ChevronRight class="hidden size-4 justify-self-end text-studio-secondary lg:block" aria-hidden="true" />
      </button>
      <button
        v-if="work.note"
        type="button"
        class="mb-3 flex max-w-full items-center gap-2 px-5 text-xs text-studio-secondary hover:text-studio-blue"
        @click="$emit('detail', work.groupId)"
      >
        <NotebookPen class="size-3.5 shrink-0" /><span class="truncate">{{ work.note }}</span>
      </button>
    </article>
  </div>
</template>
