package com.pip.studio.module.agent.model.vo;

import com.pip.studio.module.agent.model.dto.AssistantTarget;

/** 本人会话摘要。ID 使用十进制字符串，版本号用于偏好并发检查。 */
public record AssistantSessionVO(String sessionId, String title, String updatedAt, AssistantTarget target,
                                 Long version, String status) {}
