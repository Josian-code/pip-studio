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
    Long completedRunCount;
    Long successfulRunCount;
    Long failedRunCount;
    BigDecimal successRate;
    Long validItemCount;
    Long averageLatencyMillis;
}
