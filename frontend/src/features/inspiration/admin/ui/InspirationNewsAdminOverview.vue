<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, type Component } from "vue";
import {
  Activity,
  ArrowRight,
  Building2,
  CircleAlert,
  CircleHelp,
  Clock3,
  Layers3,
  Plus,
  RefreshCw,
} from "lucide-vue-next";
import { useRouter } from "vue-router";

import {
  AppAlert,
  AppButton,
  AppCard,
  AppDataTable,
  AppSelect,
  AppSegmented,
  AppTag,
  AppTooltip,
  type AppDataTableColumn,
} from "@/shared/ui";
import {
  getAdminOverview,
  listAdminDependencies,
  listAdminIssues,
  type AdminDependency,
  type AdminIssue,
  type AdminOverview,
} from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";
import InspirationAdminStructureChart from "./InspirationAdminStructureChart.vue";
import InspirationAdminTrendChart from "./InspirationAdminTrendChart.vue";

type OverviewRange = "24h" | "7d";
type CollectionScope = "all" | "hotlist" | "subscription";
type SummaryTone = "blue" | "green" | "orange" | "purple";

type SummaryMetric = {
  label: string;
  tone?: SummaryTone | undefined;
  value: string;
};

type SummaryCard = {
  corner: string;
  cornerIcon?: Component | undefined;
  cornerTone?: "good" | "positive" | "warning" | "neutral" | undefined;
  icon: Component;
  key: string;
  label: string;
  primaryTone?: SummaryTone | undefined;
  sideMetrics: SummaryMetric[];
  statusDot?: boolean | undefined;
  tone: SummaryTone;
  unit: string;
  value: string;
};

const overview = ref<AdminOverview | null>(null);
const runtimeIssues = ref<AdminIssue[]>([]);
const runtimeIssueTotal = ref(0);
const governanceIssues = ref<AdminIssue[]>([]);
const governanceIssueTotal = ref(0);
const dependencies = ref<AdminDependency[]>([]);
const range = ref<OverviewRange>("24h");
const collectionScope = ref<CollectionScope>("all");
const structureDimension = ref("capability");
const loading = ref(true);
const refreshing = ref(false);
const error = ref("");
let requestId = 0;
let refreshTimer: number | undefined;
const router = useRouter();

const rangeOptions = [
  { label: "最近24小时", value: "24h" },
  { label: "最近7天", value: "7d" },
];

const collectionScopeOptions = [
  { label: "全部", value: "all" },
  { label: "热榜", value: "hotlist" },
  { label: "活跃订阅", value: "subscription" },
];

const collectionScopeLabel = computed(() => {
  if (collectionScope.value === "hotlist") return "热榜渠道";
  if (collectionScope.value === "subscription") return "活跃订阅渠道";
  return "全部渠道";
});

const structureOptions = [
  { label: "能力结构", value: "capability" },
  { label: "采集方式", value: "collect_mode" },
];

const issueColumns: AppDataTableColumn[] = [
  { key: "severity", title: "级别", width: 72 },
  { key: "objectName", title: "对象", minWidth: 190 },
  { key: "issueType", title: "问题", width: 140 },
  { key: "reasonSummary", title: "影响与原因", minWidth: 290 },
  { key: "lastDetectedTime", title: "最近发现", width: 150 },
  { key: "action", title: "操作", width: 60, align: "right" },
];

const summaryCards = computed<SummaryCard[]>(() => {
  const value = overview.value;
  const rangeLabel = range.value === "7d" ? "7天" : "24小时";
  const successRate = Number(value?.successRate);
  const collectionStatus =
    !Number.isFinite(successRate) || value?.successRate === null || value?.successRate === undefined
      ? { label: "尚无采集", tone: "neutral" as const }
      : successRate >= 95
        ? { label: "运行正常", tone: "good" as const }
        : successRate >= 90
          ? { label: "轻微波动", tone: "warning" as const }
          : { label: "需要处理", tone: "warning" as const };
  return [
    {
      key: "platform",
      label: "平台覆盖",
      icon: Building2,
      tone: "blue",
      value: formatCount(value?.platformCount),
      unit: "平台总数",
      corner: `${rangeLabel} +${formatCount(value?.platformNewCount)}`,
      cornerIcon: Plus,
      cornerTone: "positive",
      sideMetrics: [
        { label: "热榜平台", value: formatCount(value?.hotlistPlatformCount) },
        { label: "可用热榜", value: formatCount(value?.availableHotlistPlatformCount), tone: "green" },
      ],
    },
    {
      key: "channel",
      label: "渠道供给",
      icon: Layers3,
      tone: "purple",
      value: formatCount(value?.availableChannelCount),
      unit: "可用渠道",
      corner: `${rangeLabel} +${formatCount(value?.channelNewCount)}`,
      cornerIcon: Plus,
      cornerTone: "positive",
      sideMetrics: [
        { label: "渠道总数", value: formatCount(value?.channelCount) },
        { label: "可订阅", value: formatCount(value?.availableSubscriptionChannelCount) },
      ],
    },
    {
      key: "collection",
      label: "采集健康",
      icon: Activity,
      tone: "green",
      value: formatPercent(value?.successRate),
      unit: "采集成功率",
      primaryTone: "green",
      corner: collectionStatus.label,
      cornerTone: collectionStatus.tone,
      statusDot: true,
      sideMetrics: [
        { label: "失败 / 超时", value: formatCount(value?.failedRunCount), tone: "orange" },
        { label: "当前积压", value: formatCount(value?.currentBacklogCount) },
      ],
    },
    {
      key: "problem",
      label: "服务风险",
      icon: CircleAlert,
      tone: "orange",
      value: formatCount(value?.abnormalChannelCount),
      unit: "影响前台的渠道",
      primaryTone: "orange",
      corner: `${rangeLabel} +${formatCount(value?.newIssueCount)}`,
      cornerTone: "warning",
      sideMetrics: [
        { label: "采集阻断", value: formatCount(value?.runtimeIncidentCount), tone: "orange" },
        { label: "人工介入", value: formatCount(value?.manualRequiredChannelCount) },
      ],
    },
  ];
});

const visibleBreakdown = computed(() =>
  (overview.value?.channelBreakdown || []).filter((item) => item.dimension === structureDimension.value)
);

const dependencySummary = computed(() => {
  const healthy = dependencies.value.filter(
    (item) => item.enabled && ["healthy", "ready"].includes(String(item.status))
  ).length;
  const degraded = dependencies.value.filter(
    (item) => item.enabled && !["healthy", "ready"].includes(String(item.status))
  ).length;
  const disabled = dependencies.value.filter((item) => !item.enabled).length;
  return { healthy, degraded, disabled };
});

function formatPercent(value: number | null | undefined) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return "暂无记录";
  return `${Number(value).toFixed(1)}%`;
}

function issueTagColor(severity: unknown) {
  if (["critical", "high"].includes(String(severity))) return "red";
  if (String(severity) === "medium") return "orange";
  return "blue";
}

function dependencyTagColor(item: AdminDependency) {
  if (!item.enabled) return undefined;
  return ["healthy", "ready"].includes(String(item.status)) ? "green" : "orange";
}

function openIssue(issue: AdminIssue) {
  if (issue.objectType === "channel" && issue.objectId) {
    void router.push(`/admin/inspiration/news/channels/${issue.objectId}`);
    return;
  }
  if (issue.objectType === "platform" && issue.platformKey) {
    void router.push(`/admin/inspiration/news/platforms/${encodeURIComponent(issue.platformKey)}`);
  }
}

function changeRange(value: unknown) {
  range.value = value === "7d" ? "7d" : "24h";
  void load(false);
}

function changeCollectionScope(value: unknown) {
  collectionScope.value = value === "hotlist" || value === "subscription" ? value : "all";
  void load(false);
}

function changeStructure(value: unknown) {
  structureDimension.value = String(value || "capability");
}

async function load(refreshDependencies: boolean) {
  const currentRequestId = ++requestId;
  if (!overview.value) loading.value = true;
  else refreshing.value = true;
  error.value = "";
  try {
    const dependencyRequest =
      refreshDependencies || !dependencies.value.length ? listAdminDependencies() : Promise.resolve(dependencies.value);
    const [summary, runtimePage, governancePage, dependencyResult] = await Promise.all([
      getAdminOverview(range.value, collectionScope.value),
      listAdminIssues({ issueType: "runtime", limit: 8, offset: 0 }),
      listAdminIssues({ issueType: "governance", limit: 5, offset: 0 }),
      dependencyRequest,
    ]);
    if (currentRequestId !== requestId) return;
    overview.value = summary;
    runtimeIssues.value = runtimePage.records || [];
    runtimeIssueTotal.value = runtimePage.totalCount || 0;
    governanceIssues.value = governancePage.records || [];
    governanceIssueTotal.value = governancePage.totalCount || 0;
    dependencies.value = dependencyResult || [];
  } catch (reason) {
    if (currentRequestId !== requestId) return;
    error.value = reason instanceof Error ? reason.message : "运行总览加载失败";
  } finally {
    if (currentRequestId === requestId) {
      loading.value = false;
      refreshing.value = false;
    }
  }
}

onMounted(() => {
  void load(true);
  refreshTimer = window.setInterval(() => {
    if (document.visibilityState === "visible") void load(false);
  }, 60_000);
});

onBeforeUnmount(() => {
  if (refreshTimer !== undefined) window.clearInterval(refreshTimer);
});
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div>
        <h2>运行总览</h2>
        <p>查看热榜与订阅是否可用、采集是否健康，以及当前需要处理的问题。</p>
      </div>
      <div class="admin-toolbar-actions">
        <AppSegmented :value="range" :options="rangeOptions" @change="changeRange" />
        <AppTooltip title="刷新运行总览">
          <AppButton
            size="icon"
            :icon="RefreshCw"
            :loading="refreshing"
            aria-label="刷新运行总览"
            @click="load(true)"
          />
        </AppTooltip>
      </div>
    </div>

    <AppAlert v-if="error" type="error" show-icon :message="error" description="请检查登录状态或后端服务，然后重试。" />

    <div class="overview-summary-grid">
      <AppCard
        v-for="item in summaryCards"
        :key="item.key"
        class="overview-summary-card"
        :loading="loading"
        :padded="false"
      >
        <div class="overview-summary-head">
          <span class="overview-summary-icon" :class="`tone-${item.tone}`"><component :is="item.icon" /></span>
          <span class="overview-summary-title">{{ item.label }}</span>
          <span class="overview-summary-corner" :class="item.cornerTone ? `tone-${item.cornerTone}` : undefined">
            <i v-if="item.statusDot" class="overview-summary-status-dot" aria-hidden="true"></i>
            <component :is="item.cornerIcon" v-if="item.cornerIcon" aria-hidden="true" />
            {{ item.corner }}
          </span>
        </div>
        <div class="overview-summary-core">
          <div class="overview-summary-primary" :class="item.primaryTone ? `tone-${item.primaryTone}` : undefined">
            <strong>{{ item.value }}</strong>
            <span>{{ item.unit }}</span>
          </div>
          <div class="overview-summary-side-metrics">
            <div v-for="metric in item.sideMetrics" :key="metric.label" class="overview-summary-side-metric">
              <span>{{ metric.label }}</span>
              <strong :class="metric.tone ? `tone-${metric.tone}` : undefined">{{ metric.value }}</strong>
            </div>
          </div>
        </div>
      </AppCard>
    </div>

    <div class="overview-chart-grid">
      <AppCard class="overview-schedule-card" :loading="loading" :padded="false">
        <div class="overview-schedule-head">
          <div class="overview-card-title">
            <div class="overview-card-title-heading">
              <span>采集运行</span>
              <AppTooltip
                title="统计真实采集调用。定时调度、首次订阅、WebSub、查看触发、失败重试和人工采集统一计入调用量；当前积压只表示尚未完成的调度任务。"
              >
                <button type="button" class="overview-title-help" aria-label="采集运行说明">
                  <CircleHelp aria-hidden="true" />
                </button>
              </AppTooltip>
            </div>
            <small
              >{{ collectionScopeLabel }} ·
              {{ range === "7d" ? "最近7天 · 每6小时汇总" : "最近24小时 · 每30分钟汇总" }}</small
            >
          </div>
          <AppSegmented :value="collectionScope" :options="collectionScopeOptions" @change="changeCollectionScope" />
        </div>
        <InspirationAdminTrendChart v-if="overview" :overview="overview" />
      </AppCard>

      <AppCard class="overview-structure-card" :loading="loading" :padded="false">
        <div class="overview-structure-head">
          <div class="overview-card-title">
            <div class="overview-card-title-heading"><span>渠道供给结构</span></div>
            <small>双能力渠道只统计一次</small>
          </div>
          <AppSelect
            class="overview-structure-select"
            size="small"
            :value="structureDimension"
            :options="structureOptions"
            @update:value="changeStructure"
          />
        </div>
        <InspirationAdminStructureChart
          v-if="overview"
          :dimension="structureDimension"
          :items="visibleBreakdown"
          :total="overview.channelCount"
        />
      </AppCard>
    </div>

    <div class="overview-issue-grid">
      <AppCard :loading="loading">
        <template #title>
          <div class="overview-card-title">
            <span>当前运行异常</span><small>只保留正在影响持续采集或活跃订阅的问题</small>
          </div>
        </template>
        <template #extra
          ><AppTag :color="runtimeIssueTotal ? 'red' : 'green'"
            >{{ formatCount(runtimeIssueTotal) }} 项</AppTag
          ></template
        >
        <AppDataTable
          :columns="issueColumns"
          :rows="runtimeIssues"
          :min-width="900"
          row-key="objectId"
          empty-text="当前没有运行异常"
        >
          <template #cell-severity="{ record }"
            ><AppTag :color="issueTagColor(record.severity)">{{ labelOf(record.severity) }}</AppTag></template
          >
          <template #cell-objectName="{ record }"
            ><strong>{{ record.objectName || record.objectKey || "未命名对象" }}</strong
            ><small class="admin-cell-subtitle">{{ record.platformName || record.objectType }}</small></template
          >
          <template #cell-issueType="{ record }">{{ labelOf(record.issueType) }}</template>
          <template #cell-reasonSummary="{ record }"
            ><span>{{ record.reasonSummary || record.reasonCode || "未提供原因" }}</span
            ><small v-if="record.affectedUserCount" class="admin-cell-subtitle"
              >影响 {{ formatCount(record.affectedUserCount) }} 个订阅</small
            ></template
          >
          <template #cell-lastDetectedTime="{ record }">{{
            formatAdminTime(record.lastDetectedTime || record.firstDetectedTime)
          }}</template>
          <template #cell-action="{ record }"
            ><AppButton type="link" size="small" @click="openIssue(record)">查看</AppButton></template
          >
        </AppDataTable>
      </AppCard>

      <AppCard :loading="loading">
        <template #title>
          <div class="overview-card-title"><span>治理待办</span><small>配置、合规、目录与主数据问题</small></div>
        </template>
        <template #extra
          ><AppTag color="orange">{{ formatCount(governanceIssueTotal) }} 项</AppTag></template
        >
        <div v-if="governanceIssues.length" class="overview-governance-list">
          <button
            v-for="item in governanceIssues"
            :key="`${item.objectType}-${item.objectId}`"
            type="button"
            @click="openIssue(item)"
          >
            <span class="overview-governance-dot"></span>
            <span class="overview-governance-copy"
              ><strong>{{ item.objectName || item.objectKey || "未命名对象" }}</strong
              ><small>{{ labelOf(item.issueType) }} · {{ item.reasonSummary || "待处理" }}</small></span
            >
            <ArrowRight aria-hidden="true" />
          </button>
        </div>
        <div v-else class="overview-empty">当前没有治理待办</div>
        <AppButton
          class="overview-section-action"
          type="link"
          :icon="ArrowRight"
          @click="router.push('/admin/inspiration/news/channels')"
          >进入渠道管理</AppButton
        >
      </AppCard>
    </div>

    <AppCard :loading="loading">
      <template #title>
        <div class="overview-card-title">
          <span>扩展服务状态</span><small>依赖关闭与运行故障分开显示，降级路径仍可追溯</small>
        </div>
      </template>
      <template #extra
        ><span class="overview-as-of"
          >正常 {{ dependencySummary.healthy }} · 异常 {{ dependencySummary.degraded }} · 关闭
          {{ dependencySummary.disabled }}</span
        ></template
      >
      <div class="overview-dependency-grid">
        <button
          v-for="item in dependencies"
          :key="item.dependencyKey"
          type="button"
          @click="router.push('/admin/inspiration/news/settings')"
        >
          <span class="overview-dependency-icon"><Layers3 /></span>
          <span class="overview-dependency-copy"
            ><strong>{{ item.dependencyName }}</strong
            ><small>{{ item.affectedCapability || "热点扩展能力" }}</small></span
          >
          <span class="overview-dependency-status"
            ><AppTag :color="dependencyTagColor(item)">{{ item.enabled ? labelOf(item.status) : "已关闭" }}</AppTag
            ><small v-if="item.responseTimeMillis != null"><Clock3 />{{ item.responseTimeMillis }}毫秒</small></span
          >
        </button>
      </div>
      <p class="overview-data-time">统计时间 {{ formatAdminTime(overview?.asOfTime) }}</p>
    </AppCard>
  </section>
</template>

<style scoped>
.admin-page-stack {
  display: grid;
  gap: 24px;
}

.admin-page-toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
}

.admin-page-toolbar h2 {
  margin: 0;
  color: #242831;
  font-size: 22px;
  font-weight: 600;
  line-height: 30px;
}

.admin-page-toolbar p {
  margin: 6px 0 0;
  color: #737782;
  font-size: 14px;
  line-height: 20px;
}

.admin-toolbar-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.overview-summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.overview-summary-card {
  height: 128px;
  min-width: 0;
  overflow: hidden;
  padding: 16px;
}

.overview-summary-head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 28px;
  font-size: 14px;
  line-height: 20px;
}

.overview-summary-title {
  color: #505661;
  font-weight: 600;
}

.overview-summary-corner {
  display: inline-flex;
  height: 24px;
  margin-left: auto;
  align-items: center;
  gap: 4px;
  color: #6f7682;
  font-size: 12px;
  font-weight: 600;
  line-height: 16px;
  white-space: nowrap;
}

.overview-summary-corner.tone-positive {
  color: #3478f6;
}

.overview-summary-corner.tone-warning {
  color: #b86c18;
}

.overview-summary-corner.tone-good {
  color: #22845a;
}

.overview-summary-status-dot {
  width: 7px;
  height: 7px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: #22845a;
  box-shadow: 0 0 0 3px rgb(34 132 90 / 10%);
}

.overview-summary-corner.tone-warning .overview-summary-status-dot {
  background: #d08a28;
  box-shadow: 0 0 0 3px rgb(208 138 40 / 11%);
}

.overview-summary-corner.tone-neutral .overview-summary-status-dot {
  background: #9a9ea8;
  box-shadow: 0 0 0 3px rgb(154 158 168 / 10%);
}

.overview-summary-corner :deep(svg) {
  width: 14px;
  height: 14px;
  stroke-width: 2;
}

.overview-summary-icon {
  width: 28px;
  height: 28px;
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  border-radius: 8px;
}

.overview-summary-icon :deep(svg) {
  width: 16px;
  height: 16px;
  stroke-width: 2;
}

.overview-summary-icon.tone-red {
  color: #c94350;
  background: #fff1f2;
}
.overview-summary-icon.tone-blue {
  color: #3478f6;
  background: #eef5ff;
}
.overview-summary-icon.tone-green {
  color: #22845a;
  background: #edf8f2;
}
.overview-summary-icon.tone-orange {
  color: #b86c18;
  background: #fff6e9;
}
.overview-summary-icon.tone-purple {
  color: #6657ff;
  background: #f1efff;
}

.overview-summary-core {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(116px, 0.95fr);
  gap: 16px;
  min-height: 64px;
  margin-top: 8px;
  align-items: center;
}

.overview-summary-primary {
  min-width: 0;
}

.overview-summary-primary strong {
  display: block;
  color: #20232a;
  font-size: 28px;
  font-weight: 700;
  line-height: 36px;
  white-space: nowrap;
}

.overview-summary-primary span {
  display: block;
  margin-top: 2px;
  color: #7b818d;
  font-size: 12px;
  line-height: 16px;
}

.overview-summary-primary.tone-green span {
  color: #22845a;
  font-weight: 600;
}
.overview-summary-primary.tone-orange span {
  color: #b86c18;
  font-weight: 600;
}

.overview-summary-side-metrics {
  display: grid;
  gap: 6px;
  min-width: 0;
  padding-left: 16px;
  border-left: 1px solid #f0f1f4;
}

.overview-summary-side-metric {
  min-width: 0;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
}

.overview-summary-side-metric span,
.overview-summary-side-metric strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.overview-summary-side-metric span {
  color: #9a9ea8;
  font-size: 12px;
  line-height: 16px;
}

.overview-summary-side-metric strong {
  color: #343740;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.overview-summary-side-metric strong.tone-blue {
  color: #3478f6;
}
.overview-summary-side-metric strong.tone-green {
  color: #22845a;
}
.overview-summary-side-metric strong.tone-orange {
  color: #b86c18;
}

.overview-chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(360px, 0.8fr);
  gap: 20px;
}

.overview-schedule-card {
  min-width: 0;
  overflow: hidden;
}

.overview-structure-card {
  min-width: 0;
  overflow: hidden;
}

.overview-schedule-card :deep(.grid) {
  padding: 20px;
}

.overview-schedule-head {
  display: flex;
  min-height: 66px;
  padding: 16px 18px 13px;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  border-bottom: 1px solid #f0f1f4;
}

.overview-structure-head {
  display: flex;
  min-height: 66px;
  padding: 16px 18px 13px;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  border-bottom: 1px solid #f0f1f4;
}

.overview-structure-select {
  width: 126px;
  flex: 0 0 auto;
}

.overview-card-title {
  min-width: 0;
}

.overview-card-title-heading {
  display: flex;
  align-items: center;
  gap: 6px;
}

.overview-card-title > small {
  display: block;
}

.overview-card-title-heading > span {
  display: block;
}

.overview-card-title-heading > span,
.overview-card-title small {
  color: #242831;
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}

.overview-card-title small {
  margin-top: 2px;
  color: #858a94;
  font-size: 12px;
  font-weight: 400;
  line-height: 16px;
}

.overview-title-help {
  width: 18px;
  height: 18px;
  display: grid;
  flex: 0 0 auto;
  padding: 0;
  place-items: center;
  border: 0;
  background: transparent;
  color: #989da7;
  cursor: help;
}

.overview-title-help:hover,
.overview-title-help:focus-visible {
  color: #3478f6;
}

.overview-title-help:focus-visible {
  border-radius: 50%;
  outline: 2px solid rgb(52 120 246 / 24%);
  outline-offset: 2px;
}

.overview-title-help :deep(svg) {
  width: 14px;
  height: 14px;
  stroke-width: 2;
}

.overview-as-of {
  color: #858a94;
  font-size: 12px;
  line-height: 16px;
  white-space: nowrap;
}

.overview-issue-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(320px, 0.7fr);
  gap: 20px;
  align-items: start;
}

.admin-cell-subtitle {
  display: block;
  margin-top: 3px;
  color: #8b909b;
  font-size: 12px;
  line-height: 16px;
}

.overview-governance-list {
  display: grid;
}

.overview-governance-list button {
  width: 100%;
  min-width: 0;
  display: grid;
  grid-template-columns: 8px minmax(0, 1fr) 18px;
  align-items: center;
  gap: 12px;
  padding: 13px 0;
  border: 0;
  border-bottom: 1px solid #eceef2;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.overview-governance-list button:first-child {
  padding-top: 0;
}
.overview-governance-list button:last-child {
  border-bottom: 0;
}
.overview-governance-list button:hover strong {
  color: #6657ff;
}

.overview-governance-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #d78b2d;
}

.overview-governance-copy {
  min-width: 0;
}

.overview-governance-copy strong,
.overview-governance-copy small {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.overview-governance-copy strong {
  color: #343740;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
}

.overview-governance-copy small {
  margin-top: 2px;
  color: #858a94;
  font-size: 12px;
  line-height: 16px;
}

.overview-governance-list :deep(svg) {
  width: 16px;
  height: 16px;
  color: #a0a4ad;
}

.overview-empty {
  padding: 30px 0;
  color: #858a94;
  font-size: 14px;
  text-align: center;
}

.overview-section-action {
  margin-top: 10px;
}

.overview-dependency-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
}

.overview-dependency-grid > button {
  min-width: 0;
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  border: 0;
  border-right: 1px solid #eceef2;
  border-bottom: 1px solid #eceef2;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.overview-dependency-grid > button:nth-child(4n) {
  border-right: 0;
}
.overview-dependency-grid > button:nth-last-child(-n + 4) {
  border-bottom: 0;
}
.overview-dependency-grid > button:hover {
  background: #fafafb;
}

.overview-dependency-icon {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 10px;
  background: #f2f3f6;
  color: #696e79;
}

.overview-dependency-icon :deep(svg) {
  width: 16px;
  height: 16px;
}

.overview-dependency-copy {
  min-width: 0;
}

.overview-dependency-copy strong,
.overview-dependency-copy small {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.overview-dependency-copy strong {
  color: #343740;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
}

.overview-dependency-copy small {
  margin-top: 2px;
  color: #858a94;
  font-size: 12px;
  line-height: 16px;
}

.overview-dependency-status {
  display: grid;
  justify-items: end;
  gap: 4px;
}

.overview-dependency-status small {
  display: flex;
  align-items: center;
  gap: 3px;
  color: #8b909b;
  font-size: 12px;
  line-height: 16px;
}

.overview-dependency-status small :deep(svg) {
  width: 12px;
  height: 12px;
}

.overview-data-time {
  margin: 14px 0 0;
  color: #8b909b;
  font-size: 12px;
  line-height: 16px;
  text-align: right;
}

@media (max-width: 1600px) {
  .overview-summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 1240px) {
  .overview-dependency-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .overview-dependency-grid > button:nth-child(2n) {
    border-right: 0;
  }
  .overview-dependency-grid > button:nth-last-child(-n + 4) {
    border-bottom: 1px solid #eceef2;
  }
  .overview-dependency-grid > button:nth-last-child(-n + 2) {
    border-bottom: 0;
  }
}

@media (max-width: 1040px) {
  .overview-chart-grid,
  .overview-issue-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .admin-page-toolbar {
    display: block;
  }

  .admin-toolbar-actions {
    margin-top: 14px;
  }

  .overview-schedule-head {
    display: block;
  }

  .overview-schedule-head > :last-child {
    margin-top: 12px;
  }

  .overview-summary-grid,
  .overview-dependency-grid {
    grid-template-columns: 1fr;
  }

  .overview-dependency-grid > button,
  .overview-dependency-grid > button:nth-child(2n),
  .overview-dependency-grid > button:nth-last-child(-n + 2) {
    border-right: 0;
    border-bottom: 1px solid #eceef2;
  }

  .overview-dependency-grid > button:last-child {
    border-bottom: 0;
  }
}
</style>
