package com.pip.studio.module.execution.model.dto;

/**
 * 发布计划在最终确认事务内创建的单目标 Job 意图。
 *
 * @param commandId 已确认的发布 Command
 * @param accountId 明确的目标账号
 * @param jobKey 目标级幂等键
 * @param inputJson 仅包含发布计划、目标和包版本引用
 * @param message 用户可见的初始说明
 */
public record ConfirmedPublishJobIntentDTO(
        Long commandId,
        Long accountId,
        String jobKey,
        String inputJson,
        String message
) {
}
