import { parseApiUtcDateTime } from "@/shared/lib/dateTime";
import type { HotspotTrendSnapshot } from "../api";
import {
  formatDetailRank,
  formatDetailTime,
  formatRawMetricValue,
  trendStatusLabel,
} from "./hotspot-display";

export interface HotspotChartPoint {
  capturedAt: string;
  hitWidth: number;
  hitX: number;
  label: string;
  rankLabel: string;
  trendLabel: string;
  value: number;
  x: number;
  y: number;
}

export interface HotspotChartTick {
  label: string;
  y: number;
}

export const TREND_CHART_WIDTH = 720;
export const TREND_CHART_HEIGHT = 240;
export const TREND_CHART_PADDING = {
  bottom: 36,
  left: 58,
  right: 20,
  top: 20,
};

export function buildTrendChart(points: HotspotTrendSnapshot[]) {
  const samples = points
    .map((snapshot, index) => {
      const value = Number(snapshot.heatScore);
      const capturedAt = String(snapshot.capturedAt || "");
      return {
        capturedAt,
        index,
        rankLabel: formatDetailRank(snapshot.heatRankNo),
        sortTime: parseApiUtcDateTime(capturedAt)?.getTime() ?? index,
        trendLabel: trendStatusLabel(snapshot.trendStatus),
        value,
      };
    })
    .filter((sample) => Number.isFinite(sample.value))
    .sort((left, right) => left.sortTime - right.sortTime);
  if (!samples.length) {
    return {
      areaPath: "",
      linePath: "",
      points: [] as HotspotChartPoint[],
      ticks: [] as HotspotChartTick[],
    };
  }

  const values = samples.map((sample) => sample.value);
  const rawMin = Math.min(...values);
  const rawMax = Math.max(...values);
  const rangePadding = rawMax === rawMin ? Math.max(Math.abs(rawMax) * 0.08, 1) : 0;
  const min = rawMin - rangePadding;
  const max = rawMax + rangePadding;
  const plotWidth = TREND_CHART_WIDTH - TREND_CHART_PADDING.left - TREND_CHART_PADDING.right;
  const plotHeight = TREND_CHART_HEIGHT - TREND_CHART_PADDING.top - TREND_CHART_PADDING.bottom;
  const positionedPoints = samples.map((sample, index) => {
    const x = samples.length === 1
      ? TREND_CHART_PADDING.left + plotWidth / 2
      : TREND_CHART_PADDING.left + (index / (samples.length - 1)) * plotWidth;
    const y = TREND_CHART_PADDING.top + ((max - sample.value) / Math.max(max - min, 1)) * plotHeight;
    return {
      capturedAt: sample.capturedAt,
      label: formatDetailTime(sample.capturedAt),
      rankLabel: sample.rankLabel,
      trendLabel: sample.trendLabel,
      value: sample.value,
      x,
      y,
    };
  });
  const chartPoints: HotspotChartPoint[] = positionedPoints.map((point, index, allPoints) => {
    const previousPoint = allPoints[index - 1];
    const nextPoint = allPoints[index + 1];
    const hitX = previousPoint
      ? (previousPoint.x + point.x) / 2
      : TREND_CHART_PADDING.left;
    const hitRight = nextPoint
      ? (point.x + nextPoint.x) / 2
      : TREND_CHART_WIDTH - TREND_CHART_PADDING.right;
    return {
      ...point,
      hitWidth: Math.max(hitRight - hitX, 8),
      hitX,
    };
  });
  const linePath = chartPoints.map((point, index) => `${index ? "L" : "M"} ${point.x} ${point.y}`).join(" ");
  const chartBottom = TREND_CHART_HEIGHT - TREND_CHART_PADDING.bottom;
  const areaPath = `${linePath} L ${chartPoints[chartPoints.length - 1]?.x || 0} ${chartBottom} L ${chartPoints[0]?.x || 0} ${chartBottom} Z`;
  const ticks: HotspotChartTick[] = [max, (max + min) / 2, min].map((value, index) => ({
    label: formatTrendMetric(value),
    y: TREND_CHART_PADDING.top + (index / 2) * plotHeight,
  }));
  return { areaPath, linePath, points: chartPoints, ticks };
}

export function formatTrendMetric(value: unknown): string {
  const number = Number(value);
  if (!Number.isFinite(number)) return "0";
  return formatRawMetricValue(Math.round(number * 100) / 100);
}
