package com.pip.studio.module.billing.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallEvidenceDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** 单次受控图片响应与可选原图资产引用；缺原图的回执只能待核对，不能按零结算。 */
public record QuotaImageReceiptDTO(
        @NotNull @Positive @Schema(description = "原图片策略 ID") Long policyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "原模型及固定单价摘要") String configurationHash,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "原图片步骤摘要") String inputHash,
        @NotNull @Valid @Schema(description = "本地响应观测，不证明外部账单") ManagedImageCallEvidenceDTO evidence,
        @Positive @Schema(description = "已归档的不可变原图素材 ID；失败或归档未知时为空") Long assetId,
        @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "素材原字节摘要；应与完整响应图片字节一致") String assetChecksum,
        @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @JsonFormat(shape = JsonFormat.Shape.STRING) @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "参考图编辑时冻结的内部额度；历史纯文本回执不写入此字段") BigDecimal referenceQuotaUnits) {
}
