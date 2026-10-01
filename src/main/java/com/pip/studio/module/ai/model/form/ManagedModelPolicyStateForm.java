package com.pip.studio.module.ai.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 独立启停，不修改已登记的调用条件或默认选择。 */
public record ManagedModelPolicyStateForm(
        @NotNull @Positive @Schema(description = "不可变策略 ID") Long policyId,
        @NotNull @PositiveOrZero @Schema(description = "读取时的控制 CAS 版本") Long expectedVersion,
        @NotNull @Schema(description = "是否允许后续选择；不是网络验证或收费生成授权") Boolean enabled) {
}
