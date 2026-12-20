<script setup lang="ts">
import { computed } from "vue";
import { CalendarDays, CalendarCheck, Layers3, Users, Heart, MessagesSquare, Bookmark, Forward } from "lucide-vue-next";
import type { Account, Board } from "../api/analytics.api";
import { byKind, format, interactions, kinds, metrics, subtotal, today } from "../lib/analytics";
import { audience } from "../lib/board";

const props = defineProps<{ board: Board; accounts: Account[] }>();
defineEmits<{ open: []; day: [date: string] }>();
const endPosts = computed(() => props.board.daily.find((day) => day.date === props.board.endDate)?.posts ?? 0);
const fans = computed(() => audience(props.accounts));
const consumption = computed(() => byKind(props.accounts));
const icons = { likes: Heart, comments: MessagesSquare, favorites: Bookmark, shares: Forward };
const totals = computed(() => interactions.map((key) => ({ key, ...subtotal(props.accounts, key) })));
</script>
<template>
  <section class="studio-card-base overflow-hidden tabular-nums" aria-label="运营指标">
    <div class="grid grid-cols-2 gap-y-4 py-4 md:grid-cols-4">
      <button
        type="button"
        class="flex min-w-0 flex-col items-start gap-1 px-5 text-left enabled:hover:text-studio-blue"
        :disabled="!endPosts"
        @click="$emit('day', board.endDate)"
      >
        <span class="flex items-center gap-2 text-studio-secondary"
          ><CalendarCheck class="size-4" />{{ board.endDate === today() ? "今日发布" : "截止日发布" }}</span
        >
        <strong class="break-all text-2xl font-semibold text-studio-blue"
          >{{ format(endPosts) }} <span class="text-sm font-normal">条</span></strong
        >
        <span class="text-xs text-studio-secondary">{{
          board.endDate === today() ? "今日尚未结束" : board.endDate
        }}</span>
      </button>
      <button
        type="button"
        class="flex min-w-0 flex-col items-start gap-1 border-l border-studio-line px-5 text-left enabled:hover:text-studio-blue"
        :disabled="!board.posts"
        @click="$emit('open')"
      >
        <span class="flex items-center gap-2 text-studio-secondary"><Layers3 class="size-4" />本站发布</span>
        <strong class="break-all text-2xl font-semibold"
          >{{ format(board.posts) }} <span class="text-sm font-normal">条</span></strong
        >
        <span class="text-xs text-studio-secondary">{{ format(board.groups) }} 组稿件</span>
      </button>
      <div class="flex min-w-0 flex-col gap-1 px-5 md:border-l md:border-studio-line">
        <span class="flex items-center gap-2 text-studio-secondary"><CalendarDays class="size-4" />发布天数</span>
        <strong class="break-all text-2xl font-semibold"
          >{{ format(board.daily.length) }} <span class="text-sm font-normal">天</span></strong
        >
        <span class="text-xs text-studio-secondary">{{
          board.daily.length ? "发布日均 " + (board.posts / board.daily.length).toFixed(1) + " 条" : "暂无发布"
        }}</span>
      </div>
      <div class="flex min-w-0 flex-col gap-1 border-l border-studio-line px-5">
        <span class="flex items-center gap-2 text-studio-secondary"><Users class="size-4" />账号粉丝合计</span>
        <strong class="break-all text-2xl font-semibold">{{ format(fans.value) }}</strong>
        <span class="text-xs text-studio-secondary">覆盖 {{ fans.covered }} / {{ accounts.length }} 个账号</span>
      </div>
    </div>
    <div class="grid grid-cols-2 gap-4 border-t border-studio-line px-5 py-3 sm:grid-cols-4 lg:flex lg:justify-between">
      <div
        v-for="item in consumption"
        :key="item.kind"
        class="min-w-0"
        :title="'覆盖 ' + item.covered + '/' + item.posts + ' 条'"
      >
        <span class="text-xs text-studio-secondary"
          >累计{{ kinds[item.kind] }}
          <span v-if="item.covered !== item.posts">({{ item.covered }}/{{ item.posts }})</span></span
        >
        <strong class="mt-1 block break-all text-lg font-semibold">{{ format(item.value) }}</strong>
      </div>
      <div
        v-for="item in totals"
        :key="item.key"
        class="min-w-0"
        :title="'覆盖 ' + item.count + '/' + board.posts + ' 条'"
      >
        <span class="flex items-center gap-1 text-xs text-studio-secondary"
          ><component :is="icons[item.key]" class="size-3.5" />{{ metrics[item.key] }}
          <span v-if="item.count !== board.posts">({{ item.count }}/{{ board.posts }})</span></span
        >
        <strong class="mt-1 block break-all text-lg font-semibold">{{ format(item.value) }}</strong>
      </div>
    </div>
  </section>
</template>
