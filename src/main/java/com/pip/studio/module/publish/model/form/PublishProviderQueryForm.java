package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 用户只指定自己空间里的原已受理投稿，不提供地址或审核状态。 */
public record PublishProviderQueryForm(
        @NotNull @Positive @Schema(description = "工作空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "原投稿 Attempt ID") Long attemptId) {
}
