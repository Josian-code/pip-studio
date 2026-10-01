package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 用户确认已显示的原发散条件与最高额度，不接受执行时换模型或换输入。 */
public record SubscriptionExpansionStartForm(
        @NotNull @Positive @Schema(description = "明确 Workspace") Long workspaceId,
        @NotNull @Positive @Schema(description = "原准备 Command") Long commandId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "用户实际查看的冻结条件摘要") String expectedScopeHash) {
}
