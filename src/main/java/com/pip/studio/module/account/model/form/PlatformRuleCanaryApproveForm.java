package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 独立批准原验证账号的灰度范围；不接受全空间或平台级受众。 */
public record PlatformRuleCanaryApproveForm(
        @NotNull @Positive Long workspaceId,
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Positive Long ruleBundleId,
        @NotNull @Positive Long verificationId,
        @NotNull @Positive Long platformAccountId,
        @NotNull @Positive Long expectedSceneVersion,
        @NotNull @Positive Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleHash,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String requestId,
        @NotBlank @Size(max = 500) String reason
) {}
