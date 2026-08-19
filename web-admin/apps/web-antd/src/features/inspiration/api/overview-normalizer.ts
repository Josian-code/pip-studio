import type {
  AdminOverview,
  AdminOverviewPayload,
  AdminOverviewTrendPoint,
} from './types';

function overviewCount(value: number | null | undefined, fallback = 0) {
  const parsed = Number(value);
  return Number.isFinite(parsed) ? Math.max(0, parsed) : fallback;
}

function overviewRate(
  value: number | null | undefined,
  numerator: number,
  denominator: number,
) {
  if (value === null || value === undefined) {
    return denominator > 0
      ? Math.min(100, Math.max(0, (numerator * 100) / denominator))
      : null;
  }
  const parsed = Number(value);
  if (Number.isFinite(parsed)) return Math.min(100, Math.max(0, parsed));
  return denominator > 0
    ? Math.min(100, Math.max(0, (numerator * 100) / denominator))
    : null;
}

function normalizeOverviewTrendPoint(
  item: Partial<AdminOverviewTrendPoint>,
): AdminOverviewTrendPoint {
  const completedRunCount = overviewCount(item.completedRunCount);
  const runningRunCount = overviewCount(item.runningRunCount);
  const scheduledRunCount = overviewCount(
    item.scheduledRunCount,
    completedRunCount + runningRunCount,
  );
  const successfulRunCount = overviewCount(item.successfulRunCount);
  const missingScheduledBreakdown =
    item.runCount === null || item.runCount === undefined;
  const runCount = overviewCount(
    item.runCount,
    completedRunCount + runningRunCount || scheduledRunCount,
  );

  return {
    bucketTime: item.bucketTime ?? null,
    runCount,
    scheduledRunCount,
    scheduledSuccessfulRunCount: overviewCount(
      item.scheduledSuccessfulRunCount,
      missingScheduledBreakdown ? successfulRunCount : 0,
    ),
    scheduledPartialRunCount: overviewCount(
      item.scheduledPartialRunCount,
      missingScheduledBreakdown ? overviewCount(item.partialRunCount) : 0,
    ),
    scheduledFailedRunCount: overviewCount(
      item.scheduledFailedRunCount,
      missingScheduledBreakdown ? overviewCount(item.failedRunCount) : 0,
    ),
    scheduledRunningRunCount: overviewCount(
      item.scheduledRunningRunCount,
      missingScheduledBreakdown ? runningRunCount : 0,
    ),
    completedRunCount,
    successfulRunCount,
    partialRunCount: overviewCount(item.partialRunCount),
    failedRunCount: overviewCount(item.failedRunCount),
    runningRunCount,
    authoritativeSnapshotCount: overviewCount(item.authoritativeSnapshotCount),
    contentUpdatedCount: overviewCount(item.contentUpdatedCount),
    successRate: overviewRate(
      item.successRate,
      successfulRunCount,
      completedRunCount,
    ),
    completionRate: overviewRate(
      item.completionRate,
      successfulRunCount,
      scheduledRunCount,
    ),
    validItemCount: overviewCount(item.validItemCount),
    averageLatencyMillis: item.averageLatencyMillis ?? null,
  };
}

/**
 * 归一化运行总览响应，并兼容尚未重启的旧后端进程缺少调度字段的情况。
 */
export function normalizeAdminOverview(
  payload: AdminOverviewPayload,
  range: '24h' | '7d',
  scope: 'all' | 'hotlist' | 'subscription',
): AdminOverview {
  const trend = (payload.trend || []).map(normalizeOverviewTrendPoint);
  const trendScheduled = trend.reduce(
    (sum, item) => sum + item.scheduledRunCount,
    0,
  );
  const trendScheduledSuccessful = trend.reduce(
    (sum, item) => sum + item.scheduledSuccessfulRunCount,
    0,
  );
  const trendScheduledPartial = trend.reduce(
    (sum, item) => sum + item.scheduledPartialRunCount,
    0,
  );
  const trendScheduledFailed = trend.reduce(
    (sum, item) => sum + item.scheduledFailedRunCount,
    0,
  );
  const trendScheduledRunning = trend.reduce(
    (sum, item) => sum + item.scheduledRunningRunCount,
    0,
  );
  const scheduledRunCount = overviewCount(
    payload.scheduledRunCount,
    trendScheduled || overviewCount(payload.completedRunCount),
  );
  const scheduledSuccessCount = overviewCount(
    payload.scheduledSuccessCount,
    trendScheduledSuccessful || overviewCount(payload.successfulRunCount),
  );
  const availableChannelCount = overviewCount(
    payload.availableChannelCount,
    Math.max(
      0,
      overviewCount(payload.channelCount) -
        overviewCount(payload.abnormalChannelCount),
    ),
  );
  const expectedSupplyChannelCount = overviewCount(
    payload.expectedSupplyChannelCount,
    availableChannelCount,
  );
  const staleSupplyChannelCount = overviewCount(
    payload.staleSupplyChannelCount,
    overviewCount(payload.runtimeIncidentCount),
  );
  const currentSupplyChannelCount = overviewCount(
    payload.currentSupplyChannelCount,
    Math.max(0, expectedSupplyChannelCount - staleSupplyChannelCount),
  );

  return {
    ...(payload as AdminOverview),
    availableChannelCount,
    expectedSupplyChannelCount,
    currentSupplyChannelCount,
    staleSupplyChannelCount,
    supplyAvailabilityRate: overviewRate(
      payload.supplyAvailabilityRate,
      currentSupplyChannelCount,
      expectedSupplyChannelCount,
    ),
    longestOverdueSeconds: overviewCount(payload.longestOverdueSeconds),
    affectedSubscriptionCount: overviewCount(payload.affectedSubscriptionCount),
    affectedWorkspaceCount: overviewCount(payload.affectedWorkspaceCount),
    range:
      payload.range === '24h' || payload.range === '7d' ? payload.range : range,
    collectionScope: payload.collectionScope || scope,
    scheduledRunCount,
    scheduledSuccessCount,
    scheduledPartialCount: overviewCount(
      payload.scheduledPartialCount,
      trendScheduledPartial,
    ),
    scheduledFailedCount: overviewCount(
      payload.scheduledFailedCount,
      trendScheduledFailed || overviewCount(payload.failedRunCount),
    ),
    scheduledRunningCount: overviewCount(
      payload.scheduledRunningCount,
      trendScheduledRunning,
    ),
    scheduleCompletionRate: overviewRate(
      payload.scheduleCompletionRate,
      scheduledSuccessCount,
      scheduledRunCount,
    ),
    currentBacklogCount: overviewCount(payload.currentBacklogCount),
    overdueBacklogCount: overviewCount(payload.overdueBacklogCount),
    trend,
    triggerBreakdown: payload.triggerBreakdown || [],
    channelBreakdown: payload.channelBreakdown || [],
  };
}
