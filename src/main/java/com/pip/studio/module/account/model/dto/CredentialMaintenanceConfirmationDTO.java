package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/**
 * 凭据维护待确认动作，不包含秘密。
 *
 * @param commandId 需要用户确认的 Command ID
 * @param accountId 绑定账号
 * @param status 当前 Command 状态
 * @param operation 存储操作
 * @param targetKeyId 非秘密目标密钥标识
 * @param expiresAt 确认有效期，使用系统数据库时间口径
 */
public record CredentialMaintenanceConfirmationDTO(Long commandId, Long accountId, String status, String operation,
        String targetKeyId, LocalDateTime expiresAt) {
}
