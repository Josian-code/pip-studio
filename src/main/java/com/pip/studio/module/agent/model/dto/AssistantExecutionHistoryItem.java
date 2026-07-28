package com.pip.studio.module.agent.model.dto;

/**
 * 助手执行负载中的历史消息。
 *
 * @param role    消息角色
 * @param content 消息内容
 */
public record AssistantExecutionHistoryItem(String role, String content) {
}
