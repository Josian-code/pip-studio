package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 用户报告已完成客户端交接，不是平台公开发布声明。 */
public record PublishHandoffAcknowledgeForm(
        @NotNull @Positive @Schema(description = "工作空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "原发布计划 ID") Long planId,
        @NotNull @Positive @Schema(description = "明确目标 ID") Long planTargetId,
        @NotNull @Positive @Schema(description = "材料已就绪的 Attempt ID") Long attemptId) {
}
