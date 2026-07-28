package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台平台聚合数据库查询行。
 */
@Data
public class InspirationNewsPlatformSummaryRow {

    private String platformKey;
    private String platformName;
    private String region;
    private String language;
    private String contentType;
    private String channelKeysJson;
    private String collectModesJson;
    private String channelTypesJson;
    private Integer channelCount;
    private Integer activeChannelCount;
    private Integer pausedChannelCount;
    private Integer restrictedChannelCount;
    private Integer authRequiredChannelCount;
    private Integer disabledChannelCount;
    private Integer collectableChannelCount;
    private String healthStatus;
    private Integer qualityScore;
    private String qualityLevel;
    private String qualityReason;
    private String collectionStatus;
    private String lastRunTriggerType;
    private String lastRunStatus;
    private LocalDateTime lastRunStartedTime;
    private LocalDateTime lastRunFinishedTime;
    private LocalDateTime nextCollectTime;
    private Integer fetchedCount24h;
    private Integer insertedCount24h;
    private Integer updatedCount24h;
    private Integer failedCount24h;
    private Integer activeHotspotCount;
    private Integer coverCoverageRate;
    private Integer publishedAtCoverageRate;
    private Integer heatEvidenceCoverageRate;
    private Boolean hasRankEvidence;
    private Boolean hasMetricEvidence;
    private Integer openRiskCount;
    private String highestRiskLevel;
    private String latestErrorCode;
    private String latestErrorMessage;
}
