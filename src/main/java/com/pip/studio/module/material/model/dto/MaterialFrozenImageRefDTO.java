package com.pip.studio.module.material.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 来源快照中的单张参考图；对象 Key 只能由素材 Owner 校验后读取。 */
public record MaterialFrozenImageRefDTO(
        @Min(0) int sourceOrdinal,
        @NotBlank @Size(max = 1024) String storageKey,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String checksum,
        @NotNull @Pattern(regexp = "image/png|image/jpeg") String contentType,
        @Min(1) @Max(10_000_000) long sizeBytes,
        @Min(1) int widthPx,
        @Min(1) int heightPx) {
}
