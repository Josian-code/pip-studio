package com.pip.studio.module.ai.model.form;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 默认选择 CAS；停用默认模型不会自动选择其他模型。 */
public record ManagedModelDefaultForm(
        @NotNull @Schema(description = "默认模型角色") CreationModelRoleEnum role,
        @Positive @Schema(description = "预期当前默认 ID；为空表示当前应无默认") Long expectedDefaultId,
        @PositiveOrZero @Schema(description = "预期当前默认的控制版本；有默认 ID 时必填") Long expectedDefaultVersion,
        @Positive @Schema(description = "新默认 ID；为空表示明确清除默认") Long policyId,
        @PositiveOrZero @Schema(description = "选择新默认时必填该策略的 CAS 版本；清除时为空") Long expectedVersion) {
}
