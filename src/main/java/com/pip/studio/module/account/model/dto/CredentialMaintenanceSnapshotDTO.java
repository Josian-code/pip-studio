package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.CredentialMaintenanceOperationEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 确认绑定的非秘密存储维护快照，不保存凭据引用、秘密或密文。
 *
 * @param accountId 明确账号
 * @param identityVersion 身份版本
 * @param authVersion 授权版本
 * @param credentialVersion 凭据存储 CAS 版本
 * @param operation 显式迁移或轮换
 * @param targetKeyId 部署的目标加密密钥标识，执行时必须仍为当前写密钥
 */
public record CredentialMaintenanceSnapshotDTO(
        @NotNull @Positive Long accountId,
        @NotNull @Positive Integer identityVersion,
        @NotNull @Positive Integer authVersion,
        @NotNull @PositiveOrZero Long credentialVersion,
        @NotNull CredentialMaintenanceOperationEnum operation,
        @NotBlank @Size(max = 64) String targetKeyId) {
}
