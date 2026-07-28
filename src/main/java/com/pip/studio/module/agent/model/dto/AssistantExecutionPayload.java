package com.pip.studio.module.agent.model.dto;

import java.util.List;

/**
 * 助手流式执行负载。
 *
 * @param message 用户消息
 * @param history 最近对话历史
 */
public record AssistantExecutionPayload(String message, List<AssistantExecutionHistoryItem> history) {

    /**
     * 空执行负载。
     *
     * @return 空执行负载
     */
    public static AssistantExecutionPayload empty() {
        return new AssistantExecutionPayload("", List.of());
    }
}
