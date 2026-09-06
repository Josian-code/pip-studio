<script setup lang="ts">
import type { EchartsUIType, ECOption } from '@vben/plugins/echarts';
import type { AdminHotspotTrend } from '#/features/inspiration/api';
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { EchartsUI, useEcharts } from '@vben/plugins/echarts';
import { Button, Empty, Segmented, Spin } from 'ant-design-vue';
import { getAdminHotspotTrend } from '#/features/inspiration/api';
import { formatAdminTime } from '#/features/inspiration/model';

const props = defineProps<{ hotspotId: number; channelKey?: string }>();
const range = ref('24h');
const trend = ref<AdminHotspotTrend | null>(null);
const loading = ref(false);
const error = ref('');
const chart = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chart);
let requestId = 0;
const option = computed<ECOption>(() => ({
  animation: false,
  color: ['#1677ff', '#389e0d'],
  legend: {
    bottom: 0,
    data: ['全局热度', props.channelKey ? '渠道排名' : '全局排名'],
  },
  grid: { left: 12, right: 20, top: 40, bottom: 44, containLabel: true },
  tooltip: { trigger: 'axis', confine: true },
  xAxis: {
    type: 'category',
    data:
      trend.value?.points.map((point) => formatAdminTime(point.capturedAt)) ||
      [],
    axisLabel: {
      hideOverlap: true,
      formatter: (value: string) =>
        range.value === '7d' ? value.slice(5) : value.slice(11),
    },
  },
  yAxis: [
    { type: 'value', min: 0, max: 100, name: '热度' },
    {
      type: 'value',
      min: 1,
      inverse: true,
      minInterval: 1,
      name: '排名',
      nameLocation: 'start',
      splitLine: { show: false },
    },
  ],
  series: [
    {
      name: '全局热度',
      type: 'line',
      showSymbol: true,
      connectNulls: false,
      data: trend.value?.points.map((point) => point.heatScore ?? null) || [],
    },
    {
      name: props.channelKey ? '渠道排名' : '全局排名',
      type: 'line',
      yAxisIndex: 1,
      showSymbol: false,
      connectNulls: false,
      data: trend.value?.points.map((point) => point.heatRankNo ?? null) || [],
    },
  ],
}));
async function load() {
  const request = ++requestId;
  loading.value = true;
  error.value = '';
  try {
    const response = await getAdminHotspotTrend(
      props.hotspotId,
      range.value,
      props.channelKey,
    );
    if (request !== requestId) return;
    trend.value = response;
    await nextTick();
    await renderEcharts(option.value);
  } catch (reason) {
    if (request === requestId)
      error.value = reason instanceof Error ? reason.message : '趋势加载失败';
  } finally {
    if (request === requestId) loading.value = false;
  }
}
watch(() => [props.hotspotId, props.channelKey, range.value], load, {
  immediate: true,
});
onBeforeUnmount(() => requestId++);
</script>

<template>
  <section aria-label="热度趋势" class="min-w-0 bg-background p-4 sm:p-6">
    <div class="mb-4 flex flex-wrap items-center justify-between gap-4">
      <h2 class="m-0 text-base font-semibold">热度趋势</h2>
      <Segmented
        v-model:value="range"
        :options="[
          { label: '6 小时', value: '6h' },
          { label: '24 小时', value: '24h' },
          { label: '7 天', value: '7d' },
        ]"
      />
    </div>
    <p v-if="error" role="alert" class="text-sm text-red-600">
      {{ error }}<Button type="link" @click="load">重试</Button>
    </p>
    <Spin :spinning="loading">
      <EchartsUI v-if="trend?.points.length" ref="chart" height="320px" />
      <Empty v-else description="当前时间范围没有趋势观测" />
    </Spin>
  </section>
</template>
