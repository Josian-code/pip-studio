package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PlatformApplicationHealthDTO;

import java.util.List;

/** 平台应用分层诊断 HTTP 响应；不返回密钥、Token 或账号明细。 */
public record PlatformApplicationHealthVO(
        String id,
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
        String version
) {
    public static PlatformApplicationHealthVO from(PlatformApplicationHealthDTO value) {
        return new PlatformApplicationHealthVO(
                id(value.id()), value.platformKey(), value.applicationKey(), value.applicationName(),
                value.authType(), value.configurationStatus(), value.credentialRefPresent(), value.adapterKeys(),
                value.configuredAdapterKeys(), value.adapterStatus(), value.adapterHeartbeatAt(),
                value.accountAuthorizationStatus(),
                value.providerProbeStatus(), value.providerProbeReasonCode(), value.providerProbeAt(),
                value.overallStatus(),
                value.blockedReason(), id(value.version()));
    }

    private static String id(Long value) {
        return value == null ? null : String.valueOf(value);
    }
}
