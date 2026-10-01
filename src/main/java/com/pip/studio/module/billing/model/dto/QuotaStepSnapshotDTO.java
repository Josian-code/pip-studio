package com.pip.studio.module.billing.model.dto;

import com.pip.studio.common.enums.QuotaStepStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 步骤额度状态；重复 prepare 只能取得状态，不能因此再次调用模型。 */
public record QuotaStepSnapshotDTO(
        @Schema(description = "用量步骤 ID") Long stepId,
        @Schema(description = "预算预占 ID") Long reservationId,
        @Schema(description = "Job ID") Long jobId,
        @Schema(description = "稳定步骤键") String stepKey,
        @Schema(description = "步骤最大额度") BigDecimal maximumUnits,
        @Schema(description = "已报告实际用量；超出上限时仅记待核对，不自动扣除") BigDecimal reportedUnits,
        @Schema(description = "步骤状态") QuotaStepStatusEnum status) {
}
