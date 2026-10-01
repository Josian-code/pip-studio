package com.pip.studio.module.account.model.dto;

/**
 * Mapper 的只读存储投影，不读取密文或明文列。
 *
 * @param credentialId 凭据内部 ID，不回传普通前台
 * @param platformAccountId 已绑定的账号 ID
 * @param version 存储 CAS 版本
 * @param credentialType 凭据用途
 * @param cipherFormat 存储协议
 * @param keyId 密钥标识
 * @param status 凭据启停状态
 * @param hasValue 是否存在非空存储值，不代表可解密
 */
public record CredentialStorageMetadataDTO(Long credentialId, Long platformAccountId, Long version,
        String credentialType, String cipherFormat, String keyId, String status, boolean hasValue) {
}
