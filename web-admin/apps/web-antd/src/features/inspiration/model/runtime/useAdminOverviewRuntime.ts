import type { Component } from 'vue';
import type { AdminDependency, AdminIssue, AdminOverview } from '../../api';

import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Activity, Clock3, RadioTower, Users } from 'lucide-vue-next';

import {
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
  icon: Component;
  key: string;
  label: string;
  metrics: SummaryMetric[];
  status: string;
  statusTone: 'good' | 'neutral' | 'warning';
  tone: SummaryTone;
  unit: string;
  value: string;
};

const RUNTIME_ISSUE_PAGE_SIZE = 8;

export function useAdminOverviewRuntime() {
  const overview = ref<AdminOverview | null>(null);
  const runtimeIssues = ref<AdminIssue[]>([]);
  const runtimeIssueTotal = ref(0);
  const runtimeIssuePage = ref(1);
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
    const successRate = Number(value?.successRate);
    const supplyRate = Number(value?.supplyAvailabilityRate);
    const expectedSupply = Number(value?.expectedSupplyChannelCount || 0);
    const staleSupply = Number(value?.staleSupplyChannelCount || 0);
    const nonSuccessfulRuns = Math.max(
      0,
      Number(value?.completedRunCount || 0) -
        Number(value?.successfulRunCount || 0),
    );
    let supplyStatus: {
      label: string;
      tone: 'good' | 'neutral' | 'warning';
    } = { label: '暂无供给', tone: 'neutral' };
    if (expectedSupply > 0) {
      supplyStatus =
        staleSupply === 0
          ? { label: '供给正常', tone: 'good' }
          : {
              label: supplyRate >= 95 ? '轻微波动' : '需要处理',
              tone: 'warning',
            };
    }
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
        icon: RadioTower,
        key: 'supply',
        label: '前台渠道供给',
        metrics: [
          {
            label: '正常渠道',
            value: `${formatCount(value?.currentSupplyChannelCount)}/${formatCount(value?.expectedSupplyChannelCount)}`,
          },
          {
            label: '异常',
            tone: staleSupply > 0 ? 'orange' : undefined,
            value: formatCount(value?.staleSupplyChannelCount),
          },
        ],
        status: supplyStatus.label,
        statusTone: supplyStatus.tone,
        tone: 'blue',
        unit: '渠道供给率',
        value: formatPercent(value?.supplyAvailabilityRate),
      },
      {
        icon: Activity,
        key: 'collection',
        label: '采集健康',
        metrics: [
          {
            label: '完成调用',
            value: formatCount(value?.completedRunCount),
          },
          {
            label: '失败 / 部分',
            tone: 'orange',
            value: formatCount(nonSuccessfulRuns),
          },
        ],
        status: collectionStatus.label,
        statusTone: collectionStatus.tone,
        tone: 'green',
        unit: '采集成功率',
        value: formatPercent(value?.successRate),
      },
      {
        icon: Clock3,
        key: 'freshness',
        label: '数据时效',
        metrics: [
          {
            label: '当前积压',
            value: formatCount(value?.currentBacklogCount),
          },
          {
            label: '最久超期',
            value: formatDuration(value?.longestOverdueSeconds),
          },
        ],
        status:
          Number(value?.collectionOverdueIssueCount || 0) > 0
            ? '存在过期'
            : '时效正常',
        statusTone:
          Number(value?.collectionOverdueIssueCount || 0) > 0
            ? 'warning'
            : 'good',
        tone: 'orange',
        unit: '过期渠道',
        value: formatCount(value?.collectionOverdueIssueCount),
      },
      {
        icon: Users,
        key: 'impact',
        label: '用户影响',
        metrics: [
          {
            label: '影响渠道',
            value: formatCount(value?.staleSupplyChannelCount),
          },
          {
            label: '影响工作区',
            value: formatCount(value?.affectedWorkspaceCount),
          },
        ],
        status:
          Number(value?.affectedSubscriptionCount || 0) > 0
            ? '影响中'
            : '暂无影响',
        statusTone:
          Number(value?.affectedSubscriptionCount || 0) > 0
            ? 'warning'
            : 'good',
        tone: 'purple',
        unit: '受影响订阅',
        value: formatCount(value?.affectedSubscriptionCount),
      },
    ];
  });

  const visibleBreakdown = computed(() =>
    (overview.value?.channelBreakdown || []).filter(
      (item) => item.dimension === structureDimension.value,
    ),
  );

  function formatPercent(value: null | number | undefined) {
    if (value === null || value === undefined || Number.isNaN(Number(value))) {
      return '—';
    }
    return `${Number(value).toFixed(1)}%`;
  }

  function formatDuration(value: null | number | undefined) {
    const seconds = Math.max(0, Math.floor(Number(value) || 0));
    if (seconds === 0) return '—';
    const days = Math.floor(seconds / 86_400);
    const hours = Math.floor((seconds % 86_400) / 3600);
    const minutes = Math.floor((seconds % 3600) / 60);
    if (days > 0) return `${days}天${hours}小时`;
    if (hours > 0) return `${hours}小时${minutes}分`;
    if (minutes > 0) return `${minutes}分钟`;
    return `${seconds}秒`;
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

  function changeRuntimeIssuePage(page: number) {
    runtimeIssuePage.value = Math.max(1, Math.floor(page || 1));
    void load(false);
  }

  async function load(refreshDependencies: boolean) {
    const currentRequestId = ++requestId;
    if (overview.value) {
      refreshing.value = true;
    } else {
      loading.value = true;
    }
    error.value = '';
    try {
      const dependencyRequest =
        refreshDependencies || dependencies.value.length === 0
          ? listAdminDependencies()
          : Promise.resolve(dependencies.value);
      const [summary, runtimePage, dependencyResult] = await Promise.all([
        getAdminOverview(range.value, collectionScope.value),
        listAdminIssues({
          issueType: 'runtime',
          limit: RUNTIME_ISSUE_PAGE_SIZE,
          offset: (runtimeIssuePage.value - 1) * RUNTIME_ISSUE_PAGE_SIZE,
        }),
        dependencyRequest,
      ]);
      if (currentRequestId !== requestId) return;
      overview.value = summary;
      runtimeIssues.value = Array.isArray(runtimePage.records)
        ? runtimePage.records
        : [];
      runtimeIssueTotal.value = runtimePage.totalCount || 0;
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
    runtimeIssuePage,
    runtimeIssuePageSize: RUNTIME_ISSUE_PAGE_SIZE,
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
    issueTagColor,
    dependencyTagColor,
    openIssue,
    changeRange,
    changeCollectionScope,
    changeStructure,
    changeRuntimeIssuePage,
    load,
    router,
  };
}
