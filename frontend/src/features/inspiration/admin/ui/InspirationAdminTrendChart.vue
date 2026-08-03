<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useResizeObserver } from "@vueuse/core";
import { BarChart, LineChart } from "echarts/charts";
import { GridComponent, LegendComponent, TooltipComponent } from "echarts/components";
import { init, use, type ECharts, type EChartsCoreOption } from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";

import type { AdminOverviewTrendPoint } from "../api";

use([BarChart, LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer]);

const props = defineProps<{
  points: AdminOverviewTrendPoint[];
  range: "24h" | "7d";
}>();

const chartHost = ref<HTMLElement | null>(null);
let chart: ECharts | null = null;

function bucketLabel(value: string | null | undefined) {
  if (!value) return "-";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return props.range === "7d"
    ? `${date.getMonth() + 1}/${date.getDate()}`
    : `${String(date.getHours()).padStart(2, "0")}:00`;
}

function renderChart() {
  if (!chartHost.value) return;
  if (!chart) chart = init(chartHost.value, undefined, { renderer: "canvas" });
  const option: EChartsCoreOption = {
    animationDuration: 260,
    color: ["#6657ff", "#3478f6"],
    grid: { top: 42, right: 18, bottom: 28, left: 48 },
    legend: {
      top: 0,
      right: 0,
      itemGap: 18,
      itemHeight: 8,
      itemWidth: 16,
      textStyle: { color: "#6f7480", fontSize: 12 },
    },
    tooltip: {
      trigger: "axis",
      confine: true,
      backgroundColor: "rgba(255,255,255,0.98)",
      borderColor: "#e7e9ee",
      borderWidth: 1,
      padding: [10, 12],
      textStyle: { color: "#242831", fontSize: 12 },
      axisPointer: { type: "line", lineStyle: { color: "#c9ccd4", type: "dashed" } },
    },
    xAxis: {
      type: "category",
      boundaryGap: true,
      data: props.points.map((point) => bucketLabel(point.bucketTime)),
      axisLine: { lineStyle: { color: "#e7e9ee" } },
      axisTick: { show: false },
      axisLabel: { color: "#8a8f99", fontSize: 12, hideOverlap: true },
    },
    yAxis: [
      {
        type: "value",
        min: 0,
        max: 100,
        axisLabel: { color: "#8a8f99", fontSize: 12, formatter: "{value}%" },
        splitLine: { lineStyle: { color: "#f0f1f4" } },
      },
      {
        type: "value",
        axisLabel: { color: "#8a8f99", fontSize: 12 },
        splitLine: { show: false },
      },
    ],
    series: [
      {
        name: "成功率",
        type: "line",
        yAxisIndex: 0,
        smooth: 0.28,
        showSymbol: false,
        lineStyle: { width: 2.5 },
        data: props.points.map((point) => point.successRate ?? 0),
      },
      {
        name: "执行量",
        type: "bar",
        yAxisIndex: 1,
        barMaxWidth: 18,
        itemStyle: { borderRadius: [4, 4, 0, 0], opacity: 0.72 },
        data: props.points.map((point) => point.completedRunCount || 0),
      },
    ],
  };
  chart.setOption(option, true);
}

onMounted(() => {
  void nextTick(renderChart);
});

watch(() => [props.points, props.range], () => void nextTick(renderChart), { deep: true });
useResizeObserver(chartHost, () => chart?.resize());

onBeforeUnmount(() => {
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <div ref="chartHost" class="admin-overview-chart" role="img" aria-label="采集成功率与执行量趋势图"></div>
</template>

<style scoped>
.admin-overview-chart {
  width: 100%;
  height: 286px;
}
</style>
