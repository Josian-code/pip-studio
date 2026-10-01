package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformAccountCredentialStateDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 账号凭据的无秘密 HTTP 投影，ID/CAS 采用十进制字符串。 */
public record PlatformAccountCredentialStateVO(
        @Schema(description = "空间 ID") String workspaceId,
        @Schema(description = "账号 ID") String accountId,
        @Schema(description = "身份版本") int identityVersion,
        @Schema(description = "授权版本") int authVersion,
        @Schema(description = "凭据 CAS 版本，无凭据时为空") String credentialVersion,
        @Schema(description = "missing/legacy/encrypted/keyUnavailable/unavailable") String storageStatus,
        @Schema(description = "存储协议，无凭据时为空") String cipherFormat,
        @Schema(description = "非秘密的读取密钥标识") String keyId,
        @Schema(description = "密文绑定及密钥配置就绪；未解密，不代表授权或可发送") boolean canReadEncrypted) {
    /** 不读取秘密，将安全快照转换为 HTTP 响应。 */
    public static PlatformAccountCredentialStateVO from(PlatformAccountCredentialStateDTO dto) {
        return new PlatformAccountCredentialStateVO(String.valueOf(dto.workspaceId()), String.valueOf(dto.accountId()),
                dto.identityVersion(), dto.authVersion(), dto.credentialVersion() == null ? null : dto.credentialVersion().toString(),
                dto.storageStatus(), dto.cipherFormat(), dto.keyId(), dto.canReadEncrypted());
    }
}
