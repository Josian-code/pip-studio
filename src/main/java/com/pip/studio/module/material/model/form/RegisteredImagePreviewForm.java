package com.pip.studio.module.material.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 只解析素材库已登记的空间对象，不下载任意外链。 */
public record RegisteredImagePreviewForm(
        @NotNull @Positive Long workspaceId,
        @Positive Long assetId,
        @NotBlank @Size(max = 2048) String reference) {
}
