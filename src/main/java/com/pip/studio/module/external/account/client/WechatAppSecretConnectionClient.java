package com.pip.studio.module.external.account.client;

import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/** AppID/Secret 协议实现，不能据 Token 成功推导公众号类型或草稿写入权限。 */
@Component
@RequiredArgsConstructor
public class WechatAppSecretConnectionClient implements AccountConnectionClient {
    /** 微信公众号协议不得接受其他平台配置借用 AppID/Secret。 */
    private static final String PLATFORM_KEY = "wechat_mp";
    private final WechatAccessTokenClient tokenClient;

    @Override
    public String strategyKey() {
        return "wechat_app_secret";
    }

    @Override
    public Set<String> platformKeys() {
        return Set.of(PLATFORM_KEY);
    }

    @Override
    public String credentialType() {
        return "wechat_mp_secret";
    }

    @Override
    public boolean supportsManualSecret() {
        return true;
    }

    @Override
    public boolean verifiedAccountIdentityIsApplicationIdentity() {
        return true;
    }

    @Override
    public AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) throws InterruptedException {
        if (request == null || !PLATFORM_KEY.equals(request.platformKey())) {
            throw new IllegalArgumentException("账号平台与微信公众号连接协议不匹配");
        }
        var token = tokenClient.accessToken(request.context(), request.externalIdentity(), request.secret(), true);
        return new AccountConnectionVerificationDTO(request.externalIdentity(), Instant.now(),
                token.getExpiresAt(), false, List.of(), null);
    }
}
