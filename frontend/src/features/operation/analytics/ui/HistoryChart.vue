<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from "vue";
import { init, use, type ECharts } from "echarts/core";
import { LineChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { CanvasRenderer } from "echarts/renderers";
import { chartData, format } from "../lib/analytics";
import type { Metric, Point } from "../api/analytics.api";

use([LineChart, GridComponent, TooltipComponent, CanvasRenderer]);
const props = defineProps<{ points: Point[]; metric: Metric; label: string }>();
const root = ref<HTMLDivElement>();
let chart: ECharts | undefined;
let observer: ResizeObserver | undefined;
function render() {
  if (!chart || !root.value) return;
  const color = getComputedStyle(root.value);
  const tone = (name: string) => color.getPropertyValue("--studio-ui-" + name).trim();
  const values = chartData(props.points, props.metric);
  chart.setOption(
    {
      useUTC: true,
      animation: false,
      grid: { left: 8, top: 16, right: 22, bottom: 8, containLabel: true },
      tooltip: {
        trigger: "item",
        renderMode: "richText",
        confine: true,
        formatter: ({ value }: { value: [number, number] }) =>
          new Date(value[0]).toISOString().slice(0, 10) + "  " + props.label + "  " + format(value[1]),
      },
      xAxis: {
        type: "time",
        splitNumber: 4,
        axisLine: { lineStyle: { color: tone("lineStrong") } },
        axisLabel: {
          color: tone("secondary"),
          hideOverlap: true,
          formatter: (n: number) => new Date(n).toISOString().slice(5, 10),
        },
      },
      yAxis: {
        type: "value",
        minInterval: 1,
        splitNumber: 3,
        axisLabel: { color: tone("secondary") },
        splitLine: { lineStyle: { color: tone("line") } },
      },
      series: [
        {
          type: "line",
          name: props.label,
          connectNulls: false,
          data: values,
          symbol: "circle",
          symbolSize: 7,
          itemStyle: { color: tone("blue") },
        },
      ],
    },
    true
  );
}
onMounted(() => {
  if (!root.value) return;
  chart = init(root.value);
  observer = new ResizeObserver(() => chart?.resize());
  observer.observe(root.value);
  render();
});
watch(() => [props.points, props.metric], render);
onBeforeUnmount(() => {
  observer?.disconnect();
  chart?.dispose();
});
</script>

<template>
  <div ref="root" class="h-48 w-full" role="img" :aria-label="label + '累计值趋势，详细数值见下表'" />
</template>
