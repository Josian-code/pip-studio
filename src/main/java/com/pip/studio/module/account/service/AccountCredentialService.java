package com.pip.studio.module.account.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountCommandTypeEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.AccountCredentialConfirmationDTO;
import com.pip.studio.module.account.model.dto.AccountCredentialSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialStateDTO;
import com.pip.studio.module.account.model.form.AccountCredentialExecuteForm;
import com.pip.studio.module.account.model.form.AccountCredentialPrepareForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;

/** 账号秘密配置 Owner；普通资料保存、存储加密维护和外部连接验证均与本动作分离。 */
@Service
@RequiredArgsConstructor
public class AccountCredentialService {
    /** 必须由本 Owner 创建的受控动作。 */
    private static final String COMMAND_TYPE = AccountCommandTypeEnum.CREDENTIAL_REPLACE.getValue();
    /** 确认创建后最长执行期限，单位：分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;
    /** 账号秘密配置的审计资源类型。 */
    private static final String ACCOUNT_RESOURCE = "platform_account";
    /** 一次秘密配置的稳定审计操作码。 */
    private static final String REPLACE_ACTION = "account.credential.replace";
    /** 每次受控替换使用新凭据引用，避免覆盖历史共享存储。 */
    private static final String CREDENTIAL_REFERENCE_PREFIX = "credential:account:";

    private final WorkspaceService workspaceService;
    private final PlatformAccountIdentityService identityService;
    private final SocialPlatformCatalogService catalogService;
    private final WorkspaceCredentialService credentialService;
    private final TbPlatformAccountMapper accountMapper;
    private final CommandService commandService;
    private final AuditLogService auditService;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final AccountConnectionBindingService connectionBindings;

    /**
     * 冻结账号、外部身份和三个版本，不读取秘密，不触发外部请求。
     *
     * @param context 明确空间和操作者
     * @param form 读取时版本和幂等键，不含秘密
     * @return 必须人工确认的摘要；不以普通保存动作代替授权
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountCredentialConfirmationDTO prepare(WorkspaceRequestContext context, AccountCredentialPrepareForm form) {
        requirePermission(context);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        AccountConnectionBindingService.requireRequestSelection(form.sceneKey(), form.ruleBundleId(), form.expectedRuleHash());
        var existing = commandService.lockConfirmedActionRequest(context, COMMAND_TYPE, form.idempotencyKey());
        if (existing != null) {
            var original = parseSnapshot(existing.requestJson());
            if (!Objects.equals(original.accountId(), form.accountId())
                    || !Objects.equals(original.identityVersion(), form.expectedIdentityVersion())
                    || !Objects.equals(original.authVersion(), form.expectedAuthVersion())
                    || !Objects.equals(original.credentialVersion(), form.expectedCredentialVersion())
                    || !AccountConnectionBindingService.matchesRequest(original.ruleSelection(), form.sceneKey(), form.ruleBundleId(), form.expectedRuleHash())) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return confirmation(existing, original);
        }
        var account = identityService.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var state = credentialService.state(account);
        requireVersions(account, state, form.expectedIdentityVersion(), form.expectedAuthVersion(), form.expectedCredentialVersion());
        var selection = connectionBindings.prepare(context, account, form.sceneKey(), form.ruleBundleId(), form.expectedRuleHash());
        var client = requireProtocol(account, selection.client());
        var snapshot = new AccountCredentialSnapshotDTO(account.getId(), account.getPlatformKey(), account.getExternalAccountId(),
                account.getIdentityVersion(), account.getAuthVersion(), state.credentialVersion(), client.strategyKey(),
                selection.rule(), selection.binding());
        var command = commandService.createConfirmedActionRef(context, new ConfirmedActionIntentDTO(COMMAND_TYPE,
                account.getId(), form.idempotencyKey(), JsonPayloads.toJsonString(snapshot)));
        return confirmation(command, snapshot);
    }

    /** 只读恢复本人原键，不重新准备、续期、读取秘密或检查平台。 */
    public AccountCredentialConfirmationDTO recover(WorkspaceRequestContext context, String idempotencyKey) {
        requirePermission(context);
        var command = commandService.findConfirmedActionRequest(context, COMMAND_TYPE, idempotencyKey);
        return command == null ? null : confirmation(command, parseSnapshot(command.requestJson()));
    }

    private AccountCredentialConfirmationDTO confirmation(CommandRefDTO command, AccountCredentialSnapshotDTO snapshot) {
        return new AccountCredentialConfirmationDTO(command.commandId(), snapshot.accountId(), snapshot.externalIdentity(),
                command.status(), command.createTime().plusMinutes(CONFIRMATION_MINUTES),
                com.pip.studio.module.account.model.dto.AccountConnectionConfirmationTargetDTO.from(
                        snapshot.strategyKey(), snapshot.ruleSelection(), snapshot.protocolBinding()));
    }

    /**
     * 对冻结账号保存执行时提交的 Secret，密文、旧存储停用、身份失效、审计及完成事实同事务提交。
     * 确认对象是一次指定身份的凭据配置，不是一个预先暂存的秘密。不会获得发布权限或调用平台。
     *
     * @param context 原操作者及空间，执行时重查管理权限
     * @param form 已确认 Command 和本次输入；秘密不进入任何通用执行载荷
     * @return 当前无秘密存储状态；已成功的相同命令只回查，不重复写入或覆盖后续变更
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountCredentialStateDTO execute(WorkspaceRequestContext context, AccountCredentialExecuteForm form) {
        requirePermission(context);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var command = requireIntent(context, form.commandId());
        var snapshot = parseSnapshot(command.requestJson());
        if (!Objects.equals(snapshot.accountId(), command.activePlatformAccountId())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        var account = identityService.lockAccount(context, snapshot.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        // 等待账号行锁之后重新读取完成事实；重放不能以旧版本覆盖后来保存的秘密。
        command = requireIntent(context, form.commandId());
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())) {
            return credentialService.state(account);
        }
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.createTime() == null
                || !command.createTime().plusMinutes(CONFIRMATION_MINUTES).isAfter(LocalDateTime.now())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        requireVersions(account, credentialService.state(account), snapshot.identityVersion(), snapshot.authVersion(), snapshot.credentialVersion());
        var selection = connectionBindings.requireOriginal(context, account, snapshot.strategyKey(), snapshot.ruleSelection(), snapshot.protocolBinding());
        var client = requireProtocol(account, selection.client());
        if (!Objects.equals(account.getPlatformKey(), snapshot.platformKey())
                || !Objects.equals(account.getExternalAccountId(), snapshot.externalIdentity())
                || !Objects.equals(client.strategyKey(), snapshot.strategyKey())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        String beforeStatus = account.getAuthStatus();
        credentialService.disconnect(context, account);
        identityService.applyUserReportedIdentity(account, snapshot.externalIdentity(), true);
        // 新秘密使用新引用，绝不覆盖共享、损坏或脱离当前绑定的历史存储。
        account.setCredentialRef(CREDENTIAL_REFERENCE_PREFIX + account.getId() + ":command:" + command.commandId());
        account.setConnectionStrategyKey(client.strategyKey());
        account.setConnectionBindingJson(snapshot.protocolBinding() == null ? null : JsonPayloads.toJsonString(snapshot.protocolBinding()));
        account.setAuthStatus(AccountAuthorizationStatusEnum.CONFIGURED.getValue());
        account.setUpdateUserId(context.getOperatorUserId());
        credentialService.saveSecret(context, account, client.credentialType(), form.secret(), command.commandId());
        if (accountMapper.updateById(account) != 1) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        auditService.recordWorkspaceExecutionAction(context, ACCOUNT_RESOURCE, account.getId(), REPLACE_ACTION,
                beforeStatus, account.getAuthStatus(), JsonPayloads.objectNode().put("identityVersion", account.getIdentityVersion())
                        .put("authVersion", account.getAuthVersion()), command.commandId(), 0L);
        commandService.completeConfirmedAction(context, command.commandId(), JsonPayloads.objectNode()
                .put("accountId", account.getId().toString()).put("authVersion", account.getAuthVersion())
                .put("identityVersion", account.getIdentityVersion()).put("authStatus", account.getAuthStatus()));
        return credentialService.state(account);
    }

    private CommandRefDTO requireIntent(WorkspaceRequestContext context, Long commandId) {
        var command = commandService.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!COMMAND_TYPE.equals(command.commandType()) || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        return command;
    }

    private AccountConnectionClient requireProtocol(TbPlatformAccount account, AccountConnectionClient client) {
        if (TextValues.trimToEmpty(account.getExternalAccountId()).isEmpty()) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(catalogService.platform(account.getPlatformKey()).status())) {
            throw new BusinessException(Code.ACCOUNT_PLATFORM_DISABLED);
        }
        if (client == null || !client.supportsManualSecret()) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_UNSUPPORTED);
        }
        return client;
    }

    private void requireVersions(TbPlatformAccount account, PlatformAccountCredentialStateDTO state,
            Integer identityVersion, Integer authVersion, Long credentialVersion) {
        if (!Objects.equals(account.getIdentityVersion(), identityVersion) || !Objects.equals(account.getAuthVersion(), authVersion)
                || !Objects.equals(state.credentialVersion(), credentialVersion)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
    }

    private AccountCredentialSnapshotDTO parseSnapshot(String json) {
        try {
            var snapshot = objectMapper.readValue(json, AccountCredentialSnapshotDTO.class);
            if (snapshot == null || !validator.validate(snapshot).isEmpty()) {
                throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
            }
            return snapshot;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
    }
}
