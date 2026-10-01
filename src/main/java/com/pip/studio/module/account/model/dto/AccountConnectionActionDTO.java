package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/**
 * 连接动作的确认或任务引用，不返回秘密或外部原始响应。
 *
 * @param commandId 冻结意图 ID
 * @param accountId 明确目标账号
 * @param operation verify/refresh/disconnect
 * @param status 当前 Command 或已创建 Job 的状态
 * @param jobId 任务 ID；未提交或本地同步断开时为空
 * @param confirmationExpiresAt 首次执行确认截止时间，沿用 Command 的时间口径
 */
public record AccountConnectionActionDTO(Long commandId, Long accountId, String operation, String status,
        Long jobId, LocalDateTime confirmationExpiresAt, AccountConnectionConfirmationTargetDTO target) {
    public AccountConnectionActionDTO(Long commandId, Long accountId, String operation, String status, Long jobId, LocalDateTime expiresAt) {
        this(commandId, accountId, operation, status, jobId, expiresAt, null);
    }
}
