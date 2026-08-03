package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台审计日志响应。
 */
@Value
@Builder
public class InspirationAdminAuditVO {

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
