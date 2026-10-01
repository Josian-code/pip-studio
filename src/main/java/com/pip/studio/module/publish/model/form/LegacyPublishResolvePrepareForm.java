package com.pip.studio.module.publish.model.form;

import com.pip.studio.common.enums.LegacyPublishOutcomeEnum;
import com.pip.studio.common.enums.PublishManualEvidenceSourceEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 核对结论必须绑定实际查看的原行摘要及上一核对代次。 */
public record LegacyPublishResolvePrepareForm(
        @NotNull @Positive Long workspaceId,
        @NotBlank @Pattern(regexp = "package|draft|receipt") String recordKind,
        @NotNull @Positive Long recordId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedSourceHash,
        @Positive Long expectedResolutionId,
        @NotNull LegacyPublishOutcomeEnum outcome,
        @NotNull PublishManualEvidenceSourceEnum evidenceSource,
        @Size(max = 256) String evidenceReference,
        @Size(max = 500) String note,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String requestId) { }
