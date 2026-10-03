package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 平台应用脱敏摘要，不返回 Secret、Token 或凭据正文。 */
public record PlatformApplicationRefDTO(
        Long id,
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
        Long version
) {}
