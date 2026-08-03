<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import {
  Activity,
  ArrowRight,
  Building2,
  CircleAlert,
  CircleHelp,
  Clock3,
  Layers3,
  RefreshCw,
} from "lucide-vue-next";
import { useRouter } from "vue-router";

import {
  AppAlert,
  AppButton,
  AppCard,
  AppDataTable,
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

const overview = ref<AdminOverview | null>(null);
const runtimeIssues = ref<AdminIssue[]>([]);
const runtimeIssueTotal = ref(0);
const governanceIssues = ref<AdminIssue[]>([]);
const governanceIssueTotal = ref(0);
const dependencies = ref<AdminDependency[]>([]);
const range = ref<OverviewRange>("24h");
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

const rangeLabel = computed(() => range.value === "7d" ? "近7天" : "近24小时");

const structureOptions = [
  { label: "能力", value: "capability" },
  { label: "采集方式", value: "collect_mode" },
  { label: "调度策略", value: "collect_policy" },
  { label: "目录形态", value: "entry_type" },
];

const issueColumns: AppDataTableColumn[] = [
  { key: "severity", title: "级别", width: 72 },
  { key: "objectName", title: "对象", minWidth: 190 },
  { key: "issueType", title: "问题", width: 140 },
  { key: "reasonSummary", title: "影响与原因", minWidth: 290 },
  { key: "lastDetectedTime", title: "最近发现", width: 150 },
  { key: "action", title: "操作", width: 60, align: "right" },
];

const summaryCards = computed(() => {
  const value = overview.value;
  return [
    {
      key: "platform",
      label: "平台规模",
      icon: Building2,
      tone: "blue",
      value: formatCount(value?.platformCount),
      unit: "个平台",
      metrics: [
        { label: "热榜平台", value: formatCount(value?.hotlistPlatformCount), detail: `可用 ${formatCount(value?.availableHotlistPlatformCount)}` },
        { label: "本期新增", value: formatCount(value?.platformNewCount), detail: rangeLabel.value },
      ],
      footer: "平台主数据 · 当前快照",
    },
    {
      key: "channel",
      label: "渠道规模",
      icon: Layers3,
      tone: "purple",
      value: formatCount(value?.channelCount),
      unit: "个渠道",
      metrics: [
        { label: "热榜渠道", value: formatCount(value?.hotlistChannelCount), detail: `可用 ${formatCount(value?.availableHotlistChannelCount)}` },
        { label: "可订阅", value: formatCount(value?.availableSubscriptionChannelCount), detail: `${formatCount(value?.directlySubscribableChannelCount)} 直接 · ${formatCount(value?.parameterTemplateCount)} 模板` },
        { label: "有效订阅", value: formatCount(value?.activeSubscriptionCount), detail: `${formatCount(value?.activeSubscribedChannelCount)} 个渠道` },
        { label: "本期新增", value: formatCount(value?.channelNewCount), detail: rangeLabel.value },
      ],
      footer: "渠道主数据 · 当前快照",
    },
    {
      key: "collection",
      label: "采集健康",
      icon: Activity,
      tone: "green",
      value: formatPercent(value?.successRate),
      unit: "成功率",
      metrics: [
        { label: "本期采集", value: formatCount(value?.completedRunCount), detail: `${rangeLabel.value}完成` },
        { label: "失败/超时", value: formatCount(value?.failedRunCount), detail: "已完成尝试" },
        { label: "空结果", value: formatCount(value?.emptyRunCount), detail: "权威空快照" },
        { label: "最近完成", value: formatAdminTime(value?.latestCollectFinishedTime), detail: "最后一条采集记录" },
      ],
      footer: `平均耗时 ${formatDuration(value?.averageLatencyMillis)} · ${rangeLabel.value}`,
    },
    {
      key: "problem",
      label: "当前问题",
      icon: CircleAlert,
      tone: "orange",
      value: formatCount(value?.abnormalChannelCount),
      unit: "个问题渠道",
      metrics: [
        { label: "运行异常", value: formatCount(value?.runtimeIncidentCount), detail: "采集、快照或陈旧" },
        { label: "治理待办", value: formatCount(value?.governanceBacklogCount), detail: "配置、合规或目录" },
        { label: "需人工处理", value: formatCount(value?.manualRequiredChannelCount), detail: "人工参数或介入" },
      ],
      footer: "问题统计 · 当前快照",
    },
  ];
});

const resultHealth = computed(() => {
  const value = overview.value;
  const hotlistRate = percentOf(value?.hotlistRecentContentChannelCount, value?.availableHotlistChannelCount);
  const subscriptionRate = percentOf(
    value?.activeSubscribedRecentContentChannelCount,
    value?.activeSubscribedChannelCount,
  );
  const multiChannelRate = percentOf(value?.multiChannelHotspotCount, value?.activeHotspotCount);
  const crossPlatformRate = percentOf(value?.crossPlatformHotspotCount, value?.activeHotspotCount);
  return [
    {
      key: "hotlist-freshness",
      label: "热榜更新覆盖",
      description: "近24小时有内容更新的可用热榜渠道占比。",
      value: formatPercent(hotlistRate),
      detail: `${formatCount(value?.hotlistRecentContentChannelCount)} / ${formatCount(value?.availableHotlistChannelCount)} 个可用热榜渠道近24小时有内容`,
      percent: hotlistRate,
      tone: hotlistRate === null ? "neutral" : hotlistRate >= 95 ? "good" : "warn",
    },
    {
      key: "subscription-activity",
      label: "订阅更新覆盖",
      description: "近24小时有内容更新的已订阅渠道占比。",
      value: formatPercent(subscriptionRate),
      detail: `${formatCount(value?.activeSubscribedRecentContentChannelCount)} / ${formatCount(value?.activeSubscribedChannelCount)} 个订阅渠道24小时有内容`,
      percent: subscriptionRate,
      tone: subscriptionRate === null ? "neutral" : subscriptionRate >= 80 ? "good" : "warn",
    },
    {
      key: "multi-channel",
      label: "多渠道聚合率",
      description: "由两个及以上渠道共同覆盖的活跃热点占比，同一平台的不同渠道也会计入。",
      value: formatPercent(multiChannelRate),
      detail: `${formatCount(value?.multiChannelHotspotCount)} / ${formatCount(value?.activeHotspotCount)} 条活跃热点由多个渠道共同覆盖`,
      percent: multiChannelRate,
      tone: "info",
    },
    {
      key: "cross-platform",
      label: "跨平台共振率",
      description: "由两个及以上不同平台共同覆盖的活跃热点占比。",
      value: formatPercent(crossPlatformRate),
      detail: `${formatCount(value?.crossPlatformHotspotCount)} / ${formatCount(value?.activeHotspotCount)} 条活跃热点形成跨平台证据`,
      percent: crossPlatformRate,
      tone: value?.crossPlatformHotspotCount ? "info" : "warn",
    },
  ];
});

const visibleBreakdown = computed(() =>
  (overview.value?.channelBreakdown || []).filter((item) => item.dimension === structureDimension.value),
);

const dependencySummary = computed(() => {
  const healthy = dependencies.value.filter((item) => item.enabled && ["healthy", "ready"].includes(String(item.status))).length;
  const degraded = dependencies.value.filter((item) => item.enabled && !["healthy", "ready"].includes(String(item.status))).length;
  const disabled = dependencies.value.filter((item) => !item.enabled).length;
  return { healthy, degraded, disabled };
});

function formatPercent(value: number | null | undefined) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return "未知";
  return `${Number(value).toFixed(1)}%`;
}

function percentOf(numerator: number | null | undefined, denominator: number | null | undefined) {
  const total = Number(denominator || 0);
  if (total <= 0) return null;
  return Math.min(100, Math.max(0, (Number(numerator || 0) * 100) / total));
}

function formatDuration(value: number | null | undefined) {
  const millis = Number(value || 0);
  if (!millis) return "未知";
  if (millis < 1000) return `${Math.round(millis)}毫秒`;
  return `${(millis / 1000).toFixed(1)}秒`;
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

function changeStructure(value: unknown) {
  structureDimension.value = String(value || "capability");
}

async function load(refreshDependencies: boolean) {
  const currentRequestId = ++requestId;
  if (!overview.value) loading.value = true;
  else refreshing.value = true;
  error.value = "";
  try {
    const dependencyRequest = refreshDependencies || !dependencies.value.length
      ? listAdminDependencies()
      : Promise.resolve(dependencies.value);
    const [summary, runtimePage, governancePage, dependencyResult] = await Promise.all([
      getAdminOverview(range.value),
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
          <AppButton size="icon" :icon="RefreshCw" :loading="refreshing" aria-label="刷新运行总览" @click="load(true)" />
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
      >
        <div class="overview-summary-head">
          <span class="overview-summary-icon" :class="`tone-${item.tone}`"><component :is="item.icon" /></span>
          <span class="overview-summary-title">{{ item.label }}</span>
          <span class="overview-summary-scope">{{ item.key === "collection" ? rangeLabel : "当前" }}</span>
        </div>
        <div class="overview-summary-body">
          <div class="overview-summary-primary">
            <strong>{{ item.value }}</strong>
            <span>{{ item.unit }}</span>
          </div>
          <div class="overview-summary-metrics">
            <div v-for="metric in item.metrics" :key="metric.label" class="overview-summary-metric">
              <div class="overview-summary-metric-head"><span>{{ metric.label }}</span><strong>{{ metric.value }}</strong></div>
              <small>{{ metric.detail }}</small>
            </div>
          </div>
        </div>
        <div class="overview-summary-foot"><span>{{ item.footer }}</span><span>{{ formatAdminTime(overview?.asOfTime) }}</span></div>
      </AppCard>
    </div>

    <div class="overview-chart-grid">
      <AppCard :loading="loading">
        <template #title>
          <div class="overview-card-title"><span>采集运行趋势</span><small>成功率按已完成采集尝试计算</small></div>
        </template>
        <template #extra><span class="overview-as-of">有效解析 {{ formatCount(overview?.validItemCount) }} 条</span></template>
        <InspirationAdminTrendChart v-if="overview" :points="overview.trend || []" :range="range" />
      </AppCard>

      <AppCard :loading="loading">
        <template #title>
          <div class="overview-card-title"><span>渠道结构</span><small>渠道是采集与订阅的唯一运行对象</small></div>
        </template>
        <template #extra>
          <AppSegmented :value="structureDimension" :options="structureOptions" @change="changeStructure" />
        </template>
        <InspirationAdminStructureChart v-if="overview" :items="visibleBreakdown" />
      </AppCard>
    </div>

    <AppCard :loading="loading">
      <template #title>
        <div class="overview-card-title"><span>前台结果状态</span><small>只展示可以从当前业务事实追溯的指标</small></div>
      </template>
      <template #extra><span class="overview-as-of">活跃渠道内容 {{ formatCount(overview?.activeChannelItemCount) }} 条</span></template>
      <div class="overview-result-grid">
        <div v-for="item in resultHealth" :key="item.key" class="overview-result-item">
          <div class="overview-result-head">
            <span class="overview-result-label">
              {{ item.label }}
              <AppTooltip :title="item.description"><CircleHelp aria-hidden="true" /></AppTooltip>
            </span>
            <i :class="`tone-${item.tone}`"></i>
          </div>
          <strong>{{ item.value }}</strong>
          <p>{{ item.detail }}</p>
          <div class="overview-progress"><i :class="`tone-${item.tone}`" :style="{ width: `${item.percent ?? 0}%` }"></i></div>
        </div>
      </div>
    </AppCard>

    <div class="overview-issue-grid">
      <AppCard :loading="loading">
        <template #title>
          <div class="overview-card-title"><span>当前运行异常</span><small>只保留正在影响持续采集或活跃订阅的问题</small></div>
        </template>
        <template #extra><AppTag :color="runtimeIssueTotal ? 'red' : 'green'">{{ formatCount(runtimeIssueTotal) }} 项</AppTag></template>
        <AppDataTable :columns="issueColumns" :rows="runtimeIssues" :min-width="900" row-key="objectId" empty-text="当前没有运行异常">
          <template #cell-severity="{ record }"><AppTag :color="issueTagColor(record.severity)">{{ labelOf(record.severity) }}</AppTag></template>
          <template #cell-objectName="{ record }"><strong>{{ record.objectName || record.objectKey || "未命名对象" }}</strong><small class="admin-cell-subtitle">{{ record.platformName || record.objectType }}</small></template>
          <template #cell-issueType="{ record }">{{ labelOf(record.issueType) }}</template>
          <template #cell-reasonSummary="{ record }"><span>{{ record.reasonSummary || record.reasonCode || "未提供原因" }}</span><small v-if="record.affectedUserCount" class="admin-cell-subtitle">影响 {{ formatCount(record.affectedUserCount) }} 个订阅</small></template>
          <template #cell-lastDetectedTime="{ record }">{{ formatAdminTime(record.lastDetectedTime || record.firstDetectedTime) }}</template>
          <template #cell-action="{ record }"><AppButton type="link" size="small" @click="openIssue(record)">查看</AppButton></template>
        </AppDataTable>
      </AppCard>

      <AppCard :loading="loading">
        <template #title>
          <div class="overview-card-title"><span>治理待办</span><small>配置、合规、目录与主数据问题</small></div>
        </template>
        <template #extra><AppTag color="orange">{{ formatCount(governanceIssueTotal) }} 项</AppTag></template>
        <div v-if="governanceIssues.length" class="overview-governance-list">
          <button v-for="item in governanceIssues" :key="`${item.objectType}-${item.objectId}`" type="button" @click="openIssue(item)">
            <span class="overview-governance-dot"></span>
            <span class="overview-governance-copy"><strong>{{ item.objectName || item.objectKey || "未命名对象" }}</strong><small>{{ labelOf(item.issueType) }} · {{ item.reasonSummary || "待处理" }}</small></span>
            <ArrowRight aria-hidden="true" />
          </button>
        </div>
        <div v-else class="overview-empty">当前没有治理待办</div>
        <AppButton class="overview-section-action" type="link" :icon="ArrowRight" @click="router.push('/admin/inspiration/news/channels')">进入渠道管理</AppButton>
      </AppCard>
    </div>

    <AppCard :loading="loading">
      <template #title>
        <div class="overview-card-title"><span>扩展服务状态</span><small>依赖关闭与运行故障分开显示，降级路径仍可追溯</small></div>
      </template>
      <template #extra><span class="overview-as-of">正常 {{ dependencySummary.healthy }} · 异常 {{ dependencySummary.degraded }} · 关闭 {{ dependencySummary.disabled }}</span></template>
      <div class="overview-dependency-grid">
        <button v-for="item in dependencies" :key="item.dependencyKey" type="button" @click="router.push('/admin/inspiration/news/settings')">
          <span class="overview-dependency-icon"><Layers3 /></span>
          <span class="overview-dependency-copy"><strong>{{ item.dependencyName }}</strong><small>{{ item.affectedCapability || "热点扩展能力" }}</small></span>
          <span class="overview-dependency-status"><AppTag :color="dependencyTagColor(item)">{{ item.enabled ? labelOf(item.status) : "已关闭" }}</AppTag><small v-if="item.responseTimeMillis != null"><Clock3 />{{ item.responseTimeMillis }}毫秒</small></span>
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
  gap: 16px;
}

.overview-summary-card {
  min-height: 228px;
}

.overview-summary-head {
  display: flex;
  align-items: center;
  gap: 10px;
  color: #696e79;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
}

.overview-summary-title {
  color: #4d525c;
}

.overview-summary-scope {
  margin-left: auto;
  color: #9a9ea8;
  font-size: 12px;
  font-weight: 400;
  line-height: 16px;
}

.overview-summary-icon {
  width: 36px;
  height: 36px;
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  border-radius: 10px;
}

.overview-summary-icon :deep(svg) {
  width: 18px;
  height: 18px;
  stroke-width: 2;
}

.overview-summary-icon.tone-red { color: #c94350; background: #fff1f2; }
.overview-summary-icon.tone-blue { color: #3478f6; background: #eef5ff; }
.overview-summary-icon.tone-green { color: #22845a; background: #edf8f2; }
.overview-summary-icon.tone-orange { color: #b86c18; background: #fff6e9; }
.overview-summary-icon.tone-purple { color: #6657ff; background: #f1efff; }

.overview-summary-body {
  min-height: 132px;
  display: grid;
  grid-template-columns: minmax(94px, 0.78fr) minmax(0, 1.22fr);
  gap: 16px;
  margin-top: 20px;
}

.overview-summary-primary {
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  border-right: 1px solid #eceef2;
}

.overview-summary-primary strong {
  color: #20232a;
  font-size: 28px;
  font-weight: 700;
  line-height: 36px;
}

.overview-summary-primary span {
  margin-top: 4px;
  color: #777c87;
  font-size: 12px;
  line-height: 16px;
}

.overview-summary-metrics {
  display: grid;
  align-content: center;
  gap: 9px;
}

.overview-summary-metric {
  min-width: 0;
  display: grid;
  gap: 2px;
}

.overview-summary-metric-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  color: #737782;
  font-size: 12px;
  line-height: 16px;
}

.overview-summary-metric-head span,
.overview-summary-metric small {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.overview-summary-metric-head strong {
  flex: 0 0 auto;
  color: #343740;
  font-size: 14px;
  font-weight: 600;
  line-height: 18px;
}

.overview-summary-metric small {
  color: #9a9ea8;
  font-size: 12px;
  line-height: 16px;
  text-align: right;
}

.overview-summary-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
  color: #9a9ea8;
  font-size: 12px;
  line-height: 16px;
}

.overview-summary-foot span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.overview-chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(360px, 0.8fr);
  gap: 20px;
}

.overview-card-title {
  min-width: 0;
}

.overview-card-title span,
.overview-card-title small {
  display: block;
}

.overview-card-title span {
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

.overview-as-of {
  color: #858a94;
  font-size: 12px;
  line-height: 16px;
  white-space: nowrap;
}

.overview-result-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
}

.overview-result-item {
  min-width: 0;
  padding: 2px 20px 4px;
  border-left: 1px solid #eceef2;
}

.overview-result-item:first-child {
  padding-left: 0;
  border-left: 0;
}

.overview-result-item:last-child {
  padding-right: 0;
}

.overview-result-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  color: #737782;
  font-size: 14px;
  line-height: 20px;
}

.overview-result-head i {
  width: 8px;
  height: 8px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: #a2a6af;
}

.overview-result-head i.tone-good { background: #25a56a; }
.overview-result-head i.tone-warn { background: #d78b2d; }
.overview-result-head i.tone-info { background: #6657ff; }

.overview-result-label {
  min-width: 0;
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.overview-result-label :deep(svg) {
  width: 14px;
  height: 14px;
  color: #9a9ea8;
  stroke-width: 1.8;
}

.overview-result-item > strong {
  display: block;
  margin-top: 12px;
  color: #242831;
  font-size: 24px;
  font-weight: 700;
  line-height: 32px;
}

.overview-result-item p {
  min-height: 40px;
  margin: 5px 0 0;
  color: #858a94;
  font-size: 12px;
  line-height: 20px;
}

.overview-progress {
  height: 4px;
  margin-top: 12px;
  overflow: hidden;
  border-radius: 999px;
  background: #eff0f3;
}

.overview-progress i {
  height: 100%;
  display: block;
  border-radius: inherit;
  background: #a2a6af;
  transition: width 260ms ease;
}

.overview-progress i.tone-good { background: #25a56a; }
.overview-progress i.tone-warn { background: #d78b2d; }
.overview-progress i.tone-info { background: #6657ff; }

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

.overview-governance-list button:first-child { padding-top: 0; }
.overview-governance-list button:last-child { border-bottom: 0; }
.overview-governance-list button:hover strong { color: #6657ff; }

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

.overview-dependency-grid > button:nth-child(4n) { border-right: 0; }
.overview-dependency-grid > button:nth-last-child(-n + 4) { border-bottom: 0; }
.overview-dependency-grid > button:hover { background: #fafafb; }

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

@media (max-width: 1240px) {
  .overview-summary-grid,
  .overview-result-grid,
  .overview-dependency-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .overview-result-item:nth-child(3) {
    padding-left: 0;
    border-left: 0;
  }

  .overview-result-item:nth-child(n + 3) {
    padding-top: 20px;
  }

  .overview-dependency-grid > button:nth-child(2n) { border-right: 0; }
  .overview-dependency-grid > button:nth-last-child(-n + 4) { border-bottom: 1px solid #eceef2; }
  .overview-dependency-grid > button:nth-last-child(-n + 2) { border-bottom: 0; }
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

  .overview-summary-grid,
  .overview-result-grid,
  .overview-dependency-grid {
    grid-template-columns: 1fr;
  }

  .overview-result-item,
  .overview-result-item:nth-child(3) {
    padding: 18px 0;
    border-top: 1px solid #eceef2;
    border-left: 0;
  }

  .overview-result-item:first-child {
    padding-top: 0;
    border-top: 0;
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
