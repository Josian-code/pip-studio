package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 一个工作行只能冻结一次；原行身份及原 CAS 组成可重放的冻结条件。 */
public record ContentRevisionFreezeForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "作品 ID") Long contentItemId,
        @NotNull @PositiveOrZero @Schema(description = "首次冻结前作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "当前工作行 ID") Long contentBodyId,
        @NotNull @PositiveOrZero @Schema(description = "首次冻结前工作行 CAS") Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户查看的完整正文摘要") String expectedBodyHash) {
}
