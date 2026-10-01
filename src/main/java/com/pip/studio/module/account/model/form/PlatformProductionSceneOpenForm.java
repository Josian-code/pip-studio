package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 正式场景开放必须引用原激活事件的上线批准。 */
public record PlatformProductionSceneOpenForm(
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull Long expectedSceneVersion,
        @NotNull @Positive Long expectedRuleBundleId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleHash,
        @NotNull @Positive Long productionApprovalId,
        @NotBlank @Size(max = 500) String reason
) {}
