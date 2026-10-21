package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 账号与授权事实快照，发送资格仍由规则、适配器、成品及最终确认共同判断。 */
public record PlatformAccountIdentityDTO(
        @Schema(description = "账号 ID") Long id,
        @Schema(description = "空间 ID") Long workspaceId,
        @Schema(description = "账号行 CAS 版本") Long version,
        @Schema(description = "发布平台稳定键") String platformKey,
        @Schema(description = "账号名称") String name,
        @Schema(description = "用户记录的外部账号身份") String externalAccountId,
        @Schema(description = "默认署名") String authorName,
        @Schema(description = "身份依据 unknown/userReported/providerVerified") String identityBinding,
        @Schema(description = "身份业务版本") int identityVersion,
        @Schema(description = "平台核实的身份；未验证时为空") String verifiedExternalIdentity,
        @Schema(description = "存储连接状态，configured 不等于授权通过") String authStatus,
        @Schema(description = "授权业务版本") int authVersion,
        @Schema(description = "服务端已记录的 scope，不是平台规则期望值") List<String> scopes,
        @Schema(description = "已验证授权有效期，UTC；未知时为空") LocalDateTime authExpiresAt,
        @Schema(description = "服务端记录的连接策略，可空") String connectionStrategyKey,
        @Schema(description = "是否有凭据引用；不表示能解密或当前有效") boolean credentialConfigured,
        @Schema(description = "用户维护的账号头像地址，可空；不替代平台目录 Logo") String avatarUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String displayName,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountType,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> preferredContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Boolean workspaceDefault,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountStatus,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) LocalDateTime lastCheckedAt
) {
    public PlatformAccountIdentityDTO(Long id, Long workspaceId, Long version, String platformKey, String name,
            String externalAccountId, String authorName, String identityBinding, int identityVersion,
            String verifiedExternalIdentity, String authStatus, int authVersion, List<String> scopes,
            LocalDateTime authExpiresAt, String connectionStrategyKey, boolean credentialConfigured, String avatarUrl) {
        this(id, workspaceId, version, platformKey, name, externalAccountId, authorName, identityBinding,
                identityVersion, verifiedExternalIdentity, authStatus, authVersion, scopes, authExpiresAt,
                connectionStrategyKey, credentialConfigured, avatarUrl, null, null, null, null, null, null, null);
    }
    /** 既有身份快照调用未提供账号头像时为空。 */
    public PlatformAccountIdentityDTO(Long id, Long workspaceId, Long version, String platformKey, String name,
            String externalAccountId, String authorName, String identityBinding, int identityVersion,
            String verifiedExternalIdentity, String authStatus, int authVersion, List<String> scopes,
            LocalDateTime authExpiresAt, String connectionStrategyKey, boolean credentialConfigured) {
        this(id, workspaceId, version, platformKey, name, externalAccountId, authorName, identityBinding,
                identityVersion, verifiedExternalIdentity, authStatus, authVersion, scopes, authExpiresAt,
                connectionStrategyKey, credentialConfigured, null);
    }
}
