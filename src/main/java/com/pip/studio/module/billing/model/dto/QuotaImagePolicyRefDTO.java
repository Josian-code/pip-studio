package com.pip.studio.module.billing.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 图片步骤在发送前冻结的单张固定价格策略引用。 */
public record QuotaImagePolicyRefDTO(
        @NotNull @Positive @Schema(description = "图片模型不可变策略 ID") Long policyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "包含单图价格和模型参数的配置摘要") String configurationHash) {
}
