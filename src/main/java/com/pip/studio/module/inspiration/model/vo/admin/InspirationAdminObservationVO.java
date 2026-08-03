package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 资讯选题后台采集批次观测响应。
 */
@Value
@Builder
public class InspirationAdminObservationVO {

    LocalDate observationDate;
    Long observationId;
    Long collectRecordId;
    Long channelItemId;
    Long hotspotItemId;
    String itemTitle;
    LocalDateTime capturedTime;
    Boolean hitInRecord;
    Integer rankNo;
    Integer heatRankNo;
    String heatSource;
    String rawHeatText;
    BigDecimal rawHeatValue;
    BigDecimal heatScore;
    Integer channelCoverageCount;
    Integer platformCoverageCount;
    String trendStatus;
    String observationStatus;
    String observationReason;
    Integer missCount;
    BigDecimal heatConfidence;
    String heatReason;
    String metricJson;
    String trackingTier;
    LocalDateTime trackingUntil;
}
