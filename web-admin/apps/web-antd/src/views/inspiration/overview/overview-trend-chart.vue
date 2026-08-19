<script setup lang="ts">
import type { EchartsUIType, ECOption } from '@vben/plugins/echarts';

import type { AdminOverview } from '#/features/inspiration/api';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { parseAdminTime } from '#/features/inspiration/model/labels';

const props = defineProps<{
  overview: AdminOverview;
}>();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

function formatBucket(value: unknown) {
  const date = parseAdminTime(value);
  if (!date) return '未记录';
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  const hour = String(date.getHours()).padStart(2, '0');
  const minute = String(date.getMinutes()).padStart(2, '0');
  return props.overview.range === '7d'
    ? `${month}-${day} ${hour}:00`
    : `${hour}:${minute}`;
}

const option = computed<ECOption>(() => {
  const rows = props.overview.trend || [];
  const emptySeries = [0, 0];
  const xAxisData = rows.length
    ? rows.map((item) => formatBucket(item.bucketTime))
    : [
        formatBucket(props.overview.windowStart),
        formatBucket(props.overview.windowEnd || props.overview.asOfTime),
      ];
  return {
    animationDuration: 280,
    color: ['#1677ff', '#faad14', '#ff4d4f', '#595959'],
    grid: {
      bottom: 28,
      containLabel: true,
      left: 12,
      right: 16,
      top: 48,
    },
    legend: {
      data: ['成功', '部分完成', '失败 / 超时', '成功率'],
      left: 8,
      top: 4,
    },
    series: [
      {
        barMaxWidth: props.overview.range === '7d' ? 16 : 9,
        data: rows.length
          ? rows.map((item) => Number(item.successfulRunCount || 0))
          : emptySeries,
        emphasis: { focus: 'series' },
        name: '成功',
        stack: 'result',
        type: 'bar',
      },
      {
        barMaxWidth: props.overview.range === '7d' ? 16 : 9,
        data: rows.length
          ? rows.map((item) => Number(item.partialRunCount || 0))
          : emptySeries,
        emphasis: { focus: 'series' },
        name: '部分完成',
        stack: 'result',
        type: 'bar',
      },
      {
        barMaxWidth: props.overview.range === '7d' ? 16 : 9,
        data: rows.length
          ? rows.map((item) => Number(item.failedRunCount || 0))
          : emptySeries,
        emphasis: { focus: 'series' },
        name: '失败 / 超时',
        stack: 'result',
        type: 'bar',
      },
      {
        connectNulls: true,
        data: rows.length
          ? rows.map((item) => Number(item.successRate || 0))
          : emptySeries,
        name: '成功率',
        showSymbol: false,
        smooth: 0.2,
        type: 'line',
        yAxisIndex: 1,
      },
    ],
    tooltip: {
      confine: true,
      trigger: 'axis',
    },
    xAxis: {
      axisLabel: {
        hideOverlap: true,
        interval: props.overview.range === '7d' ? 3 : 7,
      },
      axisTick: { show: false },
      data: xAxisData,
      type: 'category',
    },
    yAxis: [
      {
        min: 0,
        minInterval: 1,
        splitLine: { show: true },
        type: 'value',
      },
      {
        axisLabel: { formatter: '{value}%' },
        interval: 25,
        max: 100,
        min: 0,
        splitLine: { show: false },
        type: 'value',
      },
    ],
  };
});

function render() {
  void renderEcharts(option.value);
}

onMounted(render);
watch(option, render, { deep: true });
</script>

<template>
  <EchartsUI ref="chartRef" height="320px" />
</template>
