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
    Long templateChannelId;
    String templateVersion;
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
    /** healthy / self_healing / pending_operator / repairing / pending_it / observing。 */
    String recoveryStatus;
    /** 当前或最近一次故障编号，供 IT 定位。 */
    String recoveryIncidentId;
    /** 本轮故障开始时间（UTC）。 */
    LocalDateTime recoveryStartedTime;
    /** 本轮实际采集失败次数，含首次失败。 */
    Integer recoveryFailureCount;
    /** 最近修复或 IT 验证 Job ID。 */
    Long recoveryRepairJobId;
    /** 关联 Job 的真实状态，失败、超时或取消均需 IT 检查。 */
    String recoveryRepairJobStatus;
    BigDecimal heatWeight;
    Integer sortWeight;
    Long version;
    LocalDateTime updateTime;
    Long lastCollectRecordId;
    Long lastSnapshotCollectRecordId;
    LocalDateTime lastAttemptTime;
    LocalDateTime lastSnapshotTime;
    LocalDateTime lastSuccessTime;
    LocalDateTime lastFailureTime;
    String lastRunStatus;
    String lastErrorCode;
    String lastErrorMessage;
    LocalDateTime nextCollectTime;
    Long subscriptionCount;
    Long subscriptionWorkspaceCount;
    LocalDateTime asOfTime;
}
