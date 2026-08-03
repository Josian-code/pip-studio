package com.pip.studio.module.audit.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 系统后台审计日志摘要。
 */
@Value
@Builder
public class AuditLogSummaryDTO {

    Long auditId;
    Long operatorUserId;
    String resourceType;
    Long resourceId;
    String action;
    String beforeStatus;
    String afterStatus;
    String result;
    String code;
    Long commandId;
    Long jobId;
    String summaryJson;
    LocalDateTime createTime;
}
