package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 从本作品历史冻结行创建新工作副本；不得替换尚未处理的当前工作稿。 */
public record ContentRevisionReopenForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "作品 ID") Long contentItemId,
        @NotNull @PositiveOrZero @Schema(description = "当前作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "本作品的历史冻结正文 ID") Long sourceBodyId) {
}
