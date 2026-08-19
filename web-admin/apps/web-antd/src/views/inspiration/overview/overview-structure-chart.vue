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

type StructureLabelLayout = {
  dy?: number;
  labelLinePoints?: number[][];
};

function labelLayout(params: StructureLabelLayout): StructureLabelLayout {
  const points = params.labelLinePoints;
  if (!points || points.length < 3) return {};

  const [anchor, elbow, end] = points as [
    [number, number],
    [number, number],
    [number, number],
  ];
  const radialX = elbow[0] - anchor[0];
  const radialY = elbow[1] - anchor[1];
  const isTopLabel = radialY < 0 && Math.abs(radialY) > Math.abs(radialX);

  if (!isTopLabel) return {};

  // ponytail: only lift the top labels; keep the anchor on the ring and the guide line short.
  const dy = -22;
  return {
    dy,
    labelLinePoints: [
      [anchor[0], anchor[1]],
      [elbow[0], elbow[1] + dy],
      [end[0], end[1] + dy],
    ],
  };
}

const option = computed<ECOption>(() => ({
  animationDuration: 280,
  animationDurationUpdate: 220,
  color: ['#1677ff', '#52c41a', '#faad14', '#722ed1', '#8c8c8c'],
  legend: {
    bottom: 28,
    left: 'center',
    itemGap: 16,
    type: 'scroll',
  },
  series: [
    {
      avoidLabelOverlap: false,
      center: ['50%', '50%'],
      data: props.items.map((item) => ({
        name: segmentLabel(item.segment),
        value: Number(item.channelCount || 0),
      })),
      emphasis: {
        label: { show: true },
        scale: true,
        scaleSize: 5,
      },
      itemStyle: {
        borderColor: '#ffffff',
        borderRadius: 3,
        borderWidth: 2,
      },
      label: {
        alignTo: 'labelLine',
        distanceToLabelLine: 8,
        fontSize: 12,
        formatter: '{b}\n{c} 个 · {d}%',
        lineHeight: 18,
        show: true,
      },
      labelLine: {
        length: 18,
        length2: 12,
        lineStyle: {
          width: 1,
        },
        show: true,
      },
      labelLayout,
      minShowLabelAngle: 2,
      name: '渠道供给结构',
      radius: ['36%', '54%'],
      startAngle: 87,
      type: 'pie',
    },
  ],
  title: {
    left: 'center',
    subtext: '渠道总数',
    subtextStyle: {
      fontSize: 12,
      lineHeight: 18,
    },
    text: formatCount(props.total),
    textStyle: {
      fontSize: 22,
      fontWeight: 600,
    },
    top: '43%',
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
  <EchartsUI ref="chartRef" height="100%" />
</template>
