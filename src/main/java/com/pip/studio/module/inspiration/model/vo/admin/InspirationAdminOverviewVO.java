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
    Long platformNewCount;
    Long channelCount;
    Long hotlistChannelCount;
    Long availableHotlistChannelCount;
    Long channelNewCount;
    Long hotlistRecentContentChannelCount;
    Long availableSubscriptionChannelCount;
    Long directlySubscribableChannelCount;
    Long parameterTemplateCount;
    Long manualRequiredChannelCount;
    Long abnormalChannelCount;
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
    Long activeChannelItemCount;
    Long activeHotspotCount;
    Long multiChannelHotspotCount;
    Long crossPlatformHotspotCount;
    String range;
    List<InspirationAdminOverviewTrendPointVO> trend;
    List<InspirationAdminOverviewBreakdownVO> channelBreakdown;
    LocalDateTime windowStart;
    LocalDateTime windowEnd;
    LocalDateTime asOfTime;
}
