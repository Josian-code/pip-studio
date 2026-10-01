package com.pip.studio.module.account.model.dto;

/**
 * 账号凭据存储状态，不读取秘密，不证明外部账号授权有效。
 *
 * @param workspaceId 空间 ID
 * @param accountId 账号 ID
 * @param identityVersion 身份版本
 * @param authVersion 授权版本
 * @param credentialVersion 存储 CAS 版本，未配置时为空
 * @param storageStatus 存储状态
 * @param cipherFormat 密文协议，未配置时为空
 * @param keyId 读取密钥标识，非秘密
 * @param canReadEncrypted 已加密、绑定一致且密钥已部署，未实际验证认证标签
 */
public record PlatformAccountCredentialStateDTO(Long workspaceId, Long accountId, int identityVersion,
        int authVersion, Long credentialVersion, String storageStatus, String cipherFormat, String keyId,
        boolean canReadEncrypted) {
}
