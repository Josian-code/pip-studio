<script setup lang="ts">
import type { PublishStatistics } from '../api/publish-account-admin.api';
import { Card, Statistic, Tooltip } from 'ant-design-vue';
import { formatDateTime } from '@vben/utils';
import { computed } from 'vue';
const props = withDefaults(
  defineProps<{ statistics: PublishStatistics | null; compact?: boolean }>(),
  { compact: false },
);
const counts = computed(() => {
  const value = props.statistics;
  return [
    {
      label: '发布作品',
      value: value?.packageCount,
      help: '按发布包计数，含尚未投递的作品；重复尝试不增加作品数。',
    },
    {
      label: '已公开',
      value: value?.publicCount,
      help: '仅统计有正式平台公开回执的作品。',
    },
    {
      label: '已存草稿',
      value: value?.draftSavedCount,
      help: '已保存至平台草稿箱，尚不代表公开。',
    },
    {
      label: '平台处理中',
      value: (value?.acceptedCount || 0) + (value?.underReviewCount || 0),
      help: `平台已受理 ${value?.acceptedCount || 0}，审核中 ${value?.underReviewCount || 0}。`,
    },
    {
      label: '投递失败',
      value: value?.failedCount,
      help: '该作品最近投递的明确失败结果。',
    },
    {
      label: '结果未知',
      value: value?.unknownCount,
      help: '最近投递尚无可靠结果，需要核对。',
    },
  ];
});
</script>
<template>
  <span v-if="!statistics" class="text-sm text-muted-foreground"
    >发布统计暂不可用</span
  >
  <div v-else-if="compact" class="grid grid-cols-2 gap-x-3 gap-y-1 text-xs">
    <span v-for="item in counts" :key="item.label"
      >{{ item.label }} {{ item.value }}</span
    >
  </div>
  <section v-else>
    <div class="grid grid-cols-2 gap-3 lg:grid-cols-3 xl:grid-cols-6">
      <Card v-for="item in counts" :key="item.label" size="small"
        ><Statistic :value="item.value"
          ><template #title
            ><Tooltip :title="item.help"
              ><span>{{ item.label }}</span></Tooltip
            ></template
          ></Statistic
        ></Card
      >
    </div>
    <p class="mt-3 text-xs text-muted-foreground">
      累计投递 {{ statistics.attemptCount }} 次<span
        v-if="statistics.lastAttemptTime"
      >
        · 最近投递 {{ formatDateTime(statistics.lastAttemptTime) }}</span
      >
    </p>
  </section>
</template>
