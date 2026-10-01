package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 测试环境目录开关独立治理；不能用于真实平台。 */
public record PlatformTestCatalogControlForm(
        @NotBlank @Pattern(regexp = "test_[a-z0-9_]{1,58}") String platformKey,
        @NotNull Long expectedVersion,
        boolean enabled,
        @NotBlank @Size(max = 500) String reason
) {}
