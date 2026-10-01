package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 对当前定稿某个账号的明确不适合标记；不含长期画像修改。 */
public record PublishRecommendationFeedbackForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "精确冻结正文 ID") Long contentBodyId,
        @NotNull @Positive @Schema(description = "当前空间真实账号 ID") Long accountId) {
}
