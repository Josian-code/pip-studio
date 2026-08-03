package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台采集记录查询行。
 */
@Data
public class InspirationAdminRunRow {

    private Long recordId;
    private Long channelId;
    private String channelKey;
    private String channelName;
    private Long platformId;
    private String platformKey;
    private String platformName;
    private Long workspaceId;
    private Long jobId;
    private String triggerType;
    private String recordType;
    private String collectMode;
    private String adapterCode;
    private String stage;
    private String status;
    private String statusReason;
    private Boolean snapshotAuthoritative;
    private LocalDateTime startedTime;
    private LocalDateTime finishedTime;
    private Integer fetchedCount;
    private Integer validCount;
    private Integer invalidCount;
    private Integer insertedCount;
    private Integer updatedCount;
    private Integer unchangedCount;
    private Integer normalizedCount;
    private Integer failedCount;
    private Integer skippedCount;
    private Integer observationCount;
    private BigDecimal qualityScore;
    private String qualityLevel;
    private String qualityReason;
    private String riskType;
    private String riskLevel;
    private String nextAction;
    private String errorCode;
    private String errorMessage;
    private String executionSnapshotJson;
    private String diagnosticJson;
}
