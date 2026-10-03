package com.pip.studio.module.account.model.dto;

/** 供后台诊断使用的平台应用摘要；不包含密钥或租户账号数据。 */
public record PlatformApplicationHealthInputDTO(
        Long id,
        String platformKey,
        String applicationKey,
        String applicationName,
        String credentialRef,
        String authType,
        String status,
        Long version
) {
}
