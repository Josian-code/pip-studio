package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/** 只保存无秘密对接定义，不能覆盖平台资料或租户参数。 */
public record SocialPlatformConnectionConfigSaveForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}") String platformKey,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Size(max = 500) String reason,
        @NotNull @Valid PlatformConnectionConfigSpecDTO connectionConfig) {}
