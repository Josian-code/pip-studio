package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 资讯选题后台采集批次观测查询行。
 */
@Data
public class InspirationAdminObservationRow {

    private LocalDate observationDate;
    private Long observationId;
    private Long collectRecordId;
    private Long channelItemId;
    private Long hotspotItemId;
    private String itemTitle;
    private LocalDateTime capturedTime;
    private Boolean hitInRecord;
    private Integer rankNo;
    private Integer heatRankNo;
    private String heatSource;
    private String rawHeatText;
    private BigDecimal rawHeatValue;
    private BigDecimal heatScore;
    private Integer channelCoverageCount;
    private Integer platformCoverageCount;
    private String trendStatus;
    private String observationStatus;
    private String observationReason;
    private Integer missCount;
    private BigDecimal heatConfidence;
    private String heatReason;
    private String metricJson;
    private String trackingTier;
    private LocalDateTime trackingUntil;
}
