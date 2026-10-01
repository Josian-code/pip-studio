package com.pip.studio.module.billing.model.dto;

import com.pip.studio.common.enums.QuotaBudgetStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 预算持久化快照，不是外部模型调用许可。 */
public record QuotaBudgetSnapshotDTO(
        @Schema(description = "预算预占 ID") Long reservationId,
        @Schema(description = "空间 ID") Long workspaceId,
        @Schema(description = "原始创作 Command ID") Long commandId,
        @Schema(description = "已确认的总上限") BigDecimal maximumUnits,
        @Schema(description = "剩余预占；包含已分配未结算的步骤") BigDecimal remainingUnits,
        @Schema(description = "已分配给非终态步骤的额度") BigDecimal allocatedUnits,
        @Schema(description = "累计已结算额度") BigDecimal consumedUnits,
        @Schema(description = "预算状态") QuotaBudgetStatusEnum status) {
}
