package com.pip.studio.module.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

/** 单张托管图片的冻结输入身份和最高额度；报价不授予模型调用许可。 */
public record ManagedImageStepQuoteDTO(
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "原步骤输入摘要") String inputHash,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "单张成功图片的预算上限；失败或结果未知需保留待核对") BigDecimal maximumQuotaUnits) {
}
