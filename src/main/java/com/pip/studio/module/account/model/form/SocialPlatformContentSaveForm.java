package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/** 平台建议与登记形式独立保存，不能修改连接定义或运行能力。 */
public record SocialPlatformContentSaveForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}") String platformKey,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Size(max = 500) String reason,
        @NotNull @Size(max = 4) java.util.List<String> declaredContentTypes,
        @Valid AccountContentDefaultsDTO contentDefaults) {}
