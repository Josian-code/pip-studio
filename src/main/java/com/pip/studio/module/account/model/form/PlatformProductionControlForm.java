package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 正式目录开关引用已激活规则的批准；关闭无需批准，但仍需权限与 CAS。 */
public record PlatformProductionControlForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}") String platformKey,
        @NotNull Long expectedVersion,
        boolean enabled,
        @NotBlank @Size(max = 128) String sceneKey,
        @Positive Long productionApprovalId,
        @NotBlank @Size(max = 500) String reason
) {}
