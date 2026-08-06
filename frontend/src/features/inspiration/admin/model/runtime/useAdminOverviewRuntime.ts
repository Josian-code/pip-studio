import { computed, onBeforeUnmount, onMounted, ref, type Component } from "vue";
import { Activity, Building2, CircleAlert, Layers3, Plus } from "lucide-vue-next";
import { useRouter } from "vue-router";
import type { AppDataTableColumn } from "@/shared/ui";
import {
  getAdminOverview,
  listAdminDependencies,
  listAdminIssues,
  type AdminDependency,
  type AdminIssue,
  type AdminOverview,
} from "../../api";
import { formatCount } from "../labels";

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

export function useAdminOverviewRuntime() {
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

  return {
    overview,
    runtimeIssues,
    runtimeIssueTotal,
    governanceIssues,
    governanceIssueTotal,
    dependencies,
    range,
    collectionScope,
    structureDimension,
    loading,
    refreshing,
    error,
    rangeOptions,
    collectionScopeOptions,
    collectionScopeLabel,
    structureOptions,
    issueColumns,
    summaryCards,
    visibleBreakdown,
    dependencySummary,
    issueTagColor,
    dependencyTagColor,
    openIssue,
    changeRange,
    changeCollectionScope,
    changeStructure,
    load,
    router,
  };
}

