package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 原工作稿和原控件选择；不接受浏览器提供的正文、Prompt 或模型配置。 */
public record ContentWorkbenchReviewForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long contentItemId,
        @NotNull @Positive Long contentBodyId,
        @NotNull @PositiveOrZero Long expectedItemVersion,
        @NotNull @PositiveOrZero Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedBodyHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}") String requestId,
        @NotNull @Pattern(regexp = "quality|humanize") String operation,
        @Pattern(regexp = "fast|deep") String aiTasteMode,
        @Pattern(regexp = "light|standard|deep") String reduceAiTier,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        @Pattern(regexp = "[a-f0-9]{64}") String confirmedQuote) {
    public ContentWorkbenchReviewForm {
        aiTasteMode = aiTasteMode == null ? "deep" : aiTasteMode;
        reduceAiTier = reduceAiTier == null ? "standard" : reduceAiTier;
    }
}
