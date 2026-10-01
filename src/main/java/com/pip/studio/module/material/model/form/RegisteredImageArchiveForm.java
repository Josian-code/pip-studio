package com.pip.studio.module.material.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 原素材 ID、已审阅摘要与永久请求键不能替换。 */
public record RegisteredImageArchiveForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long assetId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedSourceHash,
        @NotNull @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}") String requestId) {
}
