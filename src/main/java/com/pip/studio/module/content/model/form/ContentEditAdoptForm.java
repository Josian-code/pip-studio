package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 审阅成功候选后采用；服务端再核对原工作行与作品头。 */
public record ContentEditAdoptForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long candidateId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedDocumentHash,
        @NotNull @PositiveOrZero Long expectedItemVersion) {
}
