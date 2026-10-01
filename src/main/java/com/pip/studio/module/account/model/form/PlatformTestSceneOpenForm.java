package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 仅开放已激活规则的测试场景，规则生效和场景开放分别审计。 */
public record PlatformTestSceneOpenForm(
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull Long expectedSceneVersion,
        @NotNull @Positive Long expectedRuleBundleId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleHash,
        @NotBlank @Size(max = 500) String reason
) {}
