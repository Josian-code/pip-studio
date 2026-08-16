import type { Component } from 'vue';

import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';

import {
  Activity,
  Building2,
  CircleAlert,
  Layers3,
  Plus,
} from 'lucide-vue-next';

import {
  type AdminDependency,
  type AdminIssue,
  type AdminOverview,
  getAdminOverview,
  listAdminDependencies,
  listAdminIssues,
} from '../../api';
import { formatCount } from '../labels';

type OverviewRange = '7d' | '24h';
type CollectionScope = 'all' | 'hotlist' | 'subscription';
type SummaryTone = 'blue' | 'green' | 'orange' | 'purple';

type SummaryMetric = {
  label: string;
  tone?: SummaryTone | undefined;
  value: string;
};

type SummaryCard = {
  corner: string;
  cornerIcon?: Component | undefined;
  cornerTone?: 'good' | 'neutral' | 'positive' | 'warning' | undefined;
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
  const range = ref<OverviewRange>('24h');
  const collectionScope = ref<CollectionScope>('all');
  const structureDimension = ref('capability');
  const loading = ref(true);
  const refreshing = ref(false);
  const error = ref('');
  let requestId = 0;
  let refreshTimer: number | undefined;
  const router = useRouter();

  const rangeOptions = [
    { label: '最近24小时', value: '24h' },
    { label: '最近7天', value: '7d' },
  ];

  const collectionScopeOptions = [
    { label: '全部', value: 'all' },
    { label: '热榜', value: 'hotlist' },
    { label: '活跃订阅', value: 'subscription' },
  ];

  const collectionScopeLabel = computed(() => {
    if (collectionScope.value === 'hotlist') return '热榜渠道';
    if (collectionScope.value === 'subscription') return '活跃订阅渠道';
    return '全部渠道';
  });

  const structureOptions = [
    { label: '能力结构', value: 'capability' },
    { label: '采集方式', value: 'collect_mode' },
  ];

  const summaryCards = computed<SummaryCard[]>(() => {
    const value = overview.value;
    const rangeLabel = range.value === '7d' ? '7天' : '24小时';
    const successRate = Number(value?.successRate);
    let collectionStatus: {
      label: string;
      tone: 'good' | 'neutral' | 'warning';
    } = { label: '尚无采集', tone: 'neutral' };
    if (
      Number.isFinite(successRate) &&
      value?.successRate !== null &&
      value?.successRate !== undefined
    ) {
      if (successRate >= 95) {
        collectionStatus = { label: '运行正常', tone: 'good' };
      } else if (successRate >= 90) {
        collectionStatus = { label: '轻微波动', tone: 'warning' };
      } else {
        collectionStatus = { label: '需要处理', tone: 'warning' };
      }
    }
    return [
      {
        corner: `${rangeLabel} +${formatCount(value?.platformNewCount)}`,
        cornerIcon: Plus,
        cornerTone: 'positive',
        icon: Building2,
        key: 'platform',
        label: '平台覆盖',
        sideMetrics: [
          {
            label: '热榜平台',
            value: formatCount(value?.hotlistPlatformCount),
          },
          {
            label: '可用热榜',
            tone: 'green',
            value: formatCount(value?.availableHotlistPlatformCount),
          },
        ],
        tone: 'blue',
        unit: '平台总数',
        value: formatCount(value?.platformCount),
      },
      {
        corner: `${rangeLabel} +${formatCount(value?.channelNewCount)}`,
        cornerIcon: Plus,
        cornerTone: 'positive',
        icon: Layers3,
        key: 'channel',
        label: '渠道供给',
        sideMetrics: [
          { label: '渠道总数', value: formatCount(value?.channelCount) },
          {
            label: '可订阅',
            value: formatCount(value?.availableSubscriptionChannelCount),
          },
        ],
        tone: 'purple',
        unit: '可用渠道',
        value: formatCount(value?.availableChannelCount),
      },
      {
        corner: collectionStatus.label,
        cornerTone: collectionStatus.tone,
        icon: Activity,
        key: 'collection',
        label: '采集健康',
        primaryTone: 'green',
        sideMetrics: [
          {
            label: '失败 / 超时',
            tone: 'orange',
            value: formatCount(value?.failedRunCount),
          },
          {
            label: '当前积压',
            value: formatCount(value?.currentBacklogCount),
          },
        ],
        statusDot: true,
        tone: 'green',
        unit: '采集成功率',
        value: formatPercent(value?.successRate),
      },
      {
        corner: `${rangeLabel} +${formatCount(value?.newIssueCount)}`,
        cornerTone: 'warning',
        icon: CircleAlert,
        key: 'problem',
        label: '服务风险',
        primaryTone: 'orange',
        sideMetrics: [
          {
            label: '采集阻断',
            tone: 'orange',
            value: formatCount(value?.runtimeIncidentCount),
          },
          {
            label: '人工介入',
            value: formatCount(value?.manualRequiredChannelCount),
          },
        ],
        tone: 'orange',
        unit: '影响前台的渠道',
        value: formatCount(value?.abnormalChannelCount),
      },
    ];
  });

  const visibleBreakdown = computed(() =>
    (overview.value?.channelBreakdown || []).filter(
      (item) => item.dimension === structureDimension.value,
    ),
  );

  const dependencySummary = computed(() => {
    const healthy = dependencies.value.filter(
      (item) =>
        item.enabled && ['healthy', 'ready'].includes(String(item.status)),
    ).length;
    const degraded = dependencies.value.filter(
      (item) =>
        item.enabled && !['healthy', 'ready'].includes(String(item.status)),
    ).length;
    const disabled = dependencies.value.filter((item) => !item.enabled).length;
    return { degraded, disabled, healthy };
  });

  function formatPercent(value: null | number | undefined) {
    if (
      value === null ||
      value === undefined ||
      Number.isNaN(Number(value))
    ) {
      return '暂无记录';
    }
    return `${Number(value).toFixed(1)}%`;
  }

  function issueTagColor(severity: unknown) {
    if (['critical', 'high'].includes(String(severity))) return 'red';
    if (String(severity) === 'medium') return 'orange';
    return 'blue';
  }

  function dependencyTagColor(item: AdminDependency) {
    if (!item.enabled) return undefined;
    return ['healthy', 'ready'].includes(String(item.status))
      ? 'green'
      : 'orange';
  }

  function openIssue(issue: AdminIssue) {
    if (issue.objectType === 'channel' && issue.objectId) {
      void router.push(`/admin/inspiration/news/channels/${issue.objectId}`);
      return;
    }
    if (issue.objectType === 'platform' && issue.platformKey) {
      void router.push(
        `/admin/inspiration/news/platforms/${encodeURIComponent(issue.platformKey)}`,
      );
    }
  }

  function changeRange(value: unknown) {
    range.value = value === '7d' ? '7d' : '24h';
    void load(false);
  }

  function changeCollectionScope(value: unknown) {
    collectionScope.value =
      value === 'hotlist' || value === 'subscription' ? value : 'all';
    void load(false);
  }

  function changeStructure(value: unknown) {
    structureDimension.value = String(value || 'capability');
  }

  async function load(refreshDependencies: boolean) {
    const currentRequestId = ++requestId;
    if (overview.value) {refreshing.value = true;}
    else {loading.value = true;}
    error.value = '';
    try {
      const dependencyRequest =
        refreshDependencies || dependencies.value.length === 0
          ? listAdminDependencies()
          : Promise.resolve(dependencies.value);
      const [summary, runtimePage, governancePage, dependencyResult] =
        await Promise.all([
          getAdminOverview(range.value, collectionScope.value),
          listAdminIssues({ issueType: 'runtime', limit: 8, offset: 0 }),
          listAdminIssues({ issueType: 'governance', limit: 5, offset: 0 }),
          dependencyRequest,
        ]);
      if (currentRequestId !== requestId) return;
      overview.value = summary;
      runtimeIssues.value = Array.isArray(runtimePage.records)
        ? runtimePage.records
        : [];
      runtimeIssueTotal.value = runtimePage.totalCount || 0;
      governanceIssues.value = Array.isArray(governancePage.records)
        ? governancePage.records
        : [];
      governanceIssueTotal.value = governancePage.totalCount || 0;
      dependencies.value = Array.isArray(dependencyResult)
        ? dependencyResult
        : [];
    } catch (error_) {
      if (currentRequestId !== requestId) return;
      error.value =
        error_ instanceof Error ? error_.message : '运行总览加载失败';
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
      if (document.visibilityState === 'visible') void load(false);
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
