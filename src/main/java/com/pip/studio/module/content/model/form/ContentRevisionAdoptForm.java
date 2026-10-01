package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 采用独立生成候选；当前工作稿变化时拒绝覆盖，用户可另行复制候选。 */
public record ContentRevisionAdoptForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "作品 ID") Long contentItemId,
        @NotNull @PositiveOrZero @Schema(description = "当前作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "本作品的候选正文 ID") Long candidateBodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "已查看候选摘要") String expectedBodyHash) {
}
