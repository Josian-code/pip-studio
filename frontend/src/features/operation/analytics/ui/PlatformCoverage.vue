<script setup lang="ts">
import { computed, ref } from "vue";
import { findPlatformEntry, PlatformAvatar } from "@/entities/platform";
import { AppDrawer, AppInput, AppSelect } from "@/shared/ui";
import type { Account } from "../api/analytics.api";
import { platformCoverage, sourceLabels } from "../lib/platformCoverage";

const props = defineProps<{ accounts: Account[] }>();
defineEmits<{ close: [] }>();
const search = ref("");
const filter = ref("");
const rows = computed(() => platformCoverage(props.accounts));
const options = computed(() => [
  { value: "", label: "全部平台（" + rows.value.length + "）" },
  ...Object.entries(sourceLabels).map(([value, label]) => ({
    value,
    label: label + "（" + rows.value.filter((row) => row.source === value).length + "）",
  })),
]);
const filtered = computed(() => {
  const keyword = search.value.trim().toLowerCase();
  return rows.value.filter(
    (item) =>
      (!filter.value || filter.value === item.source) &&
      [item.name, item.key, item.channel, item.detail].some((value) => value.toLowerCase().includes(keyword))
  );
});
</script>
<template>
  <AppDrawer open title="平台数据能力" width="min(790px,100vw)" class="sm:max-w-none" @close="$emit('close')">
    <div class="space-y-2 rounded-studioMd bg-studio-muted p-4 text-sm leading-6">
      <p class="font-medium">本站发布由回执核对，阅读和互动目前需补录或导入。</p>
      <p class="text-xs leading-5 text-studio-secondary">
        Telegram
        可核对频道发送。存草稿、网页和客户端交接无法确认最终发布。下表按代码中的渠道整理，实际开放情况以发布页为准。接口和报表示例仅供评估，尚未自动同步。
      </p>
    </div>
    <div class="sticky top-0 z-10 grid grid-cols-1 gap-2 bg-studio-surface py-4 sm:grid-cols-[1fr_180px]">
      <AppInput
        v-model:value="search"
        aria-label="搜索平台或指标"
        type="search"
        placeholder="搜索平台或指标，如抖音、收藏"
      />
      <AppSelect v-model:value="filter" aria-label="数据能力筛选" :options="options" />
    </div>
    <p v-if="!filtered.length" class="py-12 text-center text-sm text-studio-secondary">
      没有匹配的平台，试试其他关键词或筛选条件。
    </p>
    <ul class="divide-y divide-studio-line">
      <li v-for="row in filtered" :key="row.key" class="grid items-start gap-2 py-4 text-sm sm:grid-cols-[168px_1fr]">
        <div class="flex items-center gap-3">
          <PlatformAvatar :name="row.name" :src="findPlatformEntry(row.key)?.logoSrc" />
          <div class="min-w-0">
            <p class="break-words font-medium">{{ row.name }}</p>
            <p class="mt-1 text-xs text-studio-secondary">{{ row.channel }}</p>
          </div>
        </div>
        <div class="space-y-1">
          <p class="text-xs font-medium" :class="row.source === 'sent' ? 'text-studio-blue' : 'text-studio-secondary'">
            {{ sourceLabels[row.source] }}
          </p>
          <p class="leading-6">{{ row.detail }}</p>
        </div>
      </li>
    </ul>
  </AppDrawer>
</template>
