package com.pip.studio.module.execution.model.dto;

/**
 * Owner 为已确认 Command 建立一个持久化任务；空间、操作者及账号从 Command 恢复。
 *
 * @param commandId 人工确认的动作
 * @param jobType 已实现任务类型
 * @param timeoutSeconds 领取租约秒数
 * @param maxAttempts 最大领取次数
 * @param message 无秘密的初始说明
 */
public record ConfirmedJobIntentDTO(Long commandId, String jobType, int timeoutSeconds, int maxAttempts, String message) {
}
