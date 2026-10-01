package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 完整性封套；SHA-256 不是签名、来源可信度或可上线证明。 */
public record PlatformConfigPackageDTO(
        @NotNull @Valid @Schema(description = "无租户秘密的全局配置清单") PlatformConfigManifestDTO manifest,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "规范化 manifest 的 SHA-256；不包含封套本身") String packageHash
) {}
