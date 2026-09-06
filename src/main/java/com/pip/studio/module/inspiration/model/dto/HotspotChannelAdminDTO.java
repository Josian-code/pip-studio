package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 后台热点渠道管理快照。
 */
@Value
@Builder
public class HotspotChannelAdminDTO {

    Long channelId;

    String sourceScope;

    Long workspaceId;

    String sourceUrl;

    Long templateChannelId;

    String templateVersion;

    Long subscriptionCount;

    Long subscriptionWorkspaceCount;

    Long platformId;

    String channelKey;

    String channelName;

    String channelDescription;

    String iconSourceUrl;

    String iconStorageKey;

    String sourceKind;

    String entryType;

    Boolean hotlistEnabled;

    Boolean subscriptionEnabled;

    Boolean hotlistCatalogVisible;

    Boolean subscriptionCatalogVisible;

    Boolean followable;

    Boolean hotlistDiscoverable;

    String hotlistDiscoverBlockReasonCode;

    Boolean subscriptionDiscoverable;

    String subscriptionDiscoverBlockReasonCode;

    String followBlockReasonCode;

    Boolean existingUserReadable;

    String readBlockReasonCode;

    List<String> channelProjectRefs;

    String channelProjectRefsJson;

    String collectMode;

    String collectPolicy;

    String adapterCode;

    String authMode;

    String credentialProfileKey;

    Integer priority;

    String platformKey;

    String platformName;

    String platformLogoSourceUrl;

    String platformLogoStorageKey;

    String region;

    String language;

    String regionOverride;

    String languageOverride;

    String timezoneOverride;

    String contentType;

    Boolean primaryHotlist;

    String defaultIndustry;

    String profileVersion;

    String profileJson;

    String boardKey;

    String collectionMode;

    String timeWindow;

    String mediaType;

    Integer sourceTopN;

    String sourceTimezone;

    String catalogStatus;

    String configStatus;

    String complianceStatus;

    String runtimeStatus;

    Boolean collectionAllowed;

    String robotsPolicy;

    String termsRisk;

    Boolean commercialUseAllowed;

    Boolean legalBlocked;

    String allowedCollectionModesJson;

    String runtimeBudgetJson;

    Integer refreshIntervalSeconds;

    String adaptiveRefreshAlgorithmVersion;

    String refreshReasonCode;

    Integer effectiveRefreshIntervalSeconds;

    Integer previousRefreshIntervalSeconds;

    Long changeIntervalEwmaSeconds;

    Integer unchangedStreak;

    Integer sourceHintSeconds;

    LocalDateTime refreshDecisionTime;

    LocalDateTime nextCollectTime;

    Long dataStalenessSeconds;

    Long maxStalenessSeconds;

    String dataStalenessStatus;

    LocalDateTime dataFreshnessTime;

    String activationStatus;

    Boolean manualRequired;

    String manualRequiredReason;

    LocalDateTime manualRequiredTime;
    /** 故障恢复阶段，与运营启停独立。 */
    String recoveryStatus;
    /** 当前或最近一次故障编号。 */
    String recoveryIncidentId;
    /** 本轮故障首次失败时间（UTC）。 */
    LocalDateTime recoveryStartedTime;
    /** 本轮实际采集失败次数，含首次失败。 */
    Integer recoveryFailureCount;
    /** 最近一次运营修复或 IT 验证 Job。 */
    Long recoveryRepairJobId;
    /** 修复任务真实执行状态。 */
    String recoveryRepairJobStatus;

    Long lastCollectRecordId;

    Long lastSnapshotCollectRecordId;

    java.math.BigDecimal heatWeight;

    Integer sortWeight;

    Long version;

    LocalDateTime updateTime;

    Boolean failureEvidenceAvailable;

    String failureEvidenceContentType;

    Long failureEvidenceSizeBytes;

    LocalDateTime failureEvidenceExpiresTime;

    Boolean recoveryAvailable;

    Integer manualWeight;

    Boolean authRequired;

    String antiBotLevel;

    String status;

    String licenseRisk;

    String healthStatus;

    String homeUrl;

    String rawConfigJson;

    String parserPrimaryEngine;

    String parserFallbackEngine;

    String parserShadowEngine;

    String parserSelectedEngine;

    String parserSelectedEngineVersion;

    Boolean parserFallbackAttempted;

    Boolean parserFallbackSucceeded;

    Boolean parserShadowAttempted;

    Boolean parserShadowSucceeded;

    Integer parserShadowDifferenceCount;

    Integer parserShadowSevereDifferenceCount;

    Boolean parserCandidateReady;

    Boolean parserRollbackRecommended;

    String parserDiagnosticJson;

    Boolean collectable;

    String collectBlockReasonCode;

    String collectBlockReason;

    Integer consecutiveSuccessCount;

    Integer consecutiveFailureCount;

    LocalDateTime lastSuccessTime;

    LocalDateTime lastFailureTime;

    String lastErrorCode;

    String lastErrorMessage;

    Long avgLatencyMillis;

    String lastRunTriggerType;

    String lastRunStatus;

    LocalDateTime lastRunStartedTime;

    LocalDateTime lastRunFinishedTime;

    Integer lastFetchedCount;

    Integer lastInsertedCount;

    Integer lastUpdatedCount;

    Integer lastFailedCount;

    String lastRunErrorCode;

    String lastRunErrorMessage;

    Long lastRunLatencyMillis;

    Integer qualityScore;

    String qualityLevel;

    String qualityReason;
}
