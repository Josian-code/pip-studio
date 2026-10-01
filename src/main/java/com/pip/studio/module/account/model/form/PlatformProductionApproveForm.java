package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 独立管理员审阅扩大账号范围及整个执行集群的原件后明确批准正式开放。 */
public record PlatformProductionApproveForm(
        @NotNull @Positive Long workspaceId,
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Positive Long ruleBundleId,
        @NotNull Long expectedSceneVersion,
        @NotNull Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleHash,
        @NotNull @Positive Long verificationId,
        @NotNull @Positive Long artifactId,
        @NotNull @Positive Long artifactUploaderId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String artifactHash,
        @NotBlank @Size(max = 1000) String accountCoverageNote,
        @NotBlank @Size(max = 1000) String workerDeploymentNote,
        @AssertTrue boolean approveAllCompatibleAuthorizedAccounts,
        @NotNull LocalDateTime validUntilUtc,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String requestId,
        @NotBlank @Size(max = 500) String reason
) {}
