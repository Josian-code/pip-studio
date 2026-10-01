package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 清除本人对这份定稿的推荐标记，不影响其他成员。 */
public record PublishRecommendationFeedbackClearForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "精确冻结正文 ID") Long contentBodyId) {
}
