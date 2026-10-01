package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 只确认精确冻结输入和编辑基线，不允许客户端提交价格、Prompt 或候选。 */
public record CreativeGenerationPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原不可变 BriefVersion") Long briefVersionId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户查看的原冻结输入摘要") String expectedInputHash,
        @NotNull @Positive @Schema(description = "现有中立作品") Long contentItemId,
        @NotNull @PositiveOrZero @Schema(description = "当前作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "当前工作行 ID") Long contentBodyId,
        @NotNull @PositiveOrZero @Schema(description = "当前工作行 CAS") Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "原工作行摘要") String expectedBodyHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "空间内永久 Command 幂等键，同键异参拒绝") String requestId) {
}
