package com.pip.studio.module.agent.model.form;

import com.pip.studio.module.agent.model.dto.AssistantTarget;

/**
 * @param workspaceId 当前空间
 * @param sessionId 要清空、查询或停止的本人会话
 * @param requestId 幂等创建键或原轮次请求键
 * @param target 修改的默认执行器及设备
 * @param version 原会话或偏好版本
 */
public record AssistantSessionForm(Long workspaceId, Long sessionId, String requestId, AssistantTarget target, Long version) {}
