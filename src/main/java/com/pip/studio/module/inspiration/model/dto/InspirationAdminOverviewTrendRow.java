package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台运行趋势聚合行。
 */
@Data
public class InspirationAdminOverviewTrendRow {

    private LocalDateTime bucketTime;
    private Long runCount;
    private Long scheduledRunCount;
    private Long scheduledSuccessfulRunCount;
    private Long scheduledPartialRunCount;
    private Long scheduledFailedRunCount;
    private Long scheduledRunningRunCount;
    private Long completedRunCount;
    private Long successfulRunCount;
    private Long partialRunCount;
    private Long failedRunCount;
    private Long runningRunCount;
    private Long authoritativeSnapshotCount;
    private Long contentUpdatedCount;
    private Long validItemCount;
    private Long totalLatencyMillis;
}
