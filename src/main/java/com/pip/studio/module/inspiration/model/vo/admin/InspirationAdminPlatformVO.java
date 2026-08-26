package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台平台响应。
 */
@Value
@Builder
public class InspirationAdminPlatformVO {

    Long platformId;
    String platformKey;
    String platformName;
    String platformType;
    String accessRegion;
    Boolean nsfw;
    String homeUrl;
    String logoUrl;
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
    LocalDateTime asOfTime;
    List<String> channelKeys;
    List<String> collectModes;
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
    Integer collectableChannelCount;
    String healthStatus;
    String collectionStatus;
    String qualityLevel;
    Integer qualityScore;
    String qualityReason;
    String lastRunStatus;
    LocalDateTime lastRunFinishedTime;
    LocalDateTime lastSuccessTime;
    LocalDateTime nextCollectTime;
    Integer activeHotspotCount;
    Integer coverCoverageRate;
    Integer publishedAtCoverageRate;
    Integer heatEvidenceCoverageRate;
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
