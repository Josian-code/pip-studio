package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 用户明确从未确认计划中移出一个目标；包和请求历史仍保留。 */
public record PublishPlanTargetExcludeForm(
        @NotNull @Positive @Schema(description = "所属工作空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原发布计划 ID") Long planId,
        @NotNull @PositiveOrZero @Schema(description = "用户看到的计划 CAS") Long expectedPlanVersion,
        @NotNull @Positive @Schema(description = "要移出的计划目标 ID") Long targetId,
        @NotNull @PositiveOrZero @Schema(description = "用户看到的目标 CAS") Long expectedTargetVersion) {
}
