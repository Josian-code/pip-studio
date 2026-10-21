package com.pip.studio.module.account.model.form;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
/** 日常目录启停；启用不授予发布能力。 */
public record SocialPlatformEnabledForm(
    @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}") @Schema(description = "平台标识") String platformKey,
    @NotNull @PositiveOrZero @Schema(description = "当前平台版本") Long expectedVersion,
    @NotNull @Schema(description = "是否启用平台目录和账号配置入口") Boolean enabled) {}
