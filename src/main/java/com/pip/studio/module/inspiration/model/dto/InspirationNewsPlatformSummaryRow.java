package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台平台聚合数据库查询行。
 */
@Data
public class InspirationNewsPlatformSummaryRow {

    private Long platformId;
    private String platformKey;
    private String platformName;
    private String platformType;
    private String accessRegion;
    private Boolean nsfw;
    private String homeUrl;
    private String logoSourceUrl;
    private String logoStorageKey;
    private String logoStatus;
    private String logoSourceKind;
    private String logoQualityTier;
    private Integer logoWidth;
    private Integer logoHeight;
    private Boolean logoHotspotReady;
    private String aliasJson;
    private Boolean catalogVisible;
    private BigDecimal heatWeight;
    private Integer sortWeight;
    private Long version;
    private LocalDateTime updateTime;
    private String channelKeysJson;
    private String collectModesJson;
    private String channelTypesJson;
    private Integer channelCount;
    private Integer executableChannelCount;
    private Integer templateChannelCount;
    private Integer configuredHotlistChannelCount;
    private Integer availableHotlistChannelCount;
    private Integer configuredSubscriptionChannelCount;
    private Integer availableSubscriptionChannelCount;
    private Integer abnormalHotlistChannelCount;
    private Integer abnormalSubscriptionChannelCount;
    private Integer abnormalChannelCount;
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
    private LocalDateTime lastSuccessTime;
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
    private Long favoriteUserCount;
    private Long favoriteUserIncrement;
    private Long favoriteWorkspaceCount;
    private Long subscriptionCount;
    private Long subscriptionUserCount;
    private Long subscriptionUserIncrement;
    private Long subscriptionWorkspaceCount;
}
