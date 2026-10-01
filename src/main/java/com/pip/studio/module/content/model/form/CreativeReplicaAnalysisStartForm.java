package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 用户确认已查看的原分析范围和独立报价。 */
public record CreativeReplicaAnalysisStartForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long commandId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedScopeHash) {
}
