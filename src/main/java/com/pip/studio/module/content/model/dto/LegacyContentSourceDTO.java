package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 已审阅的历史正文精确身份，不承载原文或媒体字节。 */
public record LegacyContentSourceDTO(
        @NotNull @Positive @Schema(description = "原历史作品 ID") Long contentItemId,
        @NotNull @Positive @Schema(description = "原历史主正文 ID") Long bodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户审阅的原正文摘要") String sourceHash) {
}
