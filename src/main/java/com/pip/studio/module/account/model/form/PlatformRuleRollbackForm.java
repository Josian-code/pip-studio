package com.pip.studio.module.account.model.form;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 将明确指定的历史兼容规则恢复为场景当前生效版本。 */
public record PlatformRuleRollbackForm(
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Positive Long targetRuleBundleId,
        @NotNull @Positive Long verificationId,
        @NotNull @Positive Long expectedCurrentRuleBundleId,
        @NotNull Long expectedSceneVersion,
        @NotNull Long expectedTargetRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedTargetRuleHash,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String requestId,
        @NotBlank @Size(max = 500) String reason,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Positive Long productionApprovalId
) {}
