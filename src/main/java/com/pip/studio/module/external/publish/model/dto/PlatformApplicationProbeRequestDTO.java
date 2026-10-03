package com.pip.studio.module.external.publish.model.dto;

/**
 * 平台应用健康探测请求；只携带受控应用引用，不携带 Secret、Token 或租户账号数据。
 *
 * @param applicationId 平台应用内部标识
 * @param platformKey 平台稳定键
 * @param applicationKey 接入应用稳定键
 * @param authType 授权方式
 * @param credentialRef 受控凭据引用，不是凭据正文
 */
public record PlatformApplicationProbeRequestDTO(
        Long applicationId,
        String platformKey,
        String applicationKey,
        String authType,
        String credentialRef
) {
}
