package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.PlatformRuleReviewAssessmentDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 人工评审输入；说明是评审人的声明，不能替代真实联调事实。 */
public record PlatformRuleReviewForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}") String requestId,
        @NotNull @Positive Long workspaceId,
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Positive Long ruleBundleId,
        @NotNull Long expectedSceneVersion,
        @NotNull Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleHash,
        @NotBlank String decision,
        Long offlineRunId,
        Long controlledReceiptRunId,
        @Size(max = 16) List<@NotNull @Positive Long> evidenceIds,
        @Valid PlatformRuleReviewAssessmentDTO assessment,
        @NotBlank @Size(max = 500) String reason
) {}
