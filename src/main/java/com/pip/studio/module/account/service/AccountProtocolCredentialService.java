package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolCredentialReadDTO;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

/** 原目标协议凭据 Owner；账号先于凭据加锁，提交后才由调用方访问供应商。 */
@Service
@RequiredArgsConstructor
public class AccountProtocolCredentialService {
    private final PlatformAccountIdentityService identities;
    private final AccountConnectionBindingService bindings;
    private final WorkspaceCredentialService credentials;

    /**
     * 按原发布包期待值读取 configured 凭据；不要求账号管理权限，不调用供应商。
     * 调用者不得持有该账号的未提交写锁，也不能在事务内等待网络。
     * @param context 当前真实空间和持久任务操作者
     * @param expected 原包的账号、身份/授权/凭据版本和协议绑定
     * @return 单次发布调用可用的脱敏内部 DTO
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public PlatformProtocolCredentialDTO readForDelivery(WorkspaceRequestContext context,
            PlatformProtocolCredentialReadDTO expected) {
        return read(context, expected, WorkspacePermissionEnum.PUBLISH_WRITE);
    }

    /**
     * 按原已受理 Attempt 读取查询凭据，发送场景停用不等于历史查询撤权。
     * 发布 Owner 必须先核对原 Attempt/包；本方法不授予发送、上传或连接验证权限。
     * @param context 当前请求的真实空间和操作者
     * @param expected 原包的账号、身份/授权/凭据版本和协议绑定
     * @return 仅交付结果查询客户端的短生命周期 DTO
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public PlatformProtocolCredentialDTO readForQuery(WorkspaceRequestContext context,
            PlatformProtocolCredentialReadDTO expected) {
        return read(context, expected, WorkspacePermissionEnum.PUBLISH_READ);
    }

    private PlatformProtocolCredentialDTO read(WorkspaceRequestContext context,
            PlatformProtocolCredentialReadDTO expected, WorkspacePermissionEnum permission) {
        if (context == null || context.getWorkspaceId() == null || context.getWorkspaceId() <= 0
                || context.getOperatorUserId() == null || context.getOperatorUserId() <= 0
                || expected == null || expected.accountId() == null || expected.accountId() <= 0
                || expected.identityVersion() <= 0 || expected.authVersion() <= 0
                || expected.credentialVersion() == null || expected.credentialVersion() < 0
                || expected.bindingSnapshot() == null) {
            throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_INVALID);
        }
        var account = identities.lockAccount(context, expected.accountId(), permission);
        var binding = expected.bindingSnapshot();
        if (!Objects.equals(account.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(account.getId(), expected.accountId())
                || !Objects.equals(account.getPlatformKey(), binding.platformKey())
                || !Objects.equals(account.getIdentityVersion(), expected.identityVersion())
                || !Objects.equals(account.getAuthVersion(), expected.authVersion())
                || account.getExternalAccountId() == null || account.getExternalAccountId().isBlank()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        var now = LocalDateTime.now(ZoneOffset.UTC);
        if (!(AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.getAuthStatus())
                || AccountAuthorizationStatusEnum.CREDENTIAL_VERIFIED.getValue().equals(account.getAuthStatus()))
                || account.getConnectionValidUntil() == null || !account.getConnectionValidUntil().isAfter(now)
                || account.getAuthExpiresAt() != null && !account.getAuthExpiresAt().isAfter(now)) {
            throw new BusinessException(Code.ACCOUNT_AUTHORIZATION_UNAVAILABLE);
        }
        bindings.requireAccountTarget(account, binding);
        bindings.target(binding);
        var client = bindings.client(account.getPlatformKey(), account.getConnectionStrategyKey(), binding);
        if (client.identityMode() != PlatformProtocolIdentityModeEnum.CONFIGURED) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_UNSUPPORTED);
        }
        String secret = credentials.readProtocolSecret(context, account, client.credentialType(),
                expected.credentialVersion(), permission);
        // 等待凭据锁期间部署控制也可能改变，解密结果不允许交给新的端点。
        bindings.target(binding);
        return new PlatformProtocolCredentialDTO(new PlatformCredentialContextDTO(account.getWorkspaceId(),
                account.getId(), account.getIdentityVersion(), account.getAuthVersion()), account.getPlatformKey(),
                account.getExternalAccountId(), expected.credentialVersion(), binding.bindingHash(),
                binding.endpointProfileHash(), secret);
    }
}
