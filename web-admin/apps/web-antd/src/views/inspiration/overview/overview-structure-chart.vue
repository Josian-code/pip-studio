<script setup lang="ts">
import type { EchartsUIType, ECOption } from '@vben/plugins/echarts';

import type { AdminOverviewBreakdown } from '#/features/inspiration/api';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { formatCount, labelOf } from '#/features/inspiration/model/labels';

const props = defineProps<{
  dimension: string;
  items: AdminOverviewBreakdown[];
  total: number;
}>();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

function segmentLabel(segment: string) {
  if (props.dimension !== 'collect_mode') return labelOf(segment);
  const labels: Record<string, string> = {
    adapter: '专用适配',
    html: '页面解析',
    json: 'JSON 接口',
    rss: 'RSS 订阅',
    worker: '采集服务',
  };
  return labels[segment] || labelOf(segment);
}

const option = computed<ECOption>(() => ({
  animationDuration: 280,
  color: ['#1677ff', '#52c41a', '#faad14', '#722ed1', '#8c8c8c'],
  legend: {
    bottom: 0,
    left: 'center',
    type: 'scroll',
  },
  series: [
    {
      center: ['50%', '43%'],
      data: props.items.map((item) => ({
        name: segmentLabel(item.segment),
        value: Number(item.channelCount || 0),
      })),
      emphasis: {
        label: { show: false },
        scale: true,
        scaleSize: 4,
      },
      itemStyle: {
        borderColor: '#ffffff',
        borderRadius: 4,
        borderWidth: 2,
      },
      label: { show: false },
      name: '渠道供给结构',
      radius: ['54%', '74%'],
      type: 'pie',
    },
  ],
  title: {
    left: 'center',
    subtext: '渠道总数',
    text: formatCount(props.total),
    top: '35%',
  },
  tooltip: {
    confine: true,
    formatter: '{b}<br/>{c} 个 · {d}%',
    trigger: 'item',
  },
}));

function render() {
  void renderEcharts(option.value);
}

onMounted(render);
watch(option, render, { deep: true });
</script>

<template>
  <EchartsUI ref="chartRef" height="320px" />
</template>
