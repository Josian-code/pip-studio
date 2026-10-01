package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.CredentialMaintenanceOperationEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 发起凭据存储维护确认，不接受新秘密或客户端指定密钥。 */
public record CredentialMaintenancePrepareForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @Positive @Schema(description = "读取时的身份版本") Integer expectedIdentityVersion,
        @NotNull @Positive @Schema(description = "读取时的授权版本") Integer expectedAuthVersion,
        @NotNull @PositiveOrZero @Schema(description = "读取时的凭据 CAS 版本") Long expectedCredentialVersion,
        @NotNull @Schema(description = "migrate 仅历史明文；rotate 仅已加密凭据") CredentialMaintenanceOperationEnum operation,
        @NotBlank @Size(max = 100) @Schema(description = "本次维护幂等键，空间内唯一") String idempotencyKey) {
}
