package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 紧急停用只允许单向关闭指定场景；重新开放必须走独立规则治理。 */
public record PlatformSceneEmergencyDisableForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_.-]{1,127}")
        @Schema(description = "明确的全局场景键") String sceneKey,
        @NotNull @PositiveOrZero
        @Schema(description = "操作者读取场景时的 CAS 版本") Long expectedVersion,
        @NotBlank @Size(max = 500)
        @Schema(description = "紧急停用原因；不含账号凭据或私人内容") String reason
) {}
