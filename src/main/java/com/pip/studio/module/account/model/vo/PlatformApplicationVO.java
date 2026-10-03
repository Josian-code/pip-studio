package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformApplicationRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** HTTP 平台应用摘要；应用凭据只返回引用和策略。 */
public record PlatformApplicationVO(
        @Schema(description = "应用 ID，十进制字符串") String id,
        String platformKey,
        String applicationKey,
        String applicationName,
        String credentialRef,
        String authType,
        String scopesJson,
        String callbackPolicy,
        String tokenRefreshPolicy,
        String revokePolicy,
        String externalIdentityMappingJson,
        String appVersion,
        String status,
        String disabledReason,
        @Schema(description = "CAS 版本，十进制字符串") String version
) {
    public static PlatformApplicationVO from(PlatformApplicationRefDTO value) {
        return new PlatformApplicationVO(
                String.valueOf(value.id()), value.platformKey(), value.applicationKey(),
                value.applicationName(), value.credentialRef(), value.authType(), value.scopesJson(),
                value.callbackPolicy(), value.tokenRefreshPolicy(), value.revokePolicy(),
                value.externalIdentityMappingJson(), value.appVersion(), value.status(),
                value.disabledReason(), String.valueOf(value.version()));
    }
}
