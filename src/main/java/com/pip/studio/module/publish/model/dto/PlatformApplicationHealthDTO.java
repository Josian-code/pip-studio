package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 平台应用分层诊断结果；不把 Worker 心跳或本地配置伪装成第三方健康。 */
public record PlatformApplicationHealthDTO(
        Long id,
        String platformKey,
        String applicationKey,
        String applicationName,
        String authType,
        String configurationStatus,
        boolean credentialRefPresent,
        List<String> adapterKeys,
        List<String> configuredAdapterKeys,
        String adapterStatus,
        String adapterHeartbeatAt,
        String accountAuthorizationStatus,
        String providerProbeStatus,
        String providerProbeReasonCode,
        String providerProbeAt,
        String overallStatus,
        String blockedReason,
        Long version
) {
    public PlatformApplicationHealthDTO {
        adapterKeys = List.copyOf(adapterKeys);
        configuredAdapterKeys = List.copyOf(configuredAdapterKeys);
    }
}
