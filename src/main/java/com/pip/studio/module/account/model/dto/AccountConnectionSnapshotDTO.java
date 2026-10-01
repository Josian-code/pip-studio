package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.AccountConnectionOperationEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 持久化于 Command 的无秘密输入；执行前后均与账号/存储当前版本比对。 */
public record AccountConnectionSnapshotDTO(
        @NotNull @Positive Long accountId,
        @NotBlank @Size(max = 64) String platformKey,
        @Size(max = 128) String strategyKey,
        @Size(max = 255) String externalIdentity,
        @NotNull @Positive Integer identityVersion,
        @NotNull @Positive Integer authVersion,
        @PositiveOrZero Long credentialVersion,
        @NotNull AccountConnectionOperationEnum operation,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        AccountConnectionRuleSnapshotDTO ruleSelection,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        PlatformProtocolBindingSnapshotDTO protocolBinding) {
    public AccountConnectionSnapshotDTO(Long accountId, String platformKey, String strategyKey, String externalIdentity,
            Integer identityVersion, Integer authVersion, Long credentialVersion, AccountConnectionOperationEnum operation) {
        this(accountId, platformKey, strategyKey, externalIdentity, identityVersion, authVersion, credentialVersion, operation, null, null);
    }
}
