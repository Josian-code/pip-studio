package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 通用账号详情，ID/CAS 以字符串传输，秘密和凭据引用不进入 HTTP 响应。 */
public record PlatformAccountIdentityVO(
        @Schema(description = "账号 ID，十进制字符串") String id,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "账号 CAS 版本，十进制字符串") String version,
        @Schema(description = "发布平台稳定键") String platformKey,
        @Schema(description = "账号名称") String name,
        @Schema(description = "用户记录的外部身份") String externalAccountId,
        @Schema(description = "默认署名") String authorName,
        @Schema(description = "身份依据 unknown/userReported/providerVerified") String identityBinding,
        @Schema(description = "身份业务版本") int identityVersion,
        @Schema(description = "已验证平台身份，未知时为空") String verifiedExternalIdentity,
        @Schema(description = "存储连接状态，configured 仅代表配置存在") String authStatus,
        @Schema(description = "授权业务版本") int authVersion,
        @Schema(description = "已记录授权范围") List<String> scopes,
        @Schema(description = "已记录授权有效期，UTC") LocalDateTime authExpiresAt,
        @Schema(description = "连接策略标识，可空") String connectionStrategyKey,
        @Schema(description = "存在凭据引用，不表示可发送") boolean credentialConfigured,
        @Schema(description = "账号头像地址，可空") String avatarUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String displayName,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountType,
        List<String> preferredContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Boolean workspaceDefault,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountStatus,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) LocalDateTime lastCheckedAt
) {
    /** 转换公开快照，不读取或输出秘密。 */
    public static PlatformAccountIdentityVO from(PlatformAccountIdentityDTO ref) {
        return new PlatformAccountIdentityVO(String.valueOf(ref.id()), String.valueOf(ref.workspaceId()),
                String.valueOf(ref.version()), ref.platformKey(), ref.name(), ref.externalAccountId(), ref.authorName(),
                ref.identityBinding(), ref.identityVersion(), ref.verifiedExternalIdentity(), ref.authStatus(),
                ref.authVersion(), ref.scopes(), ref.authExpiresAt(), ref.connectionStrategyKey(), ref.credentialConfigured(),
                ref.avatarUrl(), ref.displayName(), ref.accountUrl(), ref.accountType(), ref.preferredContentTypes(),
                ref.workspaceDefault(), ref.accountStatus(), ref.lastCheckedAt());
    }
}
