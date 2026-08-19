package com.pip.studio.module.inspiration.model.vo.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台运行总览。
 */
@Value
@Builder
@Schema(name = "InspirationAdminOverviewVO", description = "资讯选题后台运行总览")
public class InspirationAdminOverviewVO {

    Long platformCount;
    Long hotlistPlatformCount;
    Long availableHotlistPlatformCount;
    Long noChannelPlatformCount;
    Long platformNewCount;
    Long channelCount;
    Long availableChannelCount;
    Long hotlistChannelCount;
    Long availableHotlistChannelCount;
    Long channelNewCount;
    Long hotlistRecentContentChannelCount;
    Long availableSubscriptionChannelCount;
    Long directlySubscribableChannelCount;
    Long parameterTemplateCount;
    Long manualRequiredChannelCount;
    Long abnormalChannelCount;
    Long expectedSupplyChannelCount;
    Long currentSupplyChannelCount;
    Long staleSupplyChannelCount;
    BigDecimal supplyAvailabilityRate;
    Long activeSubscriptionCount;
    Long activeSubscriptionWorkspaceCount;
    Long activeSubscribedChannelCount;
    Long activeSubscribedRecentContentChannelCount;
    Long completedRunCount;
    Long successfulRunCount;
    Long failedRunCount;
    Long emptyRunCount;
    BigDecimal successRate;
    Long averageLatencyMillis;
    LocalDateTime latestCollectFinishedTime;
    Long validItemCount;
    Long runtimeIncidentCount;
    Long governanceBacklogCount;
    Long newIssueCount;
    Long collectionFailedIssueCount;
    Long collectionOverdueIssueCount;
    Long noSnapshotIssueCount;
    Long longestOverdueSeconds;
    Long affectedSubscriptionCount;
    Long affectedWorkspaceCount;
    Long activeChannelItemCount;
    Long activeHotspotCount;
    Long multiChannelHotspotCount;
    Long crossPlatformHotspotCount;
    String range;
    String collectionScope;
    Long scheduledRunCount;
    Long scheduledSuccessCount;
    Long scheduledPartialCount;
    Long scheduledFailedCount;
    Long scheduledRunningCount;
    BigDecimal scheduleCompletionRate;
    Long currentBacklogCount;
    Long overdueBacklogCount;
    List<InspirationAdminOverviewTrendPointVO> trend;
    List<InspirationAdminOverviewTriggerVO> triggerBreakdown;
    List<InspirationAdminOverviewBreakdownVO> channelBreakdown;
    LocalDateTime windowStart;
    LocalDateTime windowEnd;
    LocalDateTime asOfTime;
}
