package com.pip.studio.module.billing.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 跨模块使用的额度预占引用快照。
 *
 * @param quotaReservationId 额度预占 ID
 * @param workspaceId        所属工作空间 ID
 * @param commandId          Command ID
 * @param walletId           钱包 ID
 * @param reservationType    预占类型
 * @param estimatedUnits     预估额度
 * @param reservedUnits      预占额度
 * @param exempted           是否免预占
 * @param exemptionReason    免预占原因
 * @param status             预占状态
 * @param releasedTime       释放时间
 * @param consumedTime       结算时间
 * @param traceId            追踪 ID
 * @param metaJson           扩展元数据 JSON
 * @param createTime         创建时间
 * @param updateTime         更新时间
 */
public record QuotaReservationRefDTO(
        Long quotaReservationId,
        Long workspaceId,
        Long commandId,
        Long walletId,
        String reservationType,
        BigDecimal estimatedUnits,
        BigDecimal reservedUnits,
        Boolean exempted,
        String exemptionReason,
        String status,
        LocalDateTime releasedTime,
        LocalDateTime consumedTime,
        String traceId,
        String metaJson,
        LocalDateTime createTime,
        LocalDateTime updateTime
) {
}
