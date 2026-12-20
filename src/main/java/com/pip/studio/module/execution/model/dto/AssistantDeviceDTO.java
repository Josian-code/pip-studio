package com.pip.studio.module.execution.model.dto;

import java.util.List;

/** 用户可查看的绑定和检测结果，不包括任何连接凭据、路径或模型密钥。时间单位为毫秒。 */
public record AssistantDeviceDTO(String deviceId, String name, String status, boolean online, String verification,
        Long expiresAt, Long lastSeenAt, Long checkedAt, boolean refreshing, List<Agent> agents) {
    /** 受支持内核的版本、登录状态及文本能力。 */
    public record Agent(String provider, String version, String status, String model) {}
}
