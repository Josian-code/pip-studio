package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台待处理问题。
 */
@Value
@Builder
public class InspirationAdminIssueVO {

    String issueType;
    String severity;
    String objectType;
    Long objectId;
    String objectKey;
    String objectName;
    Long platformId;
    String platformKey;
    String platformName;
    String reasonCode;
    String reasonSummary;
    Long affectedUserCount;
    Long affectedWorkspaceCount;
    LocalDateTime firstDetectedTime;
    LocalDateTime lastDetectedTime;
    LocalDateTime asOfTime;
}
