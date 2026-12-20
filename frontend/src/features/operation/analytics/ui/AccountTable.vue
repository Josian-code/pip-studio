<script setup lang="ts">
import { useAnalyticsStore } from "../model/analytics.store";
import { format, keys, kinds, metrics } from "../lib/analytics";
defineEmits<{ select: [accountId: string] }>();
const store = useAnalyticsStore();
</script>

<template>
  <div class="space-y-3">
    <p class="text-xs leading-5 text-studio-secondary">
      点击账号查看作品。每项小计下方显示有数据的条数，粉丝数按账号统计。{{
        store.filters.period === "first" ? "不同作品的首周日期不同，暂不汇总粉丝。" : ""
      }}
    </p>
    <div class="rounded-studioLg border border-studio-line bg-studio-surface">
      <div
        class="hidden grid-cols-[2fr_repeat(7,minmax(0,1fr))] gap-3 rounded-t-studioLg bg-studio-muted px-5 py-3 text-right text-xs text-studio-secondary lg:grid"
      >
        <span class="text-left">账号 / 最近登记日</span><span>作品</span>
        <span v-for="key in keys" :key="key">{{ key === "views" ? "阅读等次数" : metrics[key] }}</span>
        <span>粉丝{{ store.delta ? "净增" : "数" }}</span>
      </div>
      <button
        v-for="a in store.selected"
        :key="a.accountId"
        type="button"
        class="grid w-full grid-cols-3 items-center gap-4 border-b border-studio-line px-5 py-4 text-left tabular-nums last:border-0 hover:bg-studio-muted lg:grid-cols-[2fr_repeat(7,minmax(0,1fr))] lg:text-right"
        @click="$emit('select', a.accountId)"
      >
        <span class="col-span-2 min-w-0 text-left lg:col-span-1">
          <span class="block truncate font-semibold">{{ a.name }}</span>
          <span class="mt-1 block text-xs text-studio-secondary"
            >{{ a.platformName }} · {{ a.lastDate ?? "暂无作品" }}</span
          >
        </span>
        <span
          >{{ a.posts }} 条<span v-if="store.delta" class="mt-1 block text-xs text-studio-secondary"
            >新发 {{ a.newPosts }}</span
          ></span
        >
        <span v-for="key in keys" :key="key" class="min-w-0 break-all">
          <template v-if="key === 'views' && a.consumption?.length">
            <span v-for="c in a.consumption" :key="c.kind" class="block">
              {{ format(c.value, store.filters.period) }}
              <span class="mt-1 block text-xs text-studio-secondary"
                >{{ kinds[c.kind] }} {{ c.covered }}/{{ c.posts }}</span
              >
            </span>
          </template>
          <template v-else>
            <span class="block text-xs text-studio-secondary lg:hidden">{{ metrics[key] }}</span>
            {{ format(a.values[key], store.filters.period) }}
            <span class="mt-1 block text-xs text-studio-secondary"> {{ a.coverage[key] ?? 0 }}/{{ a.posts }} </span>
          </template>
        </span>
        <span class="break-all"
          ><span class="block text-xs text-studio-secondary lg:hidden">粉丝</span
          >{{ format(a.followers, store.filters.period) }}
          <span
            v-if="a.fansDate && store.filters.period === 'total'"
            class="mt-1 block text-xs text-studio-secondary"
            >{{ a.fansDate }}</span
          >
        </span>
      </button>
    </div>
  </div>
</template>
