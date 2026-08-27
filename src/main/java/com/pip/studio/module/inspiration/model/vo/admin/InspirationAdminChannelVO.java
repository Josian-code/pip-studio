package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台渠道响应。
 */
@Value
@Builder
public class InspirationAdminChannelVO {

    Long channelId;
    String channelKey;
    String channelName;
    String channelDescription;
    String sourceScope;
    Long workspaceId;
    Long platformId;
    String platformKey;
    String platformName;
    String platformLogoUrl;
    String iconUrl;
    String sourceKind;
    String collectMode;
    String adapterCode;
    String authMode;
    String credentialStatus;
    String sourceUrlSummary;
    String homeUrl;
    String regionOverride;
    String languageOverride;
    String timezoneOverride;
    String entryType;
    Boolean hotlistEnabled;
    Boolean subscriptionEnabled;
    Boolean primaryHotlist;
    String recommendedInspirationType;
    Boolean hotlistCatalogVisible;
    Boolean subscriptionCatalogVisible;
    Boolean followable;
    Boolean collectable;
    String collectBlockReasonCode;
    Boolean hotlistDiscoverable;
    String hotlistDiscoverBlockReasonCode;
    Boolean subscriptionDiscoverable;
    String subscriptionDiscoverBlockReasonCode;
    String followBlockReasonCode;
    Boolean existingUserReadable;
    String readBlockReasonCode;
    String collectPolicy;
    String configSchemaVersion;
    Integer refreshIntervalSeconds;
    Integer priority;
    String lifecycleStatus;
    String configStatus;
    String complianceStatus;
    Boolean manualRequired;
    String manualRequiredReason;
    BigDecimal heatWeight;
    Integer sortWeight;
    Long version;
    LocalDateTime updateTime;
    Long lastCollectRecordId;
    Long lastSnapshotCollectRecordId;
    LocalDateTime lastAttemptTime;
    LocalDateTime lastSnapshotTime;
    LocalDateTime lastSuccessTime;
    String lastRunStatus;
    String lastErrorCode;
    String lastErrorMessage;
    LocalDateTime nextCollectTime;
    Long subscriptionCount;
    Long subscriptionWorkspaceCount;
    LocalDateTime asOfTime;
}
