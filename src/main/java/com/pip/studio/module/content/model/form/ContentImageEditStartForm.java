package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 只确认已审阅原报价，不接收重新生成的模型输入。 */
public record ContentImageEditStartForm(@NotNull @Positive Long workspaceId,
        @NotNull @Positive Long commandId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedScopeHash) {
}
