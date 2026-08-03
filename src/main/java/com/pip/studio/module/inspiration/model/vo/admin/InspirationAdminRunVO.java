package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台采集记录响应。
 */
@Value
@Builder
public class InspirationAdminRunVO {

    Long recordId;
    Long channelId;
    String channelKey;
    String channelName;
    Long platformId;
    String platformKey;
    String platformName;
    Long workspaceId;
    Long jobId;
    String triggerType;
    String recordType;
    String collectMode;
    String adapterCode;
    String stage;
    String status;
    String statusReason;
    Boolean snapshotAuthoritative;
    LocalDateTime startedTime;
    LocalDateTime finishedTime;
    Long latencyMillis;
    Integer fetchedCount;
    Integer validCount;
    Integer invalidCount;
    Integer insertedCount;
    Integer updatedCount;
    Integer unchangedCount;
    Integer normalizedCount;
    Integer failedCount;
    Integer skippedCount;
    Integer observationCount;
    BigDecimal qualityScore;
    String qualityLevel;
    String qualityReason;
    String riskType;
    String riskLevel;
    String nextAction;
    String errorCode;
    String errorMessage;
    String executionSnapshotSummary;
    String diagnosticSummary;
}
