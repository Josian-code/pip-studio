package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台总览聚合行。
 */
@Data
public class InspirationAdminOverviewRow {

    private Long platformCount;
    private Long hotlistPlatformCount;
    private Long availableHotlistPlatformCount;
    private Long noChannelPlatformCount;
    private Long platformNewCount;
    private Long channelCount;
    private Long availableChannelCount;
    private Long hotlistChannelCount;
    private Long availableHotlistChannelCount;
    private Long channelNewCount;
    private Long hotlistRecentContentChannelCount;
    private Long availableSubscriptionChannelCount;
    private Long directlySubscribableChannelCount;
    private Long parameterTemplateCount;
    private Long manualRequiredChannelCount;
    private Long abnormalChannelCount;
    private Long expectedSupplyChannelCount;
    private Long currentSupplyChannelCount;
    private Long staleSupplyChannelCount;
    private Long activeSubscriptionCount;
    private Long activeSubscriptionWorkspaceCount;
    private Long activeSubscribedChannelCount;
    private Long activeSubscribedRecentContentChannelCount;
    private Long completedRunCount;
    private Long successfulRunCount;
    private Long failedRunCount;
    private Long emptyRunCount;
    private Long totalLatencyMillis;
    private LocalDateTime latestCollectFinishedTime;
    private Long validItemCount;
    private Long runtimeIncidentCount;
    private Long governanceBacklogCount;
    private Long newIssueCount;
    private Long collectionFailedIssueCount;
    private Long collectionOverdueIssueCount;
    private Long noSnapshotIssueCount;
    private Long longestOverdueSeconds;
    private Long affectedSubscriptionCount;
    private Long affectedWorkspaceCount;
    private Long activeChannelItemCount;
    private Long activeHotspotCount;
    private Long multiChannelHotspotCount;
    private Long crossPlatformHotspotCount;
}
