package com.pip.studio.module.account.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountCommandTypeEnum;
import com.pip.studio.common.enums.CredentialMaintenanceOperationEnum;
import com.pip.studio.common.enums.CredentialStorageStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.account.model.dto.CredentialMaintenanceConfirmationDTO;
import com.pip.studio.module.account.model.dto.CredentialMaintenanceSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialStateDTO;
import com.pip.studio.module.account.model.form.CredentialMaintenancePrepareForm;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;

/** 存储迁移/轮换 Owner；不替换平台秘密、不刷新 Token、不验证或撤销外部授权。 */
@Service
@RequiredArgsConstructor
public class AccountCredentialMaintenanceService {
    /** 维护动作必须进入强制确认链路。 */
    private static final String COMMAND_TYPE = AccountCommandTypeEnum.CREDENTIAL_MAINTENANCE.getValue();
    /** 从创建到执行的确认最长有效期，单位：分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;

    private final WorkspaceService workspaceService;
    private final PlatformAccountIdentityService identityService;
    private final WorkspaceCredentialService credentialService;
    private final CommandService commandService;
    private final CredentialCipher cipher;
    private final Validator validator;
    private final ObjectMapper objectMapper;

    /**
     * 冻结一个账号的存储维护动作，创建待确认 Command，不读取秘密、不发起外部请求。
     *
     * @param context 当前空间与操作者
     * @param form 明确账号、读到的三个版本、操作和幂等键
     * @return 待确认引用；更换目标写密钥或账号/凭据状态需重新准备
     */
    @Transactional(rollbackFor = Exception.class)
    public CredentialMaintenanceConfirmationDTO prepare(WorkspaceRequestContext context, CredentialMaintenancePrepareForm form) {
        requirePermission(context);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(form.workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        PlatformAccountCredentialStateDTO state = credentialService.state(context, form.accountId());
        if (!Objects.equals(state.identityVersion(), form.expectedIdentityVersion())
                || !Objects.equals(state.authVersion(), form.expectedAuthVersion())
                || !Objects.equals(state.credentialVersion(), form.expectedCredentialVersion())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        boolean migrate = form.operation() == CredentialMaintenanceOperationEnum.MIGRATE;
        if (!(migrate ? CredentialStorageStatusEnum.LEGACY.getValue().equals(state.storageStatus())
                : CredentialStorageStatusEnum.ENCRYPTED.getValue().equals(state.storageStatus()))) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        CredentialMaintenanceSnapshotDTO snapshot = new CredentialMaintenanceSnapshotDTO(form.accountId(),
                state.identityVersion(), state.authVersion(), state.credentialVersion(), form.operation(), cipher.activeKeyId());
        var command = commandService.createConfirmedActionRef(context, new ConfirmedActionIntentDTO(COMMAND_TYPE,
                form.accountId(), form.idempotencyKey(), JsonPayloads.toJsonString(snapshot)));
        return new CredentialMaintenanceConfirmationDTO(command.commandId(), form.accountId(), command.status(),
                form.operation().getValue(), snapshot.targetKeyId(), command.createTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    /**
     * 执行已确认的存储维护，与凭据密文、审计及 Command 完成事实同一短事务提交。
     *
     * @param context 原始操作者及空间；执行时复查管理权限
     * @param commandId 已确认动作，不能用其他类型 Command 授权
     * @return 当前存储状态；同命令在未被后续维护替代时可回查，不重复重加密
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountCredentialStateDTO execute(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context);
        if (commandId == null || commandId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var command = commandService.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!COMMAND_TYPE.equals(command.commandType())
                || !Objects.equals(context.getOperatorUserId(), command.operatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        CredentialMaintenanceSnapshotDTO snapshot = parseSnapshot(command.requestJson());
        if (!Objects.equals(command.activePlatformAccountId(), snapshot.accountId())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        var account = identityService.lockAccount(context, snapshot.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!Objects.equals(account.getIdentityVersion(), snapshot.identityVersion())
                || !Objects.equals(account.getAuthVersion(), snapshot.authVersion())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        var row = credentialService.lockForMaintenance(account);
        // 同账号并发请求可能在行锁上等待；重新读取已提交的完成状态，不能使用等待前的快照。
        command = commandService.requireCommandRef(context.getWorkspaceId(), commandId);
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())
                && Objects.equals(row.getLastMaintenanceCommandId(), commandId)) {
            return credentialService.state(account);
        }
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.createTime() == null
                || command.createTime().plusMinutes(CONFIRMATION_MINUTES).isBefore(LocalDateTime.now())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        if (!Objects.equals(row.getVersion(), snapshot.credentialVersion())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        credentialService.reencrypt(context, account, row, commandId, snapshot.targetKeyId(),
                snapshot.operation() == CredentialMaintenanceOperationEnum.MIGRATE);
        commandService.completeConfirmedAction(context, commandId, JsonPayloads.objectNode()
                .put("accountId", account.getId().toString()).put("storageVersion", row.getVersion().toString())
                .put("storageFormat", row.getCipherFormat()).put("keyId", row.getKeyId()));
        return credentialService.state(account);
    }

    private CredentialMaintenanceSnapshotDTO parseSnapshot(String json) {
        try {
            CredentialMaintenanceSnapshotDTO snapshot = objectMapper.readValue(json, CredentialMaintenanceSnapshotDTO.class);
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
