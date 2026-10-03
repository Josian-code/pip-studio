package com.pip.studio.module.external.account.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 连接协议短生命周期输入，不进入 Command、Job 或前台。
 *
 * @param context 已复核的空间、账号和版本
 * @param platformKey 账号真实平台身份，由服务端冻结，不能由请求指定
 * @param externalIdentity 该连接方式的预期外部身份
 * @param secret 仅本次调用可用的秘密
 */
public record ConnectionCredentialRequest(PlatformCredentialContextDTO context, String platformKey, String externalIdentity,
                                         @JsonIgnore String secret,
                                         @JsonIgnore com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO protocolTarget,
                                         String bindingHash, String endpointProfileHash, Long credentialVersion) {
    public ConnectionCredentialRequest(PlatformCredentialContextDTO context, String platformKey, String externalIdentity, String secret) {
        this(context, platformKey, externalIdentity, secret, null, null, null, null);
    }
    @Override
    public String toString() {
        return "ConnectionCredentialRequest[redacted]";
    }
}
