<script setup lang="ts">
import { computed, ref } from "vue";
import { ChevronRight } from "lucide-vue-next";
import { findPlatformEntry, PlatformAvatar } from "@/entities/platform";
import { AppSelect } from "@/shared/ui";
import type { Account, Metric } from "../api/analytics.api";
import { format, interactions, kinds, metrics } from "../lib/analytics";
const props = defineProps<{ accounts: Account[] }>();
defineEmits<{ select: [account: Account] }>();
type Rank = "posts" | "followers" | Metric;
const order = ref<Rank>("posts");
const options = [
  { value: "posts", label: "按发布量排序" },
  { value: "followers", label: "按粉丝数排序" },
  ...interactions.map((key) => ({ value: key, label: "按" + metrics[key] + "排序" })),
];
function score(row: Account) {
  const key = order.value;
  return (key === "followers" || key === "posts" ? row[key] : row.values[key]) ?? -1;
}
const rows = computed(() => props.accounts.slice().sort((a, b) => score(b) - score(a)));
</script>
<template>
  <section class="studio-card-base min-w-0 overflow-hidden" aria-label="账号表现">
    <header class="flex flex-wrap items-center justify-between gap-2 px-5 py-3">
      <div class="flex flex-wrap items-baseline gap-2">
        <h2 class="text-base font-semibold">账号表现</h2>
        <span class="text-xs text-studio-secondary">{{ rows.length }} 个发布账号 · 粉丝总数包含账号全部来源</span>
      </div>
      <AppSelect v-model:value="order" class="w-40" aria-label="账号排序" size="small" :options="options" />
    </header>
    <div
      class="hidden grid-cols-[2fr_0.7fr_1.2fr_1.3fr_repeat(4,1fr)_18px] gap-3 border-y border-studio-line bg-studio-muted px-5 py-2.5 text-right text-xs text-studio-secondary lg:grid"
    >
      <span class="text-left">账号 / 平台</span><span>发布</span><span>粉丝总数</span><span>阅读 / 观看 / 播放</span>
      <span v-for="key in interactions" :key="key">{{ metrics[key] }}</span>
    </div>
    <div class="max-h-[420px] overflow-y-auto">
      <button
        v-for="a in rows"
        :key="a.accountId"
        type="button"
        class="grid w-full grid-cols-2 items-center gap-3 border-b border-studio-line px-5 py-2.5 text-left tabular-nums last:border-0 enabled:hover:bg-studio-muted lg:grid-cols-[2fr_0.7fr_1.2fr_1.3fr_repeat(4,1fr)_18px] lg:text-right"
        :disabled="!a.posts"
        @click="$emit('select', a)"
      >
        <span class="col-span-2 flex min-w-0 items-center gap-3 text-left lg:col-span-1">
          <PlatformAvatar :name="a.platformName" :src="findPlatformEntry(a.platformKey)?.logoSrc" />
          <span class="min-w-0"
            ><strong class="block truncate font-medium" :title="a.name">{{ a.name }}</strong>
            <span class="text-xs text-studio-secondary">{{ a.platformName }}</span></span
          >
        </span>
        <span class="break-all font-medium"
          ><span class="text-xs font-normal text-studio-secondary lg:hidden">发布 </span>{{ format(a.posts) }}</span
        >
        <span class="break-all" :title="a.fansDate ? '粉丝统计日 ' + a.fansDate : '未登记粉丝'">
          <span class="text-xs text-studio-secondary lg:hidden">粉丝 </span>{{ format(a.followers) }}
        </span>
        <span class="col-span-2 break-all lg:col-span-1">
          <span
            v-for="c in a.consumption"
            :key="c.kind"
            class="mr-3 last:mr-0 lg:mr-0 lg:block"
            :title="'覆盖 ' + c.covered + '/' + c.posts + ' 条'"
          >
            <span class="text-xs text-studio-secondary">{{ kinds[c.kind] }}</span> {{ format(c.value) }}
          </span>
          <span v-if="!a.consumption.length">—</span>
        </span>
        <span
          v-for="key in interactions"
          :key="key"
          class="break-all"
          :title="'覆盖 ' + a.coverage[key] + '/' + a.posts + ' 条'"
        >
          <span class="text-xs text-studio-secondary lg:hidden">{{ metrics[key] }} </span>{{ format(a.values[key]) }}
          <span v-if="a.values[key] != null && a.coverage[key] !== a.posts" class="ml-1 text-xs text-studio-secondary"
            >{{ a.coverage[key] }}/{{ a.posts }}</span
          >
        </span>
        <ChevronRight v-if="a.posts" class="hidden size-4 text-studio-secondary lg:block" />
      </button>
    </div>
  </section>
</template>
