package com.pip.studio.module.execution.model.dto;

import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** content Owner 发起的统一创作确认，只包含不可变输入引用和预算，不包含正文或秘密。 */
public record ConfirmedCreationIntentDTO(
        @Positive @Schema(description = "明确账号；通用创作为空") Long accountId,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "空间内创建幂等键") String idempotencyKey,
        @NotBlank @Size(max = 8192)
        @Schema(description = "冻结 BriefVersion 等白名单引用 JSON；Owner 负责其真实归属") String requestJson,
        @NotNull @Valid @Schema(description = "服务端计算、向用户展示并冻结的额度上限") CreationBudgetPolicyDTO budget) {
}
