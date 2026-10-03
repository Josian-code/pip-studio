package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 平台接入应用维护参数；Secret 只能通过凭据维护链路写入。 */
public record PlatformApplicationSaveForm(
        Long applicationId,
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{1,63}") String platformKey,
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_.-]{1,127}") String applicationKey,
        @NotBlank @Size(max = 128) String applicationName,
        @Size(max = 255) String credentialRef,
        @NotBlank @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{1,63}") String authType,
        @NotBlank @Size(max = 4000) String scopesJson,
        @Size(max = 1000) String callbackPolicy,
        @Size(max = 1000) String tokenRefreshPolicy,
        @Size(max = 1000) String revokePolicy,
        @Size(max = 4000) String externalIdentityMappingJson,
        @Size(max = 128) String appVersion,
        @NotBlank @Pattern(regexp = "active|disabled") String status,
        @Size(max = 500) String disabledReason,
        Long expectedVersion,
        @NotBlank @Size(max = 500) String reason
) {
    @Schema(description = "平台稳定标识")
    public String platformKey() {
        return platformKey;
    }
}
