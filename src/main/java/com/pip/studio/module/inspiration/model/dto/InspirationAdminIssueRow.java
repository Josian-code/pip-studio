package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台问题聚合行。
 */
@Data
public class InspirationAdminIssueRow {

    private String issueType;
    private String severity;
    private Long channelId;
    private String channelKey;
    private String channelName;
    private Long platformId;
    private String platformKey;
    private String platformName;
    private String reasonCode;
    private String reasonSummary;
    private Long affectedUserCount;
    private Long affectedWorkspaceCount;
    private LocalDateTime firstDetectedTime;
    private LocalDateTime lastDetectedTime;
}
