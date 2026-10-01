package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 用户确认精确候选，目标位置与素材ID只能来自原冻结输入。 */
public record ContentImageEditAdoptForm(@NotNull @Positive Long workspaceId,
        @NotNull @Positive Long candidateId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedDocumentHash,
        @NotNull @PositiveOrZero Long expectedItemVersion) {
}
