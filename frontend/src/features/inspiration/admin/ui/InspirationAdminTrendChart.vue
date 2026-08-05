<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useResizeObserver } from "@vueuse/core";
import { BarChart, LineChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { init, use, type ECharts, type EChartsCoreOption } from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";

import type { AdminOverview, AdminOverviewTrendPoint } from "../api";
import { adminTrendBucketEnd, parseAdminTime } from "../model";

use([BarChart, LineChart, GridComponent, TooltipComponent, CanvasRenderer]);

const props = defineProps<{
  overview: AdminOverview;
}>();

type TrendRange = "24h" | "7d";
type TooltipParam = { dataIndex?: number };

const chartHost = ref<HTMLElement | null>(null);
let chart: ECharts | null = null;

const numberFormat = new Intl.NumberFormat("zh-CN");
const range = computed<TrendRange>(() => (props.overview.range === "7d" ? "7d" : "24h"));
const periodLabel = computed(() => (range.value === "7d" ? "7天" : "24小时"));
const points = computed(() => props.overview.trend || []);

const totals = computed(() =>
  points.value.reduce(
    (summary, item) => {
      summary.run += Number(item.runCount || 0);
      summary.scheduled += Number(item.scheduledRunCount || 0);
      summary.completed += Number(item.completedRunCount || 0);
      summary.successful += Number(item.successfulRunCount || 0);
      summary.partial += Number(item.partialRunCount || 0);
      summary.failed += Number(item.failedRunCount || 0);
      return summary;
    },
    { run: 0, scheduled: 0, completed: 0, successful: 0, partial: 0, failed: 0 }
  )
);

const triggerRunCount = computed(() =>
  (props.overview.triggerBreakdown || []).reduce((sum, item) => sum + Number(item.runCount || 0), 0)
);

const totalRunCount = computed(() => totals.value.run || totals.value.scheduled + triggerRunCount.value);
const scheduledRunCount = computed(() => totals.value.scheduled || Number(props.overview.scheduledRunCount || 0));
const otherTriggerRunCount = computed(() => Math.max(0, totalRunCount.value - scheduledRunCount.value));
const collectionSuccessRate = computed(() => rateOf(totals.value.successful, totals.value.completed));
const latestPoint = computed(() => points.value.at(-1));

const rateDelta = computed(() => {
  if (points.value.length < 2) return null;
  const middle = Math.floor(points.value.length / 2);
  const previous = aggregateRate(points.value.slice(0, middle));
  const current = aggregateRate(points.value.slice(middle));
  if (previous === null || current === null) return null;
  return current - previous;
});

const latestStatus = computed(() => {
  const rate = numberOrNull(latestPoint.value?.successRate);
  if (!latestPoint.value || Number(latestPoint.value.runCount || 0) === 0) {
    return { label: "等待新的采集调用", tone: "neutral" };
  }
  if (rate !== null && rate >= 97) return { label: "当前运行正常", tone: "good" };
  if (rate !== null && rate >= 92) return { label: "当前存在轻微波动", tone: "warn" };
  return { label: "当前需要处理", tone: "bad" };
});

function aggregateRate(rows: AdminOverviewTrendPoint[]) {
  const completed = rows.reduce((sum, item) => sum + Number(item.completedRunCount || 0), 0);
  const successful = rows.reduce((sum, item) => sum + Number(item.successfulRunCount || 0), 0);
  return rateOf(successful, completed);
}

function rateOf(numerator: number, denominator: number) {
  return denominator > 0 ? Math.min(100, Math.max(0, (numerator * 100) / denominator)) : null;
}

function numberOrNull(value: number | null | undefined) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return null;
  return Number(value);
}

function formatNumber(value: unknown) {
  return numberFormat.format(Math.max(0, Number(value || 0)));
}

function formatPercent(value: number | null | undefined) {
  const number = numberOrNull(value);
  return number === null ? "暂无记录" : `${number.toFixed(1)}%`;
}

function formatDelta(value: number | null) {
  if (value === null) return "";
  return `${value >= 0 ? "+" : ""}${value.toFixed(1)}%`;
}

function formatBucketLabel(value: string | null | undefined) {
  const date = adminTrendBucketEnd(value, range.value);
  if (!date) return "-";
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  const hour = String(date.getHours()).padStart(2, "0");
  const minute = String(date.getMinutes()).padStart(2, "0");
  return range.value === "7d" ? `${month}/${day} ${hour}:00` : `${hour}:${minute}`;
}

function formatBucketRange(value: string | null | undefined) {
  const start = parseAdminTime(value);
  const end = adminTrendBucketEnd(value, range.value);
  if (!start || !end) return "时间未记录";
  const time = (date: Date) =>
    `${String(date.getHours()).padStart(2, "0")}:${String(date.getMinutes()).padStart(2, "0")}`;
  if (range.value === "7d") {
    return `${String(start.getMonth() + 1).padStart(2, "0")}月${String(start.getDate()).padStart(2, "0")}日 ${time(start)} - ${time(end)}`;
  }
  return `${time(start)} - ${time(end)}`;
}

function tooltipRows(row: AdminOverviewTrendPoint) {
  const runCount = Number(row.runCount || 0);
  const scheduled = Number(row.scheduledRunCount || 0);
  const rate = formatPercent(row.successRate);
  return [
    ["调用总量", `${formatNumber(runCount)} 次`, ""],
    ["成功 / 部分完成", `${formatNumber(row.successfulRunCount)} / ${formatNumber(row.partialRunCount)}`, "#3978e6"],
    ["失败 / 超时", formatNumber(row.failedRunCount), "#d55757"],
    [
      "采集成功率",
      rate,
      numberOrNull(row.successRate) !== null && Number(row.successRate) < 92 ? "#d55757" : "#23855b",
    ],
    ["内容更新", `${formatNumber(row.contentUpdatedCount)} 条`, ""],
    [
      "触发构成",
      `定时 ${formatNumber(scheduled)} · 其他 ${formatNumber(Math.max(0, runCount - scheduled))}`,
      "#555c68",
    ],
  ];
}

function renderChart() {
  if (!chartHost.value) return;
  if (!chart) chart = init(chartHost.value, undefined, { renderer: "canvas" });
  const rows = points.value;
  const option: EChartsCoreOption = {
    animationDuration: 260,
    grid: { top: 16, right: 50, bottom: 34, left: 48 },
    tooltip: {
      trigger: "axis",
      confine: true,
      backgroundColor: "rgba(255,255,255,0.98)",
      borderColor: "#e2e5ea",
      borderWidth: 1,
      padding: [10, 12],
      textStyle: { color: "#303640", fontSize: 12 },
      extraCssText: "box-shadow:0 10px 26px rgba(31,35,42,.12);border-radius:8px;",
      axisPointer: { type: "shadow", shadowStyle: { color: "rgba(57,120,230,.045)" } },
      formatter(params: unknown) {
        const first = (Array.isArray(params) ? params[0] : params) as TooltipParam | undefined;
        const row = rows[first?.dataIndex ?? -1];
        if (!row) return "";
        const detail = tooltipRows(row)
          .map(
            ([label, value, color]) =>
              `<span style="color:#7b818d">${label}</span><strong style="text-align:right;color:${color || "#303640"}">${value}</strong>`
          )
          .join("");
        return `<div style="min-width:232px;font-weight:600;margin-bottom:7px;color:#242831">${formatBucketRange(row.bucketTime)}</div><div style="display:grid;grid-template-columns:auto auto;gap:4px 20px;line-height:18px">${detail}</div>`;
      },
    },
    xAxis: {
      type: "category",
      data: rows.map((item) => formatBucketLabel(item.bucketTime)),
      axisLine: { lineStyle: { color: "#e4e7ec" } },
      axisTick: { show: false },
      axisLabel: {
        color: "#8b929e",
        fontSize: 12,
        interval: range.value === "7d" ? 3 : 7,
        hideOverlap: true,
      },
    },
    yAxis: [
      {
        type: "value",
        min: 0,
        minInterval: 1,
        axisLabel: { color: "#8b929e", fontSize: 12 },
        splitLine: { lineStyle: { color: "#f0f1f4" } },
      },
      {
        type: "value",
        min: 0,
        max: 100,
        interval: 25,
        axisLabel: { color: "#8b929e", fontSize: 12, formatter: "{value}%" },
        splitLine: { show: false },
      },
    ],
    series: [
      {
        name: "成功",
        type: "bar",
        stack: "result",
        barMaxWidth: range.value === "7d" ? 14 : 8,
        itemStyle: { color: "#4b83e7", opacity: 0.9 },
        data: rows.map((item) => Number(item.successfulRunCount || 0)),
      },
      {
        name: "部分完成",
        type: "bar",
        stack: "result",
        barMaxWidth: range.value === "7d" ? 14 : 8,
        itemStyle: { color: "#dda23e" },
        data: rows.map((item) => Number(item.partialRunCount || 0)),
      },
      {
        name: "失败 / 超时",
        type: "bar",
        stack: "result",
        barMaxWidth: range.value === "7d" ? 14 : 8,
        itemStyle: { color: "#d75a5a", borderRadius: [2, 2, 0, 0] },
        data: rows.map((item) => Number(item.failedRunCount || 0)),
      },
      {
        name: "成功率",
        type: "line",
        yAxisIndex: 1,
        showSymbol: false,
        connectNulls: false,
        smooth: 0.2,
        lineStyle: { color: "#4d5969", width: 2.2 },
        emphasis: { lineStyle: { width: 2.8 } },
        data: rows.map((item) => numberOrNull(item.successRate)),
        z: 20,
      },
    ],
  };
  chart.setOption(option, true);
}

onMounted(() => void nextTick(renderChart));
watch(
  () => props.overview,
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
  <div class="collection-panel-body">
    <div class="collection-summary" aria-label="采集运行摘要">
      <div class="collection-metric">
        <span>{{ periodLabel }}调用量</span>
        <strong>{{ formatNumber(totalRunCount) }}</strong>
        <small
          >定时调度 {{ formatNumber(scheduledRunCount) }} · 其他触发 {{ formatNumber(otherTriggerRunCount) }}</small
        >
      </div>
      <div class="collection-metric">
        <span class="collection-metric-head">
          <span>{{ periodLabel }}成功率</span>
          <small v-if="rateDelta !== null" :class="{ down: rateDelta < 0 }">{{ formatDelta(rateDelta) }}</small>
        </span>
        <strong class="good">{{ formatPercent(collectionSuccessRate) }}</strong>
        <small>
          成功 {{ formatNumber(totals.successful) }} · 部分 {{ formatNumber(totals.partial) }} · 失败
          {{ formatNumber(totals.failed) }}
        </small>
      </div>
      <div class="collection-metric">
        <span>当前调度积压</span>
        <strong class="warn">{{ formatNumber(overview.currentBacklogCount) }}</strong>
        <small>
          超期 {{ formatNumber(overview.overdueBacklogCount) }} · 运行中
          {{ formatNumber(overview.scheduledRunningCount) }}
        </small>
      </div>
    </div>

    <div class="collection-chart-section">
      <div class="collection-chart-toolbar">
        <div class="collection-legend" aria-label="图表图例">
          <span><i class="legend-swatch success"></i>成功</span>
          <span><i class="legend-swatch partial"></i>部分完成</span>
          <span><i class="legend-swatch failed"></i>失败 / 超时</span>
          <span><i class="legend-swatch rate"></i>成功率</span>
        </div>
        <small>{{ range === "7d" ? "每6小时汇总" : "每30分钟汇总" }}</small>
      </div>

      <div ref="chartHost" class="collection-chart" role="img" aria-label="采集运行趋势图"></div>

      <div class="collection-foot">
        <span v-if="latestPoint">
          <strong>最新窗口</strong>
          {{ formatBucketRange(latestPoint.bucketTime) }} · 调用 {{ formatNumber(latestPoint.runCount) }} · 成功
          {{ formatNumber(latestPoint.successfulRunCount) }} · 更新
          {{ formatNumber(latestPoint.contentUpdatedCount) }} 条
        </span>
        <span v-else><strong>最新窗口</strong> 暂无采集调用</span>
        <span class="collection-status" :class="`tone-${latestStatus.tone}`"><i></i>{{ latestStatus.label }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.collection-panel-body {
  min-width: 0;
}

.collection-summary {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  padding: 14px 18px 11px;
}

.collection-metric {
  min-width: 0;
  padding: 0 18px;
  border-left: 1px solid #f0f1f4;
}

.collection-metric:first-child {
  padding-left: 0;
  border-left: 0;
}

.collection-metric:last-child {
  padding-right: 0;
}

.collection-metric > span,
.collection-metric > strong,
.collection-metric > small {
  display: block;
}

.collection-metric > span {
  color: #9298a3;
  font-size: 12px;
  line-height: 16px;
}

.collection-metric > strong {
  margin-top: 2px;
  color: #303640;
  font-size: 20px;
  font-weight: 700;
  line-height: 28px;
}

.collection-metric > strong.good {
  color: #23855b;
}

.collection-metric > strong.warn {
  color: #bd731b;
}

.collection-metric > small {
  margin-top: 1px;
  overflow: hidden;
  color: #969ca7;
  font-size: 12px;
  line-height: 16px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.collection-metric-head {
  display: flex !important;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.collection-metric-head small {
  color: #23855b;
  font-size: 12px;
  font-weight: 600;
  line-height: 16px;
}

.collection-metric-head small.down {
  color: #d55757;
}

.collection-chart-section {
  border-top: 1px solid #f0f1f4;
}

.collection-chart-toolbar {
  display: flex;
  min-height: 38px;
  padding: 8px 18px 0;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.collection-chart-toolbar > small {
  color: #969ca7;
  font-size: 12px;
  line-height: 16px;
  white-space: nowrap;
}

.collection-legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  color: #737a86;
  font-size: 12px;
  line-height: 16px;
}

.collection-legend > span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}

.legend-swatch {
  width: 13px;
  height: 7px;
  border-radius: 2px;
}

.legend-swatch.success {
  background: #4b83e7;
}

.legend-swatch.partial {
  background: #dda23e;
}

.legend-swatch.failed {
  background: #d75a5a;
}

.legend-swatch.rate {
  width: 16px;
  height: 0;
  border-top: 2px solid #4d5969;
  border-radius: 0;
}

.collection-chart {
  width: 100%;
  height: 270px;
}

.collection-foot {
  display: flex;
  min-height: 44px;
  margin: 0 18px;
  padding: 9px 0 11px;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  border-top: 1px solid #f0f1f4;
  color: #737a86;
  font-size: 12px;
  line-height: 18px;
}

.collection-foot strong {
  color: #454b56;
  font-weight: 600;
}

.collection-status {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 7px;
  color: #757c87;
  white-space: nowrap;
}

.collection-status i {
  width: 7px;
  height: 7px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: currentColor;
  box-shadow: 0 0 0 3px rgb(117 124 135 / 10%);
}

.collection-status.tone-good {
  color: #23855b;
}

.collection-status.tone-good i {
  box-shadow: 0 0 0 3px rgb(35 133 91 / 10%);
}

.collection-status.tone-warn {
  color: #d08a28;
}

.collection-status.tone-warn i {
  box-shadow: 0 0 0 3px rgb(208 138 40 / 11%);
}

.collection-status.tone-bad {
  color: #d55757;
}

.collection-status.tone-bad i {
  box-shadow: 0 0 0 3px rgb(213 87 87 / 11%);
}

@media (max-width: 760px) {
  .collection-summary {
    grid-template-columns: 1fr;
  }

  .collection-metric {
    padding: 12px 0;
    border-top: 1px solid #f0f1f4;
    border-left: 0;
  }

  .collection-metric:first-child {
    padding-top: 0;
    border-top: 0;
  }
}

@media (max-width: 520px) {
  .collection-chart-toolbar,
  .collection-foot {
    display: block;
  }

  .collection-chart-toolbar > small,
  .collection-status {
    display: block;
    margin-top: 7px;
  }

  .collection-chart {
    height: 248px;
  }
}
</style>
