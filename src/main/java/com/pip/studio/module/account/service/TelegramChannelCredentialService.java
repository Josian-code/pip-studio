package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountIdentityBindingEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.account.client.TelegramBotConnectionClient;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

/** 只在投递线程短暂读取已核实的确切频道，机器人令牌不进入发布包或任务。 */
@Service
@RequiredArgsConstructor
public class TelegramChannelCredentialService {
    private final PlatformAccountIdentityService identities;
    private final WorkspaceCredentialService credentials;

    @Transactional(rollbackFor = Exception.class)
    public ConnectionCredentialRequest require(WorkspaceRequestContext context, Long accountId, Integer identityVersion) {
        var row = identities.lockAccount(context, accountId, WorkspacePermissionEnum.PUBLISH_WRITE);
        var account = identities.snapshot(row);
        var now = LocalDateTime.now(ZoneOffset.UTC);
        if (!Objects.equals(account.workspaceId(), context.getWorkspaceId()) || !Objects.equals(account.id(), accountId)
                || !Objects.equals(account.identityVersion(), identityVersion)
                || !TelegramBotConnectionClient.PLATFORM.equals(account.platformKey())
                || !TelegramBotConnectionClient.STRATEGY.equals(account.connectionStrategyKey())
                || row.getConnectionBindingJson() != null
                || !AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.identityBinding())
                || account.externalAccountId() == null
                || !account.externalAccountId().equals(account.verifiedExternalIdentity())
                || !AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.authStatus())
                || account.authExpiresAt() == null || !account.authExpiresAt().isAfter(now)
                || row.getConnectionValidUntil() == null || !row.getConnectionValidUntil().isAfter(now)
                || !account.scopes().contains(TelegramBotConnectionClient.SCOPE)) {
            throw new BusinessException(Code.ACCOUNT_AUTHORIZATION_UNAVAILABLE);
        }
        // 同一事务已持有账号锁，按当前凭据版本读取，不能再用新事务重复锁定账号。
        var credential = credentials.state(row);
        if (!credential.canReadEncrypted() || credential.credentialVersion() == null
                || !Objects.equals(credential.workspaceId(), account.workspaceId()) || !Objects.equals(credential.accountId(), account.id())
                || credential.identityVersion() != account.identityVersion() || credential.authVersion() != account.authVersion()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        String token = credentials.readProtocolSecret(context, row, TelegramBotConnectionClient.CREDENTIAL_TYPE,
                credential.credentialVersion(), WorkspacePermissionEnum.PUBLISH_WRITE);
        if (token == null || token.isBlank()) throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        return new ConnectionCredentialRequest(new PlatformCredentialContextDTO(account.workspaceId(), account.id(),
                account.identityVersion(), account.authVersion()), account.platformKey(), account.externalAccountId(), token,
                null, null, null, credential.credentialVersion());
    }
}
