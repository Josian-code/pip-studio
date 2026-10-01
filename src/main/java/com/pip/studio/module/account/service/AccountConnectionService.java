package com.pip.studio.module.account.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountCommandTypeEnum;
import com.pip.studio.common.enums.AccountConnectionOperationEnum;
import com.pip.studio.common.enums.AccountIdentityBindingEnum;
import com.pip.studio.common.enums.AccountJobTypeEnum;
import com.pip.studio.common.enums.CredentialStorageStatusEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.AccountConnectionActionDTO;
import com.pip.studio.module.account.model.dto.AccountConnectionSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountConnectionStateDTO;
import com.pip.studio.module.account.model.form.AccountConnectionPrepareForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.annotation.PostConstruct;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 账号连接事实 Owner；确认/任务复用 execution，供应商调用只通过公开协议接口。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountConnectionService {
    /** 单账号已保存凭据的连接意图，不允许借其他类型 Command 执行。 */
    private static final String COMMAND_TYPE = AccountCommandTypeEnum.CONNECTION.getValue();
    /** 连接任务租约，单位：秒，覆盖已支持协议的有界请求。 */
    public static final int JOB_TIMEOUT_SECONDS = 600;
    /** 崩溃恢复最大领取次数，业务失败不自动刷新或重新提交。 */
    private static final int JOB_MAX_ATTEMPTS = 2;
    /** 确认从创建到实际开始的最长有效期，单位：分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;
    /** 账号正常可操作状态，不含软删除账号。 */
    private static final String ACTIVE_STATUS = "active";
    /** 审计资源类型。 */
    private static final String AUDIT_RESOURCE = "platform_account";
    /** 实际平台稳定身份的数据库最大字符数。 */
    private static final int MAX_IDENTITY_LENGTH = 255;
    /** 从持久化 Job 恢复操作者时使用的服务端来源。 */
    private static final String JOB_SOURCE = "job";
    /** 测试协议及平台身份不得进入生产连接注册表。 */
    private static final String TEST_KEY_PREFIX = "test_";

    private final TbPlatformAccountMapper accountMapper;
    private final PlatformAccountIdentityService identityService;
    private final WorkspaceCredentialService credentialService;
    private final SocialPlatformCatalogService catalogService;
    private final WorkspaceService workspaceService;
    private final CommandService commandService;
    private final JobService jobService;
    private final AuditLogService auditService;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final PlatformTransactionManager transactionManager;
    private final Environment environment;
    private final List<AccountConnectionClient> clients;
    private final AccountConnectionBindingService connectionBindings;
    private final AccountConnectionStateQueryService stateQuery;
    private Map<String, AccountConnectionClient> clientIndex = Map.of();

    /** 只注册已部署连接协议；实例内索引不是账号状态缓存。 */
    @PostConstruct
    public void initializeProtocols() {
        for (var client : clients) {
            boolean configured = client.identityMode() == com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum.CONFIGURED;
            boolean identityValid = client.platformKeys() != null && (configured
                    ? client.platformKeys().isEmpty() && client.protocolKey() != null
                        && client.protocolKey().matches("[a-zA-Z][a-zA-Z0-9_.-]{0,127}")
                        && client.minProtocolContractVersion() > 0
                        && client.maxProtocolContractVersion() >= client.minProtocolContractVersion()
                    : !client.platformKeys().isEmpty());
            if (client.strategyKey() == null || client.strategyKey().isBlank()
                    || client.credentialType() == null || client.credentialType().isBlank()
                    || client.identityMode() == null || !identityValid
                    || client.platformKeys().stream().anyMatch(key -> key == null || key.isBlank())) {
                throw new IllegalStateException("账号连接协议声明无效");
            }
            boolean testIdentity = client.strategyKey().startsWith(TEST_KEY_PREFIX)
                    || client.platformKeys().stream().anyMatch(key -> key.startsWith(TEST_KEY_PREFIX))
                    || client.protocolKey() != null && client.protocolKey().startsWith(TEST_KEY_PREFIX);
            if (testIdentity && (!environment.acceptsProfiles(Profiles.of("test"))
                    || environment.acceptsProfiles(Profiles.of("prod")))) {
                throw new IllegalStateException("测试账号连接协议不能在非测试环境注册");
            }
        }
        clientIndex = clients.stream().collect(Collectors.toUnmodifiableMap(AccountConnectionClient::strategyKey,
                value -> value, (left, right) -> {
                    throw new IllegalStateException("账号连接协议标识重复");
                }));
    }

    /**
     * 读取连接状态，不解密、不调用外部平台、不隐式刷新状态。
     *
     * @param context 明确空间和操作者
     * @param accountId 明确账号
     * @return 账号、存储及凭据证据摘要；不等于可发送
     */
    public AccountConnectionStateDTO state(WorkspaceRequestContext context, Long accountId) {
        return stateQuery.state(context, accountId);
    }

    /**
     * 判断已绑定连接协议能否以平台核验的账号身份作为应用身份；不读取凭据或扩展受众范围。
     *
     * @param platformKey 当前场景的平台身份
     * @param strategyKey 账号及规则一致的连接协议
     * @return 只有部署协议明确承诺该身份语义时才为 true
     */
    public boolean verifiedAccountIdentityIsApplicationIdentity(String platformKey, String strategyKey) {
        return stateQuery.verifiedAccountIdentityIsApplicationIdentity(platformKey, strategyKey);
    }

    /**
     * 冻结目标及版本，创建人工确认，不读取秘密或触发外部副作用。
     *
     * @param context 当前空间和操作者
     * @param form 目标、操作、已读版本及幂等键
     * @return 确认引用；通过 execution/command/confirm 后才能提交
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountConnectionActionDTO prepare(WorkspaceRequestContext context, AccountConnectionPrepareForm form) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        AccountConnectionBindingService.requireRequestSelection(form.sceneKey(), form.ruleBundleId(), form.expectedRuleHash());
        var existing = commandService.lockConfirmedActionRequest(context, COMMAND_TYPE, form.idempotencyKey());
        if (existing != null) {
            var original = parseSnapshot(existing.requestJson());
            if (!Objects.equals(original.accountId(), form.accountId()) || original.operation() != form.operation()
                    || !Objects.equals(original.identityVersion(), form.expectedIdentityVersion())
                    || !Objects.equals(original.authVersion(), form.expectedAuthVersion())
                    || !Objects.equals(original.credentialVersion(), form.expectedCredentialVersion())
                    || !AccountConnectionBindingService.matchesRequest(original.ruleSelection(), form.sceneKey(), form.ruleBundleId(), form.expectedRuleHash())) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return recoveredAction(context, existing, original);
        }
        var account = identityService.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var credential = credentialService.state(account);
        if (!Objects.equals(account.getIdentityVersion(), form.expectedIdentityVersion())
                || !Objects.equals(account.getAuthVersion(), form.expectedAuthVersion())
                || !Objects.equals(credential.credentialVersion(), form.expectedCredentialVersion())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        AccountConnectionBindingService.Selection selection = null;
        if (form.operation() != AccountConnectionOperationEnum.DISCONNECT) {
            selection = connectionBindings.prepare(context, account, form.sceneKey(), form.ruleBundleId(), form.expectedRuleHash());
            connectionBindings.requireAccountTarget(account, selection.binding());
            requireProbeStatus(account);
            if (!credential.canReadEncrypted()) {
                throw new BusinessException(CredentialStorageStatusEnum.LEGACY.getValue().equals(credential.storageStatus())
                        ? Code.ACCOUNT_CREDENTIAL_UPGRADE_REQUIRED : Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
            }
        } else if (form.sceneKey() != null || form.ruleBundleId() != null || form.expectedRuleHash() != null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var snapshot = new AccountConnectionSnapshotDTO(account.getId(), account.getPlatformKey(),
                account.getConnectionStrategyKey(), account.getExternalAccountId(), account.getIdentityVersion(),
                account.getAuthVersion(), credential.credentialVersion(), form.operation(),
                selection == null ? null : selection.rule(), selection == null ? null : selection.binding());
        var command = commandService.createConfirmedActionRef(context,
                new ConfirmedActionIntentDTO(COMMAND_TYPE, account.getId(), form.idempotencyKey(), JsonPayloads.toJsonString(snapshot)));
        return action(command, snapshot, null, command.status());
    }

    /** 只读恢复原键，未观察到返回 null，不重启任务或延长期限。 */
    public AccountConnectionActionDTO recover(WorkspaceRequestContext context, String idempotencyKey) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var command = commandService.findConfirmedActionRequest(context, COMMAND_TYPE, idempotencyKey);
        return command == null ? null : recoveredAction(context, command, parseSnapshot(command.requestJson()));
    }

    private AccountConnectionActionDTO recoveredAction(WorkspaceRequestContext context, CommandRefDTO command, AccountConnectionSnapshotDTO snapshot) {
        var job = jobService.findConfirmedJobRef(context, command.commandId());
        return action(command, snapshot, job == null ? resultJobId(command) : job.jobId(), job == null ? command.status() : job.status());
    }

    /**
     * 执行本地断开或创建后台连接任务。重复提交只回查同 Command 结果，不重启终态任务。
     *
     * @param context 原始空间和操作者
     * @param commandId 人工确认的连接意图
     * @return 同步结果或可查询 Job 引用
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountConnectionActionDTO submit(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var command = requireIntent(context, commandId);
        var snapshot = parseSnapshot(command.requestJson());
        if (isTerminalCommand(command)) {
            return action(command, snapshot, resultJobId(command), command.status());
        }
        var account = identityService.lockAccount(context, snapshot.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        // 等待账号锁期间，另一个相同请求可能已经完成；先回放结果，再比较变更前的版本。
        command = requireIntent(context, commandId);
        if (isTerminalCommand(command)) {
            return action(command, snapshot, resultJobId(command), command.status());
        }
        var existingJob = jobService.findConfirmedJobRef(context, commandId);
        if (existingJob != null) {
            return action(command, snapshot, existingJob.jobId(), existingJob.status());
        }
        requireApproved(command);
        requireSnapshot(account, snapshot);
        if (snapshot.operation() == AccountConnectionOperationEnum.DISCONNECT) {
            String before = account.getAuthStatus();
            credentialService.disconnect(context, account);
            account.setAuthStatus(AccountAuthorizationStatusEnum.REVOKED.getValue());
            account.setAuthVersion(nextVersion(account.getAuthVersion()));
            account.setScopesJson("[]");
            account.setAuthExpiresAt(null);
            account.setConnectionVerifiedAt(null);
            account.setConnectionValidUntil(null);
            saveAccount(context, account);
            var output = result(account, snapshot, null);
            commandService.completeConfirmedAction(context, commandId, output);
            auditService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, account.getId(),
                    "account.connection.disconnect", before, account.getAuthStatus(), output, commandId, 0L);
            return action(command, snapshot, null, CommandService.STATUS_SUCCEEDED);
        }
        requireProbe(context, account, snapshot);
        var job = jobService.createConfirmedJobRef(context,
                new ConfirmedJobIntentDTO(commandId, AccountJobTypeEnum.CONNECTION.getValue(),
                        JOB_TIMEOUT_SECONDS, JOB_MAX_ATTEMPTS, "等待检查账号连接"));
        return action(command, snapshot, job.jobId(), job.status());
    }

    /**
     * Worker 执行已确认验证/刷新：短事务读取、事务外协议、短事务复核并原子落事实。
     *
     * @param lease 真实领取身份；过期、取消、换凭据或撤权后不可提交旧结果
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void executeJob(JobExecutionLeaseDTO lease) {
        ProbeInput input = null;
        boolean awaitingProtocol = false;
        try {
            input = transaction(() -> loadProbe(lease));
            connectionBindings.target(input.snapshot().protocolBinding());
            awaitingProtocol = true;
            var evidence = input.client().verify(input.request());
            awaitingProtocol = false;
            var snapshot = input.snapshot();
            transaction(() -> {
                applyEvidence(lease, snapshot, evidence);
                return null;
            });
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            // 不在停机/取消线程中继续写事实，持久化租约由既有恢复流程处理。
        } catch (BusinessException exception) {
            Code code = Code.getCodeByCodeInt(exception.getCodeInt());
            finishFailure(lease, code == null ? Code.ACCOUNT_CONNECTION_FAILED : code,
                    awaitingProtocol && input != null && code == Code.ACCOUNT_CREDENTIAL_REJECTED ? input.snapshot() : null);
        } catch (Exception exception) {
            finishFailure(lease, Code.ACCOUNT_CONNECTION_FAILED, null);
        }
    }

    private ProbeInput loadProbe(JobExecutionLeaseDTO lease) {
        jobService.requireExecutionLease(lease, false);
        var context = context(lease);
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var command = requireIntent(context, lease.commandId());
        requireApproved(command);
        var snapshot = parseSnapshot(command.requestJson());
        requireLeaseTarget(lease, snapshot);
        var account = identityService.lockAccount(context, snapshot.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        requireSnapshot(account, snapshot);
        var client = requireProbe(context, account, snapshot);
        var target = connectionBindings.target(snapshot.protocolBinding());
        String secret = credentialService.readConnectionSecret(context, account, client.credentialType(), snapshot.credentialVersion());
        // 等待账号/凭据锁也可能耗尽租约；离开短事务前再检查，不能带过期领取开始协议调用。
        jobService.requireExecutionLease(lease, false);
        requireApproved(requireIntent(context, lease.commandId()));
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var credentialContext = new PlatformCredentialContextDTO(account.getWorkspaceId(), account.getId(),
                account.getIdentityVersion(), account.getAuthVersion());
        return new ProbeInput(snapshot, new ConnectionCredentialRequest(credentialContext,
                account.getPlatformKey(), account.getExternalAccountId(), secret, target,
                snapshot.protocolBinding() == null ? null : snapshot.protocolBinding().bindingHash(),
                snapshot.protocolBinding() == null ? null : snapshot.protocolBinding().endpointProfileHash(), snapshot.credentialVersion()), client);
    }

    private void applyEvidence(JobExecutionLeaseDTO lease, AccountConnectionSnapshotDTO snapshot,
            AccountConnectionVerificationDTO evidence) {
        jobService.requireExecutionLease(lease, false);
        var context = context(lease);
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var command = requireIntent(context, lease.commandId());
        requireApproved(command);
        requireLeaseTarget(lease, snapshot);
        var account = identityService.lockAccount(context, snapshot.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        requireSnapshot(account, snapshot);
        requireProbe(context, account, snapshot);
        if (evidence == null || evidence.verifiedIdentity() == null || evidence.verifiedIdentity().isBlank()
                || evidence.verifiedIdentity().length() > MAX_IDENTITY_LENGTH || evidence.verifiedAt() == null
                || evidence.credentialValidUntil() == null || !evidence.credentialValidUntil().isAfter(Instant.now())
                || evidence.verifiedAt().isAfter(Instant.now())
                || (evidence.authorizationVerified() && (evidence.authorizationExpiresAt() == null
                || !evidence.authorizationExpiresAt().isAfter(Instant.now())))
                || (!evidence.authorizationVerified() && (!evidence.scopes().isEmpty() || evidence.authorizationExpiresAt() != null))) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_FAILED);
        }
        if (evidence.scopes().stream().anyMatch(scope -> scope == null || scope.isBlank())) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_FAILED);
        }
        if (AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.getIdentityBinding())
                && !Objects.equals(account.getVerifiedExternalIdentity(), evidence.verifiedIdentity())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        String before = account.getAuthStatus();
        boolean identityChanged = !AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.getIdentityBinding());
        if (identityChanged) {
            account.setIdentityVersion(nextVersion(account.getIdentityVersion()));
        }
        account.setIdentityBinding(AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue());
        account.setVerifiedExternalIdentity(evidence.verifiedIdentity());
        String after = evidence.authorizationVerified() ? AccountAuthorizationStatusEnum.AUTHORIZED.getValue()
                : AccountAuthorizationStatusEnum.CREDENTIAL_VERIFIED.getValue();
        String scopes = JsonPayloads.toJsonString(evidence.scopes());
        if (identityChanged || !Objects.equals(before, after) || !Objects.equals(account.getScopesJson(), scopes)) {
            account.setAuthVersion(nextVersion(account.getAuthVersion()));
        }
        account.setAuthStatus(after);
        account.setScopesJson(scopes);
        account.setAuthExpiresAt(evidence.authorizationExpiresAt() == null ? null : utc(evidence.authorizationExpiresAt()));
        account.setConnectionVerifiedAt(utc(evidence.verifiedAt()));
        account.setConnectionValidUntil(utc(evidence.credentialValidUntil()));
        if (evidence.authorizationVerified()) {
            account.setLastAuthTime(utc(evidence.verifiedAt()));
        }
        saveAccount(context, account);
        var output = result(account, snapshot, lease.jobId());
        auditService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, account.getId(),
                "account.connection." + snapshot.operation().getValue(), before, after, output, lease.commandId(), lease.jobId());
        commandService.completeConfirmedAction(context, lease.commandId(), output);
        jobService.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "账号凭据检查完成");
    }

    private void finishFailure(JobExecutionLeaseDTO lease, Code reason, AccountConnectionSnapshotDTO rejectedSnapshot) {
        if (reason == Code.JOB_LEASE_LOST || lease == null) {
            return;
        }
        try {
            transaction(() -> {
                var job = jobService.requireExecutionLease(lease, true);
                Code failure = Boolean.TRUE.equals(job.cancelRequested()) ? Code.JOB_CANCELED : reason;
                if (failure == Code.ACCOUNT_CREDENTIAL_REJECTED && rejectedSnapshot != null) {
                    expireRejectedCredential(context(lease), rejectedSnapshot, lease);
                }
                // 失败收尾不再要求原操作者仍是成员；这里只终结已锁定任务及匹配的原始意图。
                jobService.failLeasedAction(lease, failure);
                return null;
            });
        } catch (BusinessException exception) {
            if (!Objects.equals(exception.getCodeInt(), Code.JOB_LEASE_LOST.getCode())) {
                log.warn("账号连接任务收尾未提交，jobId={}，errorCode={}", lease.jobId(), exception.getCodeInt());
            }
        } catch (Exception exception) {
            // 数据库等基础设施恢复后由持久化租约恢复，不使用无保护 update 兜底。
            log.warn("账号连接任务收尾未提交，jobId={}，等待租约恢复", lease.jobId());
        }
    }

    private void expireRejectedCredential(WorkspaceRequestContext context, AccountConnectionSnapshotDTO snapshot,
            JobExecutionLeaseDTO lease) {
        TbPlatformAccount account;
        try {
            account = identityService.lockAccount(context, snapshot.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        } catch (BusinessException exception) {
            if (Objects.equals(exception.getCodeInt(), Code.WORKSPACE_FORBIDDEN.getCode())
                    || Objects.equals(exception.getCodeInt(), Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode())) {
                return;
            }
            throw exception;
        }
        // 拒绝结果可能晚于用户换凭据；旧失败不能覆盖新连接。
        if (!matchesSnapshot(account, snapshot)) {
            return;
        }
        String before = account.getAuthStatus();
        if (!AccountAuthorizationStatusEnum.EXPIRED.getValue().equals(before)
                || !"[]".equals(account.getScopesJson()) || account.getAuthExpiresAt() != null) {
            account.setAuthVersion(nextVersion(account.getAuthVersion()));
        }
        account.setAuthStatus(AccountAuthorizationStatusEnum.EXPIRED.getValue());
        account.setScopesJson("[]");
        account.setAuthExpiresAt(null);
        account.setConnectionValidUntil(null);
        saveAccount(context, account);
        auditService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, account.getId(),
                "account.connection.rejected", before, account.getAuthStatus(),
                JsonPayloads.objectNode().put("errorCode", Code.ACCOUNT_CREDENTIAL_REJECTED.name()),
                lease.commandId(), lease.jobId());
    }

    private void requireProbeStatus(TbPlatformAccount account) {
        var platform = catalogService.platform(account.getPlatformKey());
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_UNSUPPORTED);
        }
        if (AccountAuthorizationStatusEnum.REVOKED.getValue().equals(account.getAuthStatus())) {
            throw new BusinessException(Code.ACCOUNT_AUTHORIZATION_UNAVAILABLE);
        }
    }

    private AccountConnectionClient requireProbe(WorkspaceRequestContext context, TbPlatformAccount account, AccountConnectionSnapshotDTO snapshot) {
        requireProbeStatus(account);
        var selection = connectionBindings.requireOriginal(context, account, snapshot.strategyKey(), snapshot.ruleSelection(), snapshot.protocolBinding());
        connectionBindings.requireAccountTarget(account, snapshot.protocolBinding());
        return selection.client();
    }

    private CommandRefDTO requireIntent(WorkspaceRequestContext context, Long commandId) {
        if (commandId == null || commandId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var command = commandService.requireCommandRef(context.getWorkspaceId(), commandId);
        var snapshot = parseSnapshot(command.requestJson());
        if (!COMMAND_TYPE.equals(command.commandType())
                || !Objects.equals(context.getOperatorUserId(), command.operatorUserId())
                || !Objects.equals(snapshot.accountId(), command.activePlatformAccountId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_CONFIRMATION_INVALID);
        }
        return command;
    }

    private void requireApproved(CommandRefDTO command) {
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.createTime() == null
                || !command.createTime().plusMinutes(CONFIRMATION_MINUTES).isAfter(LocalDateTime.now())) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_CONFIRMATION_INVALID);
        }
    }

    private boolean isTerminalCommand(CommandRefDTO command) {
        return CommandService.STATUS_SUCCEEDED.equals(command.status()) || CommandService.STATUS_FAILED.equals(command.status())
                || CommandService.STATUS_CANCELED.equals(command.status());
    }

    private void requireLeaseTarget(JobExecutionLeaseDTO lease, AccountConnectionSnapshotDTO snapshot) {
        if (!AccountJobTypeEnum.CONNECTION.getValue().equals(lease.jobType()) || !Objects.equals(snapshot.accountId(), lease.accountId())
                || snapshot.operation() == AccountConnectionOperationEnum.DISCONNECT) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_CONFIRMATION_INVALID);
        }
    }

    private void requireSnapshot(TbPlatformAccount account, AccountConnectionSnapshotDTO snapshot) {
        if (!matchesSnapshot(account, snapshot)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
    }

    private boolean matchesSnapshot(TbPlatformAccount account, AccountConnectionSnapshotDTO snapshot) {
        return Objects.equals(account.getId(), snapshot.accountId())
                && Objects.equals(account.getPlatformKey(), snapshot.platformKey())
                && Objects.equals(account.getExternalAccountId(), snapshot.externalIdentity())
                && Objects.equals(account.getConnectionStrategyKey(), snapshot.strategyKey())
                && Objects.equals(account.getIdentityVersion(), snapshot.identityVersion())
                && Objects.equals(account.getAuthVersion(), snapshot.authVersion())
                && Objects.equals(credentialService.state(account).credentialVersion(), snapshot.credentialVersion());
    }

    private AccountConnectionSnapshotDTO parseSnapshot(String value) {
        try {
            var snapshot = objectMapper.readValue(value, AccountConnectionSnapshotDTO.class);
            if (snapshot == null || !validator.validate(snapshot).isEmpty()) {
                throw new BusinessException(Code.ACCOUNT_CONNECTION_CONFIRMATION_INVALID);
            }
            return snapshot;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_CONFIRMATION_INVALID);
        }
    }

    private void saveAccount(WorkspaceRequestContext context, TbPlatformAccount account) {
        account.setUpdateUserId(context.getOperatorUserId());
        try {
            if (accountMapper.updateById(account) != 1) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.ACCOUNT_IDENTITY_DUPLICATE);
        }
    }

    private ObjectNode result(TbPlatformAccount account,
            AccountConnectionSnapshotDTO snapshot, Long jobId) {
        var output = JsonPayloads.objectNode().put("accountId", account.getId().toString())
                .put("operation", snapshot.operation().getValue()).put("identityVersion", account.getIdentityVersion())
                .put("authVersion", account.getAuthVersion()).put("authStatus", account.getAuthStatus())
                .put("providerRevoked", false);
        if (jobId != null) {
            output.put("jobId", jobId.toString());
        }
        return output;
    }

    private AccountConnectionActionDTO action(CommandRefDTO command, AccountConnectionSnapshotDTO snapshot, Long jobId, String status) {
        return new AccountConnectionActionDTO(command.commandId(), snapshot.accountId(), snapshot.operation().getValue(),
                status, jobId, command.createTime().plusMinutes(CONFIRMATION_MINUTES),
                com.pip.studio.module.account.model.dto.AccountConnectionConfirmationTargetDTO.from(
                        snapshot.strategyKey(), snapshot.ruleSelection(), snapshot.protocolBinding()));
    }

    private Long resultJobId(CommandRefDTO command) {
        var node = JsonPayloads.parseJson(command.resultJson());
        String id = node == null ? "" : node.path("jobId").asText("");
        try {
            return id.isBlank() ? null : Long.valueOf(id);
        } catch (NumberFormatException exception) {
            throw new BusinessException(Code.ACCOUNT_CONNECTION_CONFIRMATION_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private WorkspaceRequestContext context(JobExecutionLeaseDTO lease) {
        return WorkspaceRequestContext.builder().workspaceId(lease.workspaceId())
                .operatorUserId(lease.operatorUserId()).requestSource(JOB_SOURCE).traceId(lease.traceId()).build();
    }

    private int nextVersion(Integer value) {
        if (value == null || value < 1 || value == Integer.MAX_VALUE) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        return value + 1;
    }

    private LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private <T> T transaction(Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute(status -> work.get());
    }

    private record ProbeInput(AccountConnectionSnapshotDTO snapshot, ConnectionCredentialRequest request, AccountConnectionClient client) {
    }
}
