package com.pip.studio.module.audit.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 审计日志分页查询条件。
 */
@Value
@Builder
public class AuditLogQueryDTO {

    String resourceType;
    Long resourceId;
    String action;
    String result;
    LocalDateTime createdFrom;
    LocalDateTime createdTo;
    Integer limit;
    Integer offset;
}
