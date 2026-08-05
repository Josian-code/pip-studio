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
  dimension: string;
  items: AdminOverviewBreakdown[];
  total?: number;
}>();

const chartColors = ["#6657ff", "#3478f6", "#25a56a", "#d78b2d", "#8a8f99"];
const chartHost = ref<HTMLElement | null>(null);
let chart: ECharts | null = null;

const itemTotal = computed(() => props.items.reduce((sum, item) => sum + Number(item.channelCount || 0), 0));
const total = computed(() => Math.max(0, Number(props.total ?? itemTotal.value)));

const note = computed(() => {
  if (props.dimension === "collect_mode") {
    return "按实际采集方式归类，反映 RSS、JSON、页面解析与专用适配等接入构成。";
  }
  return "按渠道能力归类，双能力渠道独立计数，不会重复计入仅热榜或仅订阅。";
});

function segmentLabel(segment: string) {
  if (props.dimension !== "collect_mode") return labelOf(segment);
  const labels: Record<string, string> = {
    rss: "RSS 订阅",
    json: "JSON 接口",
    html: "页面解析",
    adapter: "专用适配",
    worker: "采集服务",
  };
  return labels[segment] || labelOf(segment);
}

const legendItems = computed(() =>
  props.items.map((item, index) => {
    const count = Number(item.channelCount || 0);
    const percent = total.value > 0 ? (count * 100) / total.value : 0;
    return {
      key: `${item.dimension}-${item.segment}`,
      name: segmentLabel(item.segment),
      count,
      percent,
      color: chartColors[index % chartColors.length],
    };
  })
);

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
        data: props.items.map((item) => ({ name: segmentLabel(item.segment), value: item.channelCount || 0 })),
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
watch(
  () => props.items,
  () => void nextTick(renderChart),
  { deep: true }
);
useResizeObserver(chartHost, () => chart?.resize());

onBeforeUnmount(() => {
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <div class="admin-overview-structure">
    <div class="admin-overview-structure-main">
      <div class="admin-overview-chart-stage">
        <div ref="chartHost" class="admin-overview-chart" role="img" aria-label="渠道供给结构图"></div>
        <div class="admin-overview-chart-center" aria-hidden="true">
          <strong>{{ formatCount(total) }}</strong>
          <span>全部渠道</span>
        </div>
      </div>

      <div class="admin-overview-structure-legend" aria-label="渠道供给结构指标">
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
          <span class="admin-overview-legend-name">
            <i :style="{ backgroundColor: item.color }"></i>{{ item.name }}
          </span>
          <span class="admin-overview-legend-value">
            <strong>{{ formatCount(item.count) }}</strong>
            <small>{{ item.percent.toFixed(1) }}%</small>
          </span>
        </button>
        <p v-if="!legendItems.length" class="admin-overview-structure-empty">暂无结构数据</p>
      </div>
    </div>
    <p class="admin-overview-structure-note">{{ note }}</p>
  </div>
</template>

<style scoped>
.admin-overview-structure {
  container-type: inline-size;
  min-height: 390px;
  padding: 12px 18px 14px;
}

.admin-overview-structure-main {
  display: grid;
  grid-template-rows: 230px auto;
}

.admin-overview-chart-stage {
  position: relative;
  width: 100%;
  height: 230px;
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
  font-size: 24px;
  font-weight: 700;
  line-height: 32px;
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
  width: 100%;
  min-width: 0;
  display: flex;
  min-height: 38px;
  padding: 8px 0;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  border: 0;
  border-top: 1px solid #eceef2;
  background: transparent;
  text-align: left;
  cursor: default;
}

.admin-overview-structure-legend button:focus-visible {
  outline: 2px solid rgba(102, 87, 255, 0.24);
  outline-offset: 3px;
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

.admin-overview-legend-value {
  display: flex;
  flex: 0 0 auto;
  align-items: baseline;
  gap: 8px;
}

.admin-overview-legend-value strong {
  color: #343740;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.admin-overview-legend-value small {
  width: 42px;
  color: #8a8f99;
  font-size: 12px;
  line-height: 16px;
  text-align: right;
}

.admin-overview-structure-note,
.admin-overview-structure-empty {
  color: #969ca7;
  font-size: 12px;
  line-height: 18px;
  text-align: center;
}

.admin-overview-structure-note {
  margin: 2px 0 0;
}

.admin-overview-structure-empty {
  margin: 28px 0;
}

@container (min-width: 700px) {
  .admin-overview-structure {
    min-height: 274px;
  }

  .admin-overview-structure-main {
    grid-template-columns: minmax(260px, 0.9fr) minmax(260px, 1.1fr);
    grid-template-rows: 252px;
    align-items: center;
    gap: 22px;
  }

  .admin-overview-chart-stage {
    height: 252px;
  }

  .admin-overview-structure-note {
    margin-top: -2px;
  }
}

@media (max-width: 520px) {
  .admin-overview-structure {
    padding-inline: 14px;
  }
}
</style>
