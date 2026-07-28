package com.pip.studio.module.billing.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 跨模块使用的实际用量记录引用快照。
 *
 * @param usageRecordId      用量记录 ID
 * @param workspaceId        工作空间 ID
 * @param commandId          Command ID
 * @param jobId              Job ID
 * @param usageCategory      用量分类
 * @param usageType          用量类型
 * @param actualCostUnits    实际成本额度
 * @param status             状态
 * @param traceId            Trace ID
 * @param createTime         创建时间
 */
public record UsageRecordRefDTO(
        Long usageRecordId,
        Long workspaceId,
        Long commandId,
        Long jobId,
        String usageCategory,
        String usageType,
        BigDecimal actualCostUnits,
        String status,
        String traceId,
        LocalDateTime createTime
) {
}
