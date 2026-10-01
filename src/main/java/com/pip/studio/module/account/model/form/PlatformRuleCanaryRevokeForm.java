package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 按已读场景 CAS 撤销唯一当前灰度，不触碰原验证或历史回执。 */
public record PlatformRuleCanaryRevokeForm(
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Positive Long canaryId,
        @NotNull @Positive Long expectedSceneVersion,
        @NotBlank @Size(max = 500) String reason
) {}
