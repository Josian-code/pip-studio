<script setup lang="ts">
import { computed, ref } from "vue";
import { findPlatformEntry, PlatformAvatar } from "@/entities/platform";
import type { Account, Board, Drill } from "../api/analytics.api";
import { contentTypes, format } from "../lib/analytics";
import { byPlatform, palette, percent } from "../lib/board";

const props = defineProps<{ board: Board; accounts: Account[] }>();
defineEmits<{ open: [title: string, query: Drill] }>();
const platforms = computed(() => byPlatform(props.accounts).filter((p) => p.posts));
const mode = ref<"formats" | "categories">("formats");
const distribution = computed(() =>
  props.board[mode.value].map((item, i) => ({
    ...item,
    label: mode.value === "formats" ? (contentTypes[item.key] ?? "未分类") : item.key,
    color: palette[i] ?? "hsl(" + ((i * 137.5) % 360) + " 56% 50%)",
  }))
);
const ring = computed(() => {
  let start = 0;
  return (
    "conic-gradient(" +
    distribution.value
      .map((d) => {
        const from = start;
        start += (360 * d.posts) / props.board.posts;
        return d.color + " " + from + "deg " + start + "deg";
      })
      .join(",") +
    ")"
  );
});
</script>

<template>
  <section class="studio-card-base min-w-0 p-5">
    <header class="flex items-center justify-between gap-2">
      <h2 class="text-base font-semibold">平台分布</h2>
      <span class="text-xs text-studio-secondary">{{ platforms.length }} 个平台</span>
    </header>
    <div class="mt-3 max-h-[224px] overflow-y-auto">
      <button
        v-for="p in platforms"
        :key="p.key"
        type="button"
        class="flex w-full items-center gap-3 rounded-studioSm py-1.5 text-left hover:bg-studio-muted"
        @click="$emit('open', p.name, { platformKey: p.key })"
      >
        <PlatformAvatar :src="findPlatformEntry(p.key)?.logoSrc" :name="p.name" size="small" />
        <span class="min-w-0 grow">
          <span class="flex items-baseline gap-2">
            <span class="mr-auto truncate">{{ p.name }}</span>
            <strong class="tabular-nums">{{ format(p.posts) }}</strong>
            <span class="w-12 text-right text-xs tabular-nums text-studio-secondary">{{
              percent(p.posts, board.posts)
            }}</span>
          </span>
          <span class="mt-1.5 block h-1.5 w-full rounded-full bg-studio-muted">
            <span
              class="block h-full rounded-full"
              :style="{ width: (100 * p.posts) / board.posts + '%', background: palette[0] }"
            />
          </span>
        </span>
      </button>
    </div>
  </section>
  <section class="studio-card-base min-w-0 p-5">
    <header class="flex items-center justify-between gap-2">
      <h2 class="text-base font-semibold">作品分类</h2>
      <div class="flex gap-3 text-xs">
        <button
          v-for="item in ['formats', 'categories'] as const"
          :key="item"
          type="button"
          class="py-1"
          :class="mode === item ? 'font-semibold text-studio-blue' : 'text-studio-secondary'"
          :aria-pressed="mode === item"
          @click="mode = item"
        >
          {{ item === "formats" ? "形式" : "主题" }}
        </button>
      </div>
    </header>
    <div class="mt-4 flex flex-col items-center justify-center gap-4">
      <div
        class="grid size-28 shrink-0 place-items-center rounded-full"
        :style="{ background: ring }"
        aria-hidden="true"
      >
        <div class="grid size-[84px] place-content-center rounded-full bg-studio-surface text-center">
          <strong class="text-xl tabular-nums">{{ distribution.length }}</strong
          ><span class="text-xs text-studio-secondary">{{ mode === "formats" ? "种形式" : "个主题" }}</span>
        </div>
      </div>
      <div class="grid max-h-24 w-full grid-cols-2 gap-x-4 gap-y-2 overflow-auto">
        <button
          v-for="item in distribution"
          :key="item.key"
          type="button"
          class="flex items-center gap-2 rounded-studioXs py-0.5 text-xs hover:text-studio-blue"
          :title="item.label + ' · ' + percent(item.posts, board.posts)"
          @click="$emit('open', item.label, mode === 'formats' ? { contentType: item.key } : { category: item.key })"
        >
          <i class="size-2 shrink-0 rounded-full" :style="{ background: item.color }" /><span
            class="mr-auto truncate"
            >{{ item.label }}</span
          >
          <strong class="tabular-nums">{{ format(item.posts) }}</strong>
        </button>
      </div>
    </div>
  </section>
</template>
