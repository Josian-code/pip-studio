<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { init, use, type ECharts } from "echarts/core";
import { BarChart, LineChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { CanvasRenderer } from "echarts/renderers";
import { ChevronLeft, ChevronRight } from "lucide-vue-next";
import { AppButton } from "@/shared/ui";
import type { PublicationDay } from "../api/analytics.api";
import { shiftDay, format } from "../lib/analytics";
import { calendar, palette } from "../lib/board";

use([BarChart, LineChart, GridComponent, TooltipComponent, CanvasRenderer]);
const props = defineProps<{ rows: PublicationDay[]; end: string; days: number }>();
const emit = defineEmits<{ choose: [date: string] }>();
const offset = ref(0);
const last = computed(() => shiftDay(props.end, -offset.value));
const marks = computed(() => calendar(props.rows, last.value, props.days));
const first = computed(() => marks.value[0]?.date ?? last.value);
const highest = computed(() => Math.max(...marks.value.map((d) => d.posts)));
const root = ref<HTMLDivElement>();
let chart: ECharts | undefined;
let observer: ResizeObserver | undefined;

function draw() {
  if (!chart || !root.value) return;
  const colors = getComputedStyle(root.value);
  const text = colors.getPropertyValue("--studio-ui-text-muted").trim();
  const line = colors.getPropertyValue("--studio-ui-line").trim();
  const rows = marks.value;
  const small = root.value.clientWidth < 480;
  const step = Math.ceil(rows.length / (small ? 5 : 9));
  chart.setOption(
    {
      animation: false,
      grid: { left: 4, right: 12, top: 16, bottom: 4, containLabel: true },
      tooltip: {
        trigger: "axis",
        renderMode: "richText",
        confine: true,
        backgroundColor: colors.getPropertyValue("--studio-ui-surface").trim(),
        textStyle: { color: colors.getPropertyValue("--studio-ui-text").trim() },
        axisPointer: { type: "shadow", shadowStyle: { color: "rgba(65,105,232,0.07)" } },
        formatter: (points: { dataIndex: number }[]) => {
          const row = rows[points[0]?.dataIndex ?? -1];
          return row ? row.date + "\n发布 " + format(row.posts) + " 条    稿件 " + format(row.groups) + " 组" : "";
        },
      },
      xAxis: {
        type: "category",
        data: rows.map((d) => d.date),
        axisTick: { show: false },
        axisLine: { lineStyle: { color: line } },
        axisLabel: {
          color: text,
          margin: 12,
          interval: step - 1,
          hideOverlap: true,
          formatter: (date: string) => date.slice(5).replace("-", "/"),
        },
      },
      yAxis: {
        type: "value",
        min: 0,
        minInterval: 1,
        splitNumber: 4,
        axisLabel: { color: text },
        splitLine: { lineStyle: { type: "dashed", color: line } },
      },
      series: [
        {
          type: "bar",
          name: "平台发布",
          itemStyle: { color: palette[0], borderRadius: [4, 4, 0, 0] },
          barMaxWidth: 35,
          barWidth: "57%",
          data: rows.map((row) => row.posts),
        },
        {
          type: "line",
          name: "稿件组",
          symbol: "circle",
          symbolSize: rows.length > 31 ? 3 : 6,
          lineStyle: { width: 2, color: palette[1] },
          itemStyle: { color: palette[1], borderColor: "white", borderWidth: 1 },
          data: rows.map((row) => row.groups),
        },
      ],
    },
    true
  );
}
onMounted(() => {
  if (!root.value) return;
  chart = init(root.value);
  chart.getZr().on("click", ({ offsetX, offsetY }) => {
    if (!chart?.containPixel({ gridIndex: 0 }, [offsetX, offsetY])) return;
    const index = chart.convertFromPixel({ xAxisIndex: 0 }, offsetX);
    const day = marks.value[Number(index)];
    if (day?.posts) emit("choose", day.date);
  });
  observer = new ResizeObserver(() => {
    chart?.resize();
    draw();
  });
  observer.observe(root.value);
  draw();
});
watch(
  () => [props.rows, props.days, props.end],
  () => {
    offset.value = 0;
  }
);
watch(marks, draw);
onBeforeUnmount(() => {
  observer?.disconnect();
  chart?.dispose();
});
</script>
<template>
  <section class="studio-card-base min-w-0 p-5">
    <header class="flex flex-wrap items-center justify-between gap-2">
      <h2 class="text-base font-semibold">每日发布</h2>
      <div class="flex items-center gap-4 text-xs text-studio-secondary">
        <span class="flex items-center gap-1.5"
          ><i class="size-2.5 rounded-sm" :style="{ background: palette[0] }" />平台发布</span
        >
        <span class="flex items-center gap-1.5"><i class="h-0.5 w-3" :style="{ background: palette[1] }" />稿件组</span>
      </div>
    </header>
    <div class="mt-2 flex min-h-7 flex-wrap items-center gap-2 text-xs text-studio-secondary">
      <span>{{ first }} 至 {{ last }}</span>
      <span>· 峰值 {{ highest }} 条</span>
      <div v-if="!days" class="ml-auto flex">
        <AppButton
          type="text"
          size="small"
          aria-label="前 30 天"
          :disabled="!rows[0] || first <= rows[0].date"
          :icon="ChevronLeft"
          @click="offset += 30"
        />
        <AppButton
          type="text"
          size="small"
          aria-label="后 30 天"
          :disabled="offset === 0"
          :icon="ChevronRight"
          @click="offset -= 30"
        />
      </div>
    </div>
    <div ref="root" class="h-48 w-full" role="img" aria-label="每日平台发布条数与稿件组数，点击图形查看当日作品" />
    <div class="sr-only focus-within:not-sr-only">
      <template v-for="day in marks" :key="day.date">
        <button v-if="day.posts" type="button" @click="emit('choose', day.date)">
          {{ day.date }} 发布 {{ day.posts }} 条，{{ day.groups }} 组
        </button>
      </template>
    </div>
  </section>
</template>
