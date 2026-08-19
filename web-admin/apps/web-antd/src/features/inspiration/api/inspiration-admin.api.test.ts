import { describe, expect, it } from 'vitest';

import { normalizeAdminOverview } from './overview-normalizer';

describe('normalizeAdminOverview', () => {
  it('restores scheduled trend values when an older backend omits the new fields', () => {
    const overview = normalizeAdminOverview(
      {
        abnormalChannelCount: 2,
        channelCount: 10,
        completedRunCount: 3,
        successfulRunCount: 2,
        failedRunCount: 1,
        runtimeIncidentCount: 2,
        trend: [
          {
            bucketTime: '2026-08-04T03:00:00',
            completedRunCount: 3,
            successfulRunCount: 2,
            failedRunCount: 1,
            validItemCount: 18,
          },
        ],
      },
      '24h',
      'all',
    );

    expect(overview.scheduledRunCount).toBe(3);
    expect(overview.scheduledSuccessCount).toBe(2);
    expect(overview.scheduleCompletionRate).toBeCloseTo(66.7, 1);
    expect(overview.availableChannelCount).toBe(8);
    expect(overview.expectedSupplyChannelCount).toBe(8);
    expect(overview.currentSupplyChannelCount).toBe(6);
    expect(overview.supplyAvailabilityRate).toBe(75);
    expect(overview.trend[0]).toMatchObject({
      runCount: 3,
      scheduledRunCount: 3,
      scheduledSuccessfulRunCount: 2,
      scheduledFailedRunCount: 1,
      successRate: 200 / 3,
      completionRate: 200 / 3,
    });
  });

  it('keeps a real zero-percent window on the curve', () => {
    const overview = normalizeAdminOverview(
      {
        trend: [
          {
            scheduledRunCount: 2,
            completedRunCount: 2,
            successfulRunCount: 0,
            failedRunCount: 2,
            validItemCount: 0,
          },
        ],
      },
      '24h',
      'hotlist',
    );

    expect(overview.trend[0]?.completionRate).toBe(0);
    expect(overview.trend[0]?.successRate).toBe(0);
    expect(overview.trend[0]?.runCount).toBe(2);
    expect(overview.trend[0]?.scheduledRunCount).toBe(2);
    expect(overview.trend[0]?.scheduledFailedRunCount).toBe(2);
  });

  it('keeps all-call and scheduled counters separate for the redesigned collection chart', () => {
    const overview = normalizeAdminOverview(
      {
        channelCount: 12,
        availableChannelCount: 11,
        expectedSupplyChannelCount: 10,
        currentSupplyChannelCount: 8,
        staleSupplyChannelCount: 2,
        longestOverdueSeconds: 7200,
        affectedSubscriptionCount: 6,
        affectedWorkspaceCount: 4,
        scheduledRunCount: 4,
        trend: [
          {
            runCount: 7,
            scheduledRunCount: 4,
            scheduledSuccessfulRunCount: 3,
            scheduledPartialRunCount: 1,
            completedRunCount: 6,
            successfulRunCount: 5,
            partialRunCount: 1,
            failedRunCount: 0,
            runningRunCount: 1,
            validItemCount: 42,
          },
        ],
        triggerBreakdown: [
          {
            triggerType: 'first_follow',
            runCount: 3,
            successfulRunCount: 2,
            failedRunCount: 0,
            validItemCount: 20,
          },
        ],
      },
      '7d',
      'subscription',
    );

    expect(overview.availableChannelCount).toBe(11);
    expect(overview.supplyAvailabilityRate).toBe(80);
    expect(overview.longestOverdueSeconds).toBe(7200);
    expect(overview.affectedSubscriptionCount).toBe(6);
    expect(overview.affectedWorkspaceCount).toBe(4);
    expect(overview.collectionScope).toBe('subscription');
    expect(overview.trend[0]).toMatchObject({
      runCount: 7,
      scheduledRunCount: 4,
      scheduledSuccessfulRunCount: 3,
      scheduledPartialRunCount: 1,
      successRate: 500 / 6,
    });
    expect(overview.triggerBreakdown[0]?.runCount).toBe(3);
  });
});
