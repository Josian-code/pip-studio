package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 后台渠道治理数据库查询行。
 */
@Data
public class HotspotChannelGovernanceRow {

    private Long channelId;
    private String sourceScope;
    private Long workspaceId;
    private String sourceUrl;
    private Long templateChannelId;
    private String templateVersion;
    private Long subscriptionCount;
    private Long subscriptionWorkspaceCount;
    private Long platformId;
    private String channelKey;
    private String channelName;
    private String channelDescription;
    private String iconSourceUrl;
    private String iconStorageKey;
    private String sourceKind;
    private Boolean hotlistEnabled;
    private Boolean subscriptionEnabled;
    private Boolean hotlistCatalogVisible;
    private Boolean subscriptionCatalogVisible;
    private Boolean followable;
    private String entryType;
    private String collectPolicy;
    private String collectMode;
    private String adapterCode;
    private String authMode;
    private String credentialProfileKey;
    private Integer priority;
    private String platformKey;
    private String platformName;
    private String platformLogoSourceUrl;
    private String platformLogoStorageKey;
    private String region;
    private String language;
    private String regionOverride;
    private String languageOverride;
    private String timezoneOverride;
    private String contentType;
    private Boolean primaryHotlist;
    private String configSchemaVersion;
    private String configJson;
    private String metaJson;
    private String configStatus;
    private String lifecycleStatus;
    private String complianceStatus;
    private String homeUrl;
    private Integer refreshIntervalSeconds;
    private LocalDateTime nextCollectTime;
    private Boolean manualRequired;
    private String manualRequiredReason;
    private LocalDateTime manualRequiredTime;
    private String recoveryStatus;
    private String recoveryIncidentId;
    private LocalDateTime recoveryStartedTime;
    private Integer recoveryFailureCount;
    private Long recoveryRepairJobId;
    private String recoveryRepairJobStatus;
    private Long lastCollectRecordId;
    private Long lastSnapshotCollectRecordId;
    private BigDecimal heatWeight;
    private Integer sortWeight;
    private Long version;
    private LocalDateTime updateTime;
    private LocalDateTime lastSuccessTime;
    private LocalDateTime lastFailureTime;
    private String lastStage;
    private String lastStatus;
    private String lastStatusReason;
    private String lastRiskLevel;
    private BigDecimal lastQualityScore;
    private String lastQualityLevel;
    private String lastQualityReason;
    private String lastErrorCode;
    private String lastErrorMessage;
    private String lastTriggerType;
    private LocalDateTime lastStartedTime;
    private LocalDateTime lastFinishedTime;
    private Integer lastFetchedCount;
    private Integer lastInsertedCount;
    private Integer lastUpdatedCount;
    private Integer lastFailedCount;
    private String lastNextAction;
    private String lastDiagnosticJson;
}
