<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useResizeObserver } from "@vueuse/core";
import { PieChart } from "echarts/charts";
import { TooltipComponent } from "echarts/components";
import { init, use, type ECharts, type EChartsCoreOption } from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";

import type { AdminOverviewBreakdown } from "../api";
import { formatCount, labelOf } from "../model";

use([PieChart, TooltipComponent, CanvasRenderer]);

const props = defineProps<{
  items: AdminOverviewBreakdown[];
}>();

const chartColors = ["#6657ff", "#3478f6", "#25a56a", "#d78b2d", "#8a8f99"];
const chartHost = ref<HTMLElement | null>(null);
let chart: ECharts | null = null;

const total = computed(() => props.items.reduce((sum, item) => sum + Number(item.channelCount || 0), 0));

const legendItems = computed(() => props.items.map((item, index) => {
  const count = Number(item.channelCount || 0);
  const percent = total.value > 0 ? (count * 100) / total.value : 0;
  return {
    key: `${item.dimension}-${item.segment}`,
    name: labelOf(item.segment),
    count,
    percent,
    color: chartColors[index % chartColors.length],
    indicatorWidth: percent > 0 ? Math.max(percent, 1.5) : 0,
  };
}));

function renderChart() {
  if (!chartHost.value) return;
  if (!chart) chart = init(chartHost.value, undefined, { renderer: "canvas" });
  const option: EChartsCoreOption = {
    animationDuration: 260,
    color: chartColors,
    tooltip: {
      trigger: "item",
      confine: true,
      backgroundColor: "rgba(255,255,255,0.98)",
      borderColor: "#e7e9ee",
      borderWidth: 1,
      padding: [10, 12],
      textStyle: { color: "#242831", fontSize: 12 },
      formatter: "{b}<br/>{c} 个 · {d}%",
    },
    series: [
      {
        name: "渠道结构",
        type: "pie",
        radius: ["56%", "76%"],
        center: ["50%", "50%"],
        avoidLabelOverlap: true,
        label: { show: false },
        labelLine: { show: false },
        itemStyle: { borderColor: "#ffffff", borderWidth: 3, borderRadius: 4 },
        emphasis: { scale: true, scaleSize: 5 },
        data: props.items.map((item) => ({ name: labelOf(item.segment), value: item.channelCount || 0 })),
      },
    ],
  };
  chart.setOption(option, true);
}

function highlightSegment(index: number) {
  chart?.dispatchAction({ type: "downplay", seriesIndex: 0 });
  chart?.dispatchAction({ type: "highlight", seriesIndex: 0, dataIndex: index });
}

function clearHighlight() {
  chart?.dispatchAction({ type: "downplay", seriesIndex: 0 });
}

onMounted(() => void nextTick(renderChart));
watch(() => props.items, () => void nextTick(renderChart), { deep: true });
useResizeObserver(chartHost, () => chart?.resize());

onBeforeUnmount(() => {
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <div class="admin-overview-structure">
    <div class="admin-overview-chart-stage">
      <div ref="chartHost" class="admin-overview-chart" role="img" aria-label="渠道结构图"></div>
      <div class="admin-overview-chart-center" aria-hidden="true">
        <strong>{{ formatCount(total) }}</strong>
        <span>渠道</span>
      </div>
    </div>

    <div class="admin-overview-structure-legend" aria-label="渠道结构指标">
      <button
        v-for="(item, index) in legendItems"
        :key="item.key"
        type="button"
        :aria-label="`${item.name}，${formatCount(item.count)} 个渠道，占比 ${item.percent.toFixed(2)}%`"
        @mouseenter="highlightSegment(index)"
        @mouseleave="clearHighlight"
        @focus="highlightSegment(index)"
        @blur="clearHighlight"
      >
        <span class="admin-overview-legend-head">
          <span class="admin-overview-legend-name"><i :style="{ backgroundColor: item.color }"></i>{{ item.name }}</span>
          <strong>{{ item.percent.toFixed(2) }}%</strong>
        </span>
        <span class="admin-overview-legend-meta">{{ formatCount(item.count) }} 个渠道</span>
        <span class="admin-overview-legend-track"><i :style="{ width: `${item.indicatorWidth}%`, backgroundColor: item.color }"></i></span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.admin-overview-structure {
  min-height: 286px;
  display: grid;
  grid-template-columns: minmax(230px, 0.92fr) minmax(220px, 1.08fr);
  align-items: center;
  gap: 24px;
}

.admin-overview-chart-stage {
  position: relative;
  width: 100%;
  height: 286px;
}

.admin-overview-chart {
  width: 100%;
  height: 100%;
}

.admin-overview-chart-center {
  position: absolute;
  top: 50%;
  left: 50%;
  display: grid;
  justify-items: center;
  gap: 4px;
  pointer-events: none;
  transform: translate(-50%, -50%);
}

.admin-overview-chart-center strong {
  color: #242831;
  font-size: 28px;
  font-weight: 700;
  line-height: 36px;
}

.admin-overview-chart-center span {
  color: #8a8f99;
  font-size: 12px;
  line-height: 18px;
}

.admin-overview-structure-legend {
  min-width: 0;
  display: grid;
}

.admin-overview-structure-legend button {
  min-width: 0;
  display: grid;
  gap: 5px;
  padding: 11px 0;
  border: 0;
  border-bottom: 1px solid #eceef2;
  background: transparent;
  text-align: left;
  cursor: default;
}

.admin-overview-structure-legend button:last-child {
  border-bottom: 0;
}

.admin-overview-structure-legend button:focus-visible {
  outline: 2px solid rgba(102, 87, 255, 0.24);
  outline-offset: 3px;
}

.admin-overview-legend-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.admin-overview-legend-name {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  color: #4d525c;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
}

.admin-overview-legend-name i {
  width: 8px;
  height: 8px;
  flex: 0 0 auto;
  border-radius: 2px;
}

.admin-overview-legend-head strong {
  color: #343740;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.admin-overview-legend-meta {
  color: #8a8f99;
  font-size: 12px;
  line-height: 16px;
}

.admin-overview-legend-track {
  height: 3px;
  overflow: hidden;
  border-radius: 999px;
  background: #eff0f3;
}

.admin-overview-legend-track i {
  height: 100%;
  display: block;
  border-radius: inherit;
  transition: width 260ms ease;
}

@media (max-width: 620px) {
  .admin-overview-structure {
    grid-template-columns: 1fr;
    gap: 4px;
  }

  .admin-overview-chart-stage {
    height: 240px;
  }
}
</style>
