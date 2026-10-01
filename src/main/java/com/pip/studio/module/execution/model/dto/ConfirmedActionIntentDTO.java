package com.pip.studio.module.execution.model.dto;

/**
 * Owner 服务发起强制人工确认的同步动作，不携带秘密或替代 Owner 业务校验。
 *
 * @param commandType 稳定动作类型
 * @param accountId 明确目标账号 ID
 * @param idempotencyKey 空间内幂等键
 * @param requestJson 已冻结的非秘密输入；原文、Token 和密码不得写入
 */
public record ConfirmedActionIntentDTO(String commandType, Long accountId, String idempotencyKey, String requestJson) {
}
