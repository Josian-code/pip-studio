package com.pip.studio.module.external.account.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 仅在一次协议调用期间交付的秘密；不得持久化、返回 HTTP 或写入回执/日志。
 *
 * @param context 已锁定复核的空间、账号及原身份/授权版本
 * @param platformKey 原平台身份，不是可发布资格
 * @param externalIdentity 该账号连接协议使用的外部身份
 * @param credentialVersion 已复核的原凭据存储版本
 * @param bindingHash 原连接目标摘要
 * @param endpointProfileHash 原部署端点摘要
 * @param secret 短生命周期解密结果，不参与序列化或 toString
 */
public record PlatformProtocolCredentialDTO(PlatformCredentialContextDTO context, String platformKey,
        String externalIdentity, Long credentialVersion, String bindingHash, String endpointProfileHash,
        @JsonIgnore String secret) {
    @Override
    public String toString() {
        return "PlatformProtocolCredentialDTO[redacted]";
    }
}
