package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 确认用户已查看的原编辑报价，不重新编译模型输入。 */
public record ContentEditStartForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long commandId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedScopeHash) {
}
