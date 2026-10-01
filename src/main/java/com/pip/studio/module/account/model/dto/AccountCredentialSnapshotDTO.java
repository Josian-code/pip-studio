package com.pip.studio.module.account.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 配置秘密的非秘密授权快照；授权一次向该身份保存执行时提交的值，不是暂存某个 Secret。
 *
 * @param accountId 明确账号
 * @param platformKey 发布平台
 * @param externalIdentity 已记录外部身份，不允许执行阶段改目标
 * @param identityVersion 身份版本
 * @param authVersion 授权版本
 * @param credentialVersion 存储版本，可空
 * @param strategyKey 本次服务端选择的已实现策略
 */
public record AccountCredentialSnapshotDTO(
        @NotNull @Positive Long accountId,
        @NotBlank @Size(max = 64) String platformKey,
        @NotBlank @Size(max = 255) String externalIdentity,
        @NotNull @Positive Integer identityVersion,
        @NotNull @Positive Integer authVersion,
        @PositiveOrZero Long credentialVersion,
        @NotBlank @Size(max = 64) String strategyKey,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        AccountConnectionRuleSnapshotDTO ruleSelection,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        PlatformProtocolBindingSnapshotDTO protocolBinding) {
    public AccountCredentialSnapshotDTO(Long accountId, String platformKey, String externalIdentity,
            Integer identityVersion, Integer authVersion, Long credentialVersion, String strategyKey) {
        this(accountId, platformKey, externalIdentity, identityVersion, authVersion, credentialVersion, strategyKey, null, null);
    }
}
