package com.pip.studio.module.execution.model.dto;

import java.time.LocalDateTime;

/**
 * 全局授权命令只读引用，执行状态仍由 execution 持有。
 *
 * @param commandId 稳定命令 ID
 * @param requestId 原操作者的小写 UUID
 * @param status 待确认/成功/取消
 * @param scopeHash 原冻结请求摘要
 * @param requestJson 受限无秘密请求
 * @param resultJson 原成功结果，未成功为 {}
 * @param createdAt UTC 创建时间
 * @param confirmedAt UTC 确认时间，可空
 * @param expiresAt UTC 确认截止，不用于释放幂等键
 */
public record AdminPermissionCommandDTO(Long commandId, String requestId, String status, String scopeHash,
        String requestJson, String resultJson, LocalDateTime createdAt, LocalDateTime confirmedAt,
        LocalDateTime expiresAt) {}
