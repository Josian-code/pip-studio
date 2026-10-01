package com.pip.studio.module.billing.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 文本步骤在获得调用许可前绑定的计价策略，只能由 AI Owner 提供。 */
public record QuotaTextPolicyRefDTO(
        @NotNull @Positive @Schema(description = "不可变托管模型策略 ID") Long policyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "模型及价格的不可变摘要，回执不能改用其他策略") String configurationHash) {
}
