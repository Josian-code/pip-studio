package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.AccountConnectionStateDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;

/** 无秘密连接事实查询，与连接编排分离，避免规则选择→灰度治理→连接编排的依赖环。 */
@Service
@RequiredArgsConstructor
public class AccountConnectionStateQueryService {
    /** 正常账号查询状态，不包括软删除账号。 */
    private static final String ACTIVE_STATUS = "active";
    private final TbPlatformAccountMapper accounts;
    private final PlatformAccountIdentityService identities;
    private final WorkspaceCredentialService credentials;
    private final WorkspaceService workspaces;
    private final PlatformProtocolBindingService bindings;
    private final ObjectMapper mapper;
    private final List<AccountConnectionClient> clients;

    /** 读取已有连接证据；不解密、不选择规则、不调用平台或创建任务。 */
    public AccountConnectionStateDTO state(WorkspaceRequestContext context, Long accountId) {
        return state(account(context, accountId));
    }

    AccountConnectionStateDTO state(TbPlatformAccount account) {
        var credential = credentials.state(account);
        AccountConnectionClient client = currentClient(account);
        boolean valid = client != null && (AccountAuthorizationStatusEnum.CREDENTIAL_VERIFIED.getValue().equals(account.getAuthStatus())
                || AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.getAuthStatus()))
                && credential.canReadEncrypted() && account.getConnectionValidUntil() != null
                && account.getConnectionValidUntil().isAfter(LocalDateTime.now(ZoneOffset.UTC));
        return new AccountConnectionStateDTO(identities.snapshot(account), credential, account.getConnectionVerifiedAt(),
                account.getConnectionValidUntil(), client != null, client != null && client.supportsManualSecret(), valid, false,
                client == null || client.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED,
                client == null ? null : client.productDescription());
    }

    /**
     * 核对治理原资格、规则目标与当前账号绑定；仅查询和纯解析，不选规则、不取秘密、不产生任务。
     * 原资格缺失 configured 快照时拒绝；非绑定字段变化不重新解释账号授权。
     */
    public void requireRuleTarget(WorkspaceRequestContext context, Long accountId, PlatformSceneRefDTO scene,
            PlatformSceneRuleRefDTO rule, String originalBindingJson) {
        PlatformProtocolBindingSnapshotDTO original = null;
        if (originalBindingJson != null) {
            try {
                original = mapper.readValue(originalBindingJson, PlatformProtocolBindingSnapshotDTO.class);
                bindings.requireUnchanged(original);
            } catch (JsonProcessingException | IllegalArgumentException exception) {
                throw invalid();
            }
        }
        var expected = bindings.resolve(scene, rule.ruleBundleId(), rule.ruleHash(), rule.spec());
        var current = binding(context, accountId);
        if (!AccountConnectionBindingService.sameTarget(original, expected)
                || !AccountConnectionBindingService.sameTarget(original, current)) {
            throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED);
        }
    }

    /** 有权读取账号原绑定；无绑定仅返回 null，损坏绑定或改变的端点明确拒绝。 */
    public PlatformProtocolBindingSnapshotDTO binding(WorkspaceRequestContext context, Long accountId) {
        return binding(account(context, accountId));
    }

    PlatformProtocolBindingSnapshotDTO binding(TbPlatformAccount account) {
        if (account.getConnectionBindingJson() == null) return null;
        try {
            var binding = mapper.readValue(account.getConnectionBindingJson(), PlatformProtocolBindingSnapshotDTO.class);
            bindings.requireUnchanged(binding);
            if (!Objects.equals(binding.platformKey(), account.getPlatformKey())
                    || !Objects.equals(binding.connectionStrategyKey(), account.getConnectionStrategyKey())) throw invalid();
            return binding;
        } catch (JsonProcessingException | IllegalArgumentException exception) { throw invalid(); }
    }

    private AccountConnectionClient currentClient(TbPlatformAccount account) {
        try {
            var binding = binding(account);
            var matches = clients.stream().filter(value -> account.getConnectionStrategyKey() == null
                            ? value.supportsManualSecret() : Objects.equals(value.strategyKey(), account.getConnectionStrategyKey()))
                    .filter(value -> binding == null ? value.identityMode() == PlatformProtocolIdentityModeEnum.FIXED
                            && value.platformKeys().contains(account.getPlatformKey())
                            : value.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED
                                && Objects.equals(value.protocolKey(), binding.protocolKey())
                                && binding.protocolContractVersion() >= value.minProtocolContractVersion()
                                && binding.protocolContractVersion() <= value.maxProtocolContractVersion())
                    .limit(2).toList();
            return matches.size() == 1 ? matches.getFirst() : null;
        } catch (BusinessException exception) { return null; }
    }

    /** 只查询代码承诺的身份语义；必须与已核验绑定/账号证据一起使用，不单独授予身份。 */
    public boolean verifiedAccountIdentityIsApplicationIdentity(String platformKey, String strategyKey) {
        return clients.stream().anyMatch(value -> Objects.equals(value.strategyKey(), strategyKey)
                && value.verifiedAccountIdentityIsApplicationIdentity()
                && (value.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED
                    || value.platformKeys().contains(platformKey)));
    }

    private TbPlatformAccount account(WorkspaceRequestContext context, Long accountId) {
        if (context == null || accountId == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_READ);
        var account = accounts.selectOne(Wrappers.<TbPlatformAccount>lambdaQuery()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId()).eq(TbPlatformAccount::getId, accountId)
                .eq(TbPlatformAccount::getStatus, ACTIVE_STATUS));
        if (account == null) throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        return account;
    }

    private BusinessException invalid() { return new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_INVALID); }
}
