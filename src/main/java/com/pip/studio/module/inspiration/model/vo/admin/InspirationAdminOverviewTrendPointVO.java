package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台运行趋势点。
 */
@Value
@Builder
public class InspirationAdminOverviewTrendPointVO {

    LocalDateTime bucketTime;
    Long runCount;
    Long scheduledRunCount;
    Long scheduledSuccessfulRunCount;
    Long scheduledPartialRunCount;
    Long scheduledFailedRunCount;
    Long scheduledRunningRunCount;
    Long completedRunCount;
    Long successfulRunCount;
    Long partialRunCount;
    Long failedRunCount;
    Long runningRunCount;
    Long authoritativeSnapshotCount;
    Long contentUpdatedCount;
    BigDecimal successRate;
    BigDecimal completionRate;
    Long validItemCount;
    Long averageLatencyMillis;
}
