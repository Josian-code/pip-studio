package com.pip.studio.module.audit.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计日志分页查询条件。
 */
@Value
@Builder
public class AuditLogQueryDTO {

    String resourceType;
    Long resourceId;
    String action;
    /** 可选动作集合，与单个 action 条件取交集。 */
    List<String> actions;
    String result;
    /** 可选结果集合，用于区分受理记录与后续完成审计。 */
    List<String> results;
    /** 关联执行编号，仅供业务记录精确关联。 */
    Long jobId;
    LocalDateTime createdFrom;
    LocalDateTime createdTo;
    Integer limit;
    Integer offset;
}
