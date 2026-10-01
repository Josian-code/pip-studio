package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 用户明确接受生成条件及最高额度；不代表平台发送确认。 */
public record CreativeGenerationStartForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原生成 Command ID") Long commandId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "已查看的完整生成条件摘要，不能静默换摘要重试") String expectedScopeHash) {
}
