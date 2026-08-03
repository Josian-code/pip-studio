package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台运行趋势聚合行。
 */
@Data
public class InspirationAdminOverviewTrendRow {

    private LocalDateTime bucketTime;
    private Long completedRunCount;
    private Long successfulRunCount;
    private Long failedRunCount;
    private Long validItemCount;
    private Long totalLatencyMillis;
}
