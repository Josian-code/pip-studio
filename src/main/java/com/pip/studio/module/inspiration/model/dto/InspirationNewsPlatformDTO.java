package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台平台聚合快照，按 platformKey 汇总渠道、采集、质量、热度能力和风险。
 */
@Value
@Builder
public class InspirationNewsPlatformDTO {

    String platformKey;

    String platformName;

    String region;

    String language;

    String contentType;

    String defaultIndustry;

    List<String> channelKeys;

    List<String> collectModes;

    List<String> channelTypes;

    List<String> defaultIndustries;

    Integer channelCount;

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
}
