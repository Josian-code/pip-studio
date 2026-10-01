package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 原图明确未发送时，为一张冻结图片准备新的确认与预算；不得携带 Prompt 或价格。 */
public record CreativeImageRetryPrepareForm(
        @NotNull @Positive @Schema(description = "明确工作空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "上一次图片生成 Command") Long parentCommandId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户查看的上次条件摘要") String expectedParentScopeHash,
        @NotNull @Pattern(regexp = "image\\.compose\\.(?:[1-9]|1[0-9]|20)")
        @Schema(description = "原冻结单图位置，不是新调用的步骤键") String stepKey,
        @NotNull @PositiveOrZero @Schema(description = "当前作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "当前工作行 ID") Long contentBodyId,
        @NotNull @PositiveOrZero @Schema(description = "当前工作行 CAS") Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "当前工作行原样摘要") String expectedBodyHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "新意图永久请求键，相同键异参拒绝") String requestId) {
}
