package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台平台聚合快照，按 platformKey 汇总渠道、采集、质量、热度能力和风险。
 */
@Value
@Builder
public class InspirationNewsPlatformDTO {

    Long platformId;

    String platformKey;

    String platformName;

    String platformType;

    String accessRegion;

    Boolean nsfw;

    String homeUrl;

    String logoSourceUrl;

    String logoStorageKey;

    String logoStatus;

    String logoSourceKind;

    String logoQualityTier;

    Integer logoWidth;

    Integer logoHeight;

    Boolean logoHotspotReady;

    List<String> aliases;

    Boolean catalogVisible;

    BigDecimal heatWeight;

    Integer sortWeight;

    Long version;

    LocalDateTime updateTime;

    String defaultIndustry;

    List<String> channelKeys;

    List<String> collectModes;

    List<String> channelTypes;

    List<String> defaultIndustries;

    Integer channelCount;

    Integer executableChannelCount;

    Integer templateChannelCount;

    Integer configuredHotlistChannelCount;

    Integer availableHotlistChannelCount;

    Integer configuredSubscriptionChannelCount;

    Integer availableSubscriptionChannelCount;

    Integer abnormalHotlistChannelCount;

    Integer abnormalSubscriptionChannelCount;

    Integer abnormalChannelCount;

    Integer activeChannelCount;

    Integer pausedChannelCount;

    Integer restrictedChannelCount;

    Integer authRequiredChannelCount;

    Integer disabledChannelCount;

    Integer collectableChannelCount;

    String healthStatus;

    Integer qualityScore;

    String qualityLevel;

    String qualityReason;

    String collectionStatus;

    String lastRunTriggerType;

    String lastRunStatus;

    LocalDateTime lastRunStartedTime;

    LocalDateTime lastRunFinishedTime;

    LocalDateTime lastSuccessTime;

    LocalDateTime nextCollectTime;

    Integer fetchedCount24h;

    Integer insertedCount24h;

    Integer updatedCount24h;

    Integer failedCount24h;

    Integer activeHotspotCount;

    Integer coverCoverageRate;

    Integer publishedAtCoverageRate;

    Integer heatEvidenceCoverageRate;

    Boolean hasRankEvidence;

    Boolean hasMetricEvidence;

    String heatVersion;

    Integer openRiskCount;

    String highestRiskLevel;

    String latestErrorCode;

    String latestErrorMessage;

    Long favoriteUserCount;

    Long favoriteUserIncrement;

    Long favoriteWorkspaceCount;

    Long subscriptionCount;

    Long subscriptionUserCount;

    Long subscriptionUserIncrement;

    Long subscriptionWorkspaceCount;
}
