package com.pip.studio.module.external.account.client;

import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO;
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
    public AccountConnectionProductDescriptionDTO productDescription() {
        var common = AccountConnectionProductDescriptionDTO.generic();
        return new AccountConnectionProductDescriptionDTO("微信公众号应用凭据", "使用公众号 AppID 与 AppSecret 检查接口凭据。需要有权获取并配置该公众号的应用凭据。",
                "AppID", "AppSecret", common.supportedOperations(),
                "检查成功仅证明 AppID 与 AppSecret 可取得接口凭据；不能据此确认公众号类型、已授权限或草稿写入资格。",
                common.disconnectMeaning());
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
