<script setup lang="ts">
import { computed } from "vue";
import { ChevronDown } from "lucide-vue-next";
import type { Board } from "../api/analytics.api";
import { format } from "../lib/analytics";

const props = defineProps<{ receipts: Board["receipts"] }>();
const labels: Record<string, string> = {
  public: "已公开",
  underReview: "审核中",
  accepted: "已受理",
  draftSaved: "已存草稿",
  rejected: "未通过",
  withdrawn: "已撤回",
};
const summary = computed(() => {
  const totals = new Map<string, number>();
  const days = new Map<string, Map<string, number>>();
  for (const row of props.receipts) {
    totals.set(row.status, (totals.get(row.status) ?? 0) + row.targets);
    const day = days.get(row.receivedOn) ?? new Map<string, number>();
    day.set(row.status, row.targets);
    days.set(row.receivedOn, day);
  }
  return { totals, days: [...days.entries()] };
});
</script>
<template>
  <details class="studio-card-base group px-5 py-4">
    <summary class="flex cursor-pointer list-none flex-wrap items-center gap-x-5 gap-y-3">
      <h2 class="text-base font-semibold">站内投递回执</h2>
      <span v-for="(label, key) in labels" :key="key" class="flex gap-2 text-xs text-studio-secondary">
        {{ label }}<strong class="tabular-nums text-studio-text">{{ format(summary.totals.get(key) ?? 0) }}</strong>
      </span>
      <ChevronDown class="ml-auto size-4 group-open:rotate-180" />
    </summary>
    <p class="my-3 text-xs leading-5 text-studio-secondary">
      按北京时间接收日统计，每个发布目标只计当前最新的平台回执。Telegram 发送成功在这里显示为已受理。回执数与上方发布量有重叠，不能相加。
    </p>
    <div class="max-h-60 overflow-auto">
      <table class="w-full whitespace-nowrap text-right text-xs tabular-nums">
        <thead class="sticky top-0 bg-studio-surface">
          <tr>
            <th class="py-2 text-left">回执接收日</th>
            <th v-for="(label, key) in labels" :key="key" class="px-3">{{ label }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="[date, day] in summary.days" :key="date" class="border-t border-studio-line">
            <td class="py-2 text-left">{{ date }}</td>
            <td v-for="(_, key) in labels" :key="key" class="px-3">{{ format(day.get(key) ?? 0) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
  </details>
</template>
