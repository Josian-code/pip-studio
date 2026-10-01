package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/**
 * 无秘密的凭据配置确认摘要。
 *
 * @param commandId 受控动作
 * @param accountId 明确账号
 * @param externalIdentity 本次授权目标身份
 * @param status Command 状态
 * @param expiresAt 确认有效期，沿用 Command 的服务端时间
 */
public record AccountCredentialConfirmationDTO(Long commandId, Long accountId, String externalIdentity,
        String status, LocalDateTime expiresAt, AccountConnectionConfirmationTargetDTO target) {
    public AccountCredentialConfirmationDTO(Long commandId, Long accountId, String externalIdentity, String status, LocalDateTime expiresAt) {
        this(commandId, accountId, externalIdentity, status, expiresAt, null);
    }
}
