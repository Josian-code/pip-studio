package com.pip.studio.module.account.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountCommandTypeEnum;
import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.*;
import com.pip.studio.module.account.model.form.AccountParametersExecuteForm;
import com.pip.studio.module.account.model.form.AccountParametersPrepareForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

/** 通用账号参数 Owner；配置保存与真实连接检测分离，秘密复用已确认加密存储链。 */
@Service
@RequiredArgsConstructor
public class AccountConnectionParametersService {
    /** 原确认最长首次执行期限，单位：分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;
    /** 通用多参数加密信封用途，与已有平台原始 Secret 分离。 */
    private static final String BUNDLE_CREDENTIAL_TYPE = "account_parameter_bundle";
    /** 未部署表单只记录配置，不能命中默认微信或其他真实协议。 */
    private static final String RECORDED_STRATEGY = "account_parameters_recorded";
    /** 每次受控配置新建独立引用，不覆盖历史秘密。 */
    private static final String REFERENCE_PREFIX = "credential:account:";
    /** 与现有加密 Owner 的单条存储上限一致，单位：UTF-8 字节。 */
    private static final int MAX_SECRET_BYTES = 65_536;
    /** 受控参数保存审计资源。 */
    private static final String RESOURCE = "platform_account";
    private final TbPlatformAccountMapper accounts;
    private final TbSocialPlatformMapper platforms;
    private final PlatformAccountIdentityService identities;
    private final SocialPlatformCatalogService catalog;
    private final PlatformConnectionConfigService configs;
    private final WorkspaceCredentialService credentials;
    private final WorkspaceService workspaces;
    private final CommandService commands;
    private final AuditLogService audit;
    private final ObjectMapper mapper;
    private final Validator validator;
    private final List<AccountConnectionClient> clients;
    private final PlatformTransactionManager transactionManager;

    /** 读取指定平台的新增表单，仅管理成员可用；不建账号、不读取秘密或调用外部平台。 */
    public PlatformAccountSetupDTO setup(WorkspaceRequestContext context, String platformKey) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var platform = catalog.platform(platformKey);
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status()) || !platform.allowAddAccount()) {
            throw new BusinessException(Code.ACCOUNT_PLATFORM_DISABLED);
        }
        var definition = configs.resolve(platformKey, platform.connectionConfig());
        return new PlatformAccountSetupDTO(platformKey, platform.version(),
                definition.methods().stream().map(method -> AccountConnectionParametersDTO.MethodDTO.from(method,
                        client(platformKey, method) != null)).toList(), platform.declaredContentTypes(),
                AccountContentPolicy.platformDefaults(platform.declaredContentTypes(), platform.contentDefaults()));
    }

    /** 读取账号参数及逐字段存储标志；不解密、调用平台或创建连接事实。 */
    public AccountConnectionParametersDTO detail(WorkspaceRequestContext context, Long accountId) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        var account = accounts.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers.<TbPlatformAccount>lambdaQuery()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPlatformAccount::getId, accountId).eq(TbPlatformAccount::getStatus, "active"));
        if (account == null) throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        identities.snapshot(account);
        return detail(account);
    }

    /**
     * 冻结账号、配置版本、所选方式及非秘密值；秘密不进入任何意图载荷。
     *
     * @param context 真实空间和操作者
     * @param form 已读取的 CAS、非秘密参数及幂等键
     * @return 需通过现有 Command confirm 的原摘要；不执行授权、扫码或外部检测
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountParametersConfirmationDTO prepare(WorkspaceRequestContext context, AccountParametersPrepareForm form) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) throw invalid();
        var existing = commands.lockConfirmedActionRequest(context, commandType(), form.idempotencyKey());
        if (existing != null) {
            var original = snapshot(existing.requestJson());
            if (!Objects.equals(original.accountId(), form.accountId())
                    || !Objects.equals(original.accountVersion(), form.expectedAccountVersion())
                    || !Objects.equals(original.identityVersion(), form.expectedIdentityVersion())
                    || !Objects.equals(original.authVersion(), form.expectedAuthVersion())
                    || !Objects.equals(original.credentialVersion(), form.expectedCredentialVersion())
                    || !Objects.equals(original.platformVersion(), form.expectedPlatformVersion())
                    || !Objects.equals(original.method().key(), form.methodKey())
                    || !Objects.equals(original.values(), ordinaryValues(original.method(), form.values(),
                            original.values().getOrDefault("externalAccountId", "")))) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            return confirmation(existing, original);
        }
        var account = identities.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var state = credentials.state(account);
        requireVersions(account, state, form.expectedAccountVersion(), form.expectedIdentityVersion(),
                form.expectedAuthVersion(), form.expectedCredentialVersion());
        var platform = catalog.platform(account.getPlatformKey());
        if (!Objects.equals(platform.version(), form.expectedPlatformVersion())) throw changed();
        var method = method(account.getPlatformKey(), platform.connectionConfig(), form.methodKey());
        var stored = stored(account);
        if (stored != null && Objects.equals(stored.methodKey(), method.key()) && definitionChanged(stored, method)
                && (!Boolean.TRUE.equals(form.adoptDefinitionChanges())
                    || !Objects.equals(form.expectedMethodDefinitionHash(), configs.methodHash(method)))) throw changed();
        var values = ordinaryValues(method, form.values(), account.getExternalAccountId());
        identities.requireReportedIdentityChangeAllowed(account,
                values.getOrDefault("externalAccountId", account.getExternalAccountId()));
        var client = client(account.getPlatformKey(), method);
        var original = new AccountParametersSnapshotDTO(2, account.getId(), account.getPlatformKey(),
                account.getVersion(), account.getIdentityVersion(), account.getAuthVersion(), state.credentialVersion(),
                platform.version(), method, values,
                client == null ? BUNDLE_CREDENTIAL_TYPE : client.credentialType(), client != null,
                platform.connectionConfigVersion(), configs.methodHash(method));
        var command = commands.createConfirmedActionRef(context, new ConfirmedActionIntentDTO(commandType(),
                account.getId(), form.idempotencyKey(), JsonPayloads.toJsonString(original)));
        return confirmation(command, original);
    }

    /** 只读恢复本人原意图，不创建、延长、确认或再次执行。 */
    public AccountParametersConfirmationDTO recover(WorkspaceRequestContext context, String idempotencyKey) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var command = commands.findConfirmedActionRequest(context, commandType(), idempotencyKey);
        return command == null ? null : confirmation(command, snapshot(command.requestJson()));
    }

    /**
     * 确认后原子保存参数、加密秘密和审计；未部署方式只能记录 configured，不能检测或发布。
     *
     * @param context 原空间和操作者，执行时复核权限
     * @param form 已确认 Command 和仅本次可用的秘密
     * @return 当前无秘密参数状态；成功重放不重复写入
     */
    public AccountConnectionParametersDTO execute(WorkspaceRequestContext context, AccountParametersExecuteForm form) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) throw invalid();
        try {
            return transaction().execute(status -> executeLocked(context, form));
        } catch (BusinessException exception) {
            Code reason = Objects.equals(exception.getCodeInt(), Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode())
                    || Objects.equals(exception.getCodeInt(), Code.ACCOUNT_VERSION_CONFLICT.getCode())
                    ? Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT
                    : Objects.equals(exception.getCodeInt(), Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID.getCode())
                        ? Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID : null;
            if (reason != null) transaction().executeWithoutResult(status -> settleUnexecutable(context, form.commandId(), reason));
            throw exception;
        }
    }

    private AccountConnectionParametersDTO executeLocked(WorkspaceRequestContext context, AccountParametersExecuteForm form) {
        var command = requireCommand(context, form.commandId());
        var original = snapshot(command.requestJson());
        if (!Objects.equals(command.activePlatformAccountId(), original.accountId())) throw invalid();
        TbPlatformAccount account;
        try {
            account = identities.lockAccount(context, original.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        } catch (BusinessException exception) {
            // 只将已校验的本 Owner 原批准目标消失视作冻结版本失效；其他未找到错误原样返回。
            if (Objects.equals(exception.getCodeInt(), Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode())
                    && CommandService.STATUS_APPROVED.equals(command.status()) && command.confirmedTime() != null) {
                throw changed();
            }
            throw exception;
        }
        command = requireCommand(context, form.commandId());
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())) return detail(account);
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                || command.createTime() == null
                || !command.createTime().plusMinutes(CONFIRMATION_MINUTES).isAfter(LocalDateTime.now())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        }
        var state = credentials.state(account);
        requireVersions(account, state, original.accountVersion(), original.identityVersion(),
                original.authVersion(), original.credentialVersion());
        var platform = platforms.lockByPlatformKey(original.platformKey());
        if (platform == null || !Objects.equals(account.getPlatformKey(), original.platformKey())) throw changed();
        var currentMethod = configs.resolve(account.getPlatformKey(),
                        PlatformConnectionConfigSpecDTO.parse(platform.getConnectionConfigJson())).methods().stream()
                .filter(value -> value.key().equals(original.method().key())).findFirst().orElseThrow(this::changed);
        var client = client(account.getPlatformKey(), currentMethod);
        if (!Objects.equals(configs.methodHash(currentMethod), snapshotMethodHash(original)) || original.connectionSupported() != (client != null)
                || !Objects.equals(original.credentialType(), client == null ? BUNDLE_CREDENTIAL_TYPE : client.credentialType())) throw changed();
        var replacements = secretValues(original.method(), form.secretValues());
        var stored = stored(account);
        boolean sameMethod = Objects.equals(selectedMethod(account,
                configs.resolve(account.getPlatformKey(), PlatformConnectionConfigSpecDTO.parse(platform.getConnectionConfigJson()))),
                original.method().key());
        var secretFlags = secretFlags(account, original.method(), state, stored, sameMethod);
        var secrets = retainedSecrets(context, account, original.method(), state, stored, sameMethod, replacements, secretFlags);
        secrets.putAll(replacements);
        for (var field : original.method().fields()) if (field.accountOwned()) {
            if (field.secret() && field.required() && secrets.getOrDefault(field.key(), "").isBlank()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "请填写必要秘密参数：" + field.label());
            }
            if (field.secret() && secrets.getOrDefault(field.key(), "").length() > field.maxLength()) throw invalid();
        }
        String before = account.getAuthStatus();
        // 参数相同且没有换秘密时保留既有授权证据；受控意图仍落完成事实。
        String nextStrategy = client == null ? RECORDED_STRATEGY : client.strategyKey();
        boolean noChange = stored != null && sameMethod && replacements.isEmpty()
                && Objects.equals(stored.values(), original.values())
                && Objects.equals(stored.credentialType(), original.credentialType())
                && !definitionChanged(stored, currentMethod)
                && new HashSet<>(stored.secretFields()).equals(secrets.keySet())
                && Objects.equals(account.getConnectionStrategyKey(), nextStrategy)
                && (secrets.isEmpty() ? account.getCredentialRef() == null : state.canReadEncrypted());
        if (!noChange) {
            credentials.disconnect(context, account);
            identities.applyUserReportedIdentity(account,
                    original.values().getOrDefault("externalAccountId", account.getExternalAccountId()), true);
            account.setCredentialRef(null);
            account.setConnectionStrategyKey(nextStrategy);
            account.setConnectionBindingJson(null);
            account.setAuthStatus(AccountAuthorizationStatusEnum.CONFIGURED.getValue());
            account.setUpdateUserId(context.getOperatorUserId());
            if (!secrets.isEmpty()) {
                String secretPayload = client == null ? JsonPayloads.toJsonString(secrets) : secrets.get("secret");
                if (secretPayload.getBytes(StandardCharsets.UTF_8).length > MAX_SECRET_BYTES) throw invalid();
                account.setCredentialRef(REFERENCE_PREFIX + account.getId() + ":parameters:" + command.commandId());
                credentials.saveSecret(context, account, original.credentialType(), secretPayload, command.commandId());
            }
        }
        if (!noChange || stored.adoptedMethod() == null) {
            account.setConnectionParametersJson(JsonPayloads.toJsonString(new StoredParametersDTO(2,
                    original.method().key(), original.values(), List.copyOf(secrets.keySet()), original.credentialType(),
                    platform.getConnectionConfigVersion() == null ? 1L : platform.getConnectionConfigVersion(),
                    currentMethod, configs.methodHash(currentMethod))));
            if (accounts.updateById(account) != 1) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        audit.recordWorkspaceExecutionAction(context, RESOURCE, account.getId(), commandType(), before,
                account.getAuthStatus(), JsonPayloads.objectNode().put("methodKey", original.method().key())
                        .put("identityVersion", account.getIdentityVersion()).put("authVersion", account.getAuthVersion()),
                command.commandId(), 0L);
        commands.completeConfirmedAction(context, command.commandId(), JsonPayloads.objectNode()
                .put("accountId", account.getId().toString()).put("methodKey", original.method().key())
                .put("authVersion", account.getAuthVersion()).put("authStatus", account.getAuthStatus()));
        return detail(account);
    }

    /** 新事务重新锁原目标并证明原版本已无法执行；不依据网络错误或异常文本终结意图。 */
    private void settleUnexecutable(WorkspaceRequestContext context, Long commandId, Code reason) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var command = requireCommand(context, commandId);
        if (!CommandService.STATUS_APPROVED.equals(command.status())) return;
        var original = snapshot(command.requestJson());
        if (!Objects.equals(command.activePlatformAccountId(), original.accountId())) return;
        var account = accounts.lockAccount(context.getWorkspaceId(), original.accountId(), "active");
        command = requireCommand(context, commandId);
        if (!CommandService.STATUS_APPROVED.equals(command.status())) return;
        boolean unexecutable;
        if (reason == Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID) {
            unexecutable = command.confirmedTime() != null && command.createTime() != null
                    && !command.createTime().plusMinutes(CONFIRMATION_MINUTES).isAfter(LocalDateTime.now());
        } else {
            unexecutable = account == null || !Objects.equals(account.getVersion(), original.accountVersion())
                    || !Objects.equals(account.getIdentityVersion(), original.identityVersion())
                    || !Objects.equals(account.getAuthVersion(), original.authVersion());
            if (!unexecutable) {
                var state = credentials.state(account);
                var platform = platforms.lockByPlatformKey(original.platformKey());
                unexecutable = !Objects.equals(state.credentialVersion(), original.credentialVersion())
                        || platform == null
                        || !Objects.equals(account.getPlatformKey(), original.platformKey());
                if (!unexecutable) {
                    var current = configs.resolve(account.getPlatformKey(),
                            PlatformConnectionConfigSpecDTO.parse(platform.getConnectionConfigJson())).methods().stream()
                            .filter(value -> value.key().equals(original.method().key())).findFirst().orElse(null);
                    if (current == null) unexecutable = true;
                    else {
                        var client = client(account.getPlatformKey(), current);
                        unexecutable = !Objects.equals(configs.methodHash(current), snapshotMethodHash(original))
                                || original.connectionSupported() != (client != null)
                                || !Objects.equals(original.credentialType(),
                                        client == null ? BUNDLE_CREDENTIAL_TYPE : client.credentialType());
                    }
                }
            }
        }
        if (!unexecutable) return;
        if (!commands.failConfirmedAccountParameters(context, commandId, original.accountId(), reason)) return;
        String authStatus = account == null ? null : account.getAuthStatus();
        audit.recordWorkspaceExecutionAction(context, RESOURCE, original.accountId(), "account.parameters.rejected",
                authStatus, authStatus, JsonPayloads.objectNode().put("errorCode", reason.name()), commandId, 0L);
    }

    /** 与现有连接 Owner 一样使用 Spring 事务模板；失败收尾永不加入已回滚的写入事务。 */
    private TransactionTemplate transaction() {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction;
    }

    // 仅账号 Owner 在完成权限和归属校验后复用相同行快照；读取仍不解密或调用平台。
    AccountConnectionParametersDTO detail(TbPlatformAccount account) {
        var platform = catalog.platform(account.getPlatformKey());
        var definition = configs.resolve(account.getPlatformKey(), platform.connectionConfig());
        var state = credentials.state(account);
        var selected = selectedMethod(account, definition);
        var currentMethod = definition.methods().stream().filter(value -> Objects.equals(value.key(), selected))
                .findFirst().orElse(null);
        var stored = stored(account);
        boolean changed = stored != null && definitionChanged(stored, currentMethod);
        var adopted = stored == null ? null : stored.adoptedMethod();
        // 缺少原采用快照的存量参数不能按当前字段的秘密属性或归属重新解释。
        var displayed = changed ? adopted : currentMethod;
        Map<String, String> values = new LinkedHashMap<>();
        if (displayed != null) {
            for (var field : displayed.fields()) if (field.accountOwned() && !field.secret()) {
                values.put(field.key(), "externalAccountId".equals(field.key())
                        ? Objects.toString(account.getExternalAccountId(), "")
                        : stored == null ? "" : stored.values().getOrDefault(field.key(), ""));
            }
        }
        return new AccountConnectionParametersDTO(account.getWorkspaceId(), account.getId(), account.getVersion(),
                account.getIdentityVersion(), account.getAuthVersion(), state.credentialVersion(), platform.version(),
                selected, definition.methods().stream().map(value -> AccountConnectionParametersDTO.MethodDTO.from(value,
                        client(account.getPlatformKey(), value) != null)).toList(), Map.copyOf(values),
                displayed == null ? Map.of() : secretFlags(account, displayed, state, stored, true),
                platform.connectionConfigVersion(), stored == null ? null : stored.adoptedConnectionConfigVersion(),
                changed, currentMethod == null ? null : configs.methodHash(currentMethod),
                adopted == null ? null : configs.methodHash(adopted),
                adopted == null ? null : AccountConnectionParametersDTO.MethodDTO.from(adopted, client(account.getPlatformKey(), adopted) != null));
    }

    private Map<String, String> retainedSecrets(WorkspaceRequestContext context, TbPlatformAccount account,
            PlatformConnectionConfigSpecDTO.MethodDTO method, PlatformAccountCredentialStateDTO state,
            StoredParametersDTO stored, boolean sameMethod, Map<String, String> replacements, Map<String, Boolean> flags) {
        var result = new LinkedHashMap<String, String>();
        boolean recordedSecretNeeded = sameMethod && stored != null && account.getCredentialRef() != null
                && method.fields().stream().anyMatch(field -> field.accountOwned() && field.secret()
                    && retainableSecret(stored, field.key()) && !replacements.containsKey(field.key()));
        if (recordedSecretNeeded && !state.canReadEncrypted()) {
            // 省略是保留，不得在密钥缺失、旧格式或撤销时静默删除已记录的可选 Token。
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        boolean retain = sameMethod && method.fields().stream().anyMatch(field -> field.accountOwned() && field.secret()
                && Boolean.TRUE.equals(flags.get(field.key())) && !replacements.containsKey(field.key()));
        if (!retain) return result;
        String type = stored == null ? Objects.requireNonNull(client(account.getPlatformKey(), method)).credentialType()
                : stored.credentialType();
        var plaintext = credentials.readParameterSecret(context, account, type, state.credentialVersion());
        if (BUNDLE_CREDENTIAL_TYPE.equals(type)) {
            var node = JsonPayloads.parseJson(plaintext);
            if (node == null || !node.isObject()) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            for (var field : method.fields()) if (field.accountOwned() && field.secret()
                    && Boolean.TRUE.equals(flags.get(field.key())) && !replacements.containsKey(field.key())
                    && node.has(field.key())) {
                if (!node.get(field.key()).isTextual()) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
                result.put(field.key(), node.get(field.key()).asText());
            }
        } else result.put("secret", plaintext);
        return result;
    }

    private Map<String, Boolean> secretFlags(TbPlatformAccount account, PlatformConnectionConfigSpecDTO.MethodDTO method,
            PlatformAccountCredentialStateDTO state, StoredParametersDTO stored, boolean sameMethod) {
        Map<String, Boolean> result = new LinkedHashMap<>();
        for (var field : method.fields()) if (field.accountOwned() && field.secret()) {
            result.put(field.key(), sameMethod && state.canReadEncrypted()
                    && (stored == null ? "secret".equals(field.key()) && client(account.getPlatformKey(), method) != null
                        : retainableSecret(stored, field.key())));
        }
        return Map.copyOf(result);
    }

    private boolean retainableSecret(StoredParametersDTO stored, String fieldKey) {
        return stored.adoptedMethod() != null && stored.secretFields().contains(fieldKey)
                && stored.adoptedMethod().fields().stream()
                    .anyMatch(field -> field.accountOwned() && field.secret() && field.key().equals(fieldKey));
    }

    private String selectedMethod(TbPlatformAccount account, PlatformConnectionConfigSpecDTO config) {
        var stored = stored(account);
        if (stored != null) return stored.methodKey();
        return config.methods().stream().filter(value -> account.getConnectionStrategyKey() == null
                        || Objects.equals(value.strategyKey(), account.getConnectionStrategyKey()))
                .map(PlatformConnectionConfigSpecDTO.MethodDTO::key).findFirst().orElse(null);
    }

    // 只有已部署的 fixed 手动 Secret 协议且表单与现有 DTO 精确一致，才能直接消费此配置。
    private AccountConnectionClient client(String platformKey, PlatformConnectionConfigSpecDTO.MethodDTO method) {
        if (method.type() != PlatformConnectionMethodTypeEnum.APP_CREDENTIALS
                && method.type() != PlatformConnectionMethodTypeEnum.TOKEN) return null;
        if (method.authProtocol() != null && (!Set.of("apiKey", "appCredentials").contains(method.authProtocol())
                || !"form".equals(method.interaction()) || !method.executionModes().contains("serverApi"))) return null;
        boolean shape = method.fields().size() == 2 && method.fields().stream().allMatch(PlatformConnectionConfigSpecDTO.FieldDTO::accountOwned)
                && method.fields().stream().anyMatch(field -> field.key().equals("externalAccountId") && !field.secret() && field.required())
                && method.fields().stream().anyMatch(field -> field.key().equals("secret") && field.secret() && field.required());
        if (!shape || method.strategyKey() == null) return null;
        var matches = clients.stream().filter(value -> value.identityMode() == PlatformProtocolIdentityModeEnum.FIXED
                && value.platformKeys().contains(platformKey) && value.supportsManualSecret()
                && value.strategyKey().equals(method.strategyKey())).limit(2).toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private Map<String, String> ordinaryValues(PlatformConnectionConfigSpecDTO.MethodDTO method,
            Map<String, String> values, String identity) {
        if (values == null || values.values().stream().anyMatch(Objects::isNull)
                || values.keySet().stream().anyMatch(key -> method.fields().stream()
                .noneMatch(field -> field.accountOwned() && field.key().equals(key) && !field.secret()))) throw invalid();
        var result = new LinkedHashMap<String, String>();
        for (var field : method.fields()) if (field.accountOwned() && !field.secret()) {
            String value = values.getOrDefault(field.key(), "externalAccountId".equals(field.key())
                    ? Objects.toString(identity, "") : "").strip();
            if (value.length() > field.maxLength() || field.required() && value.isEmpty()
                    || field.options() != null && !field.options().isEmpty() && !value.isEmpty()
                    && field.options().stream().noneMatch(option -> option.value().equals(value))) throw invalid();
            result.put(field.key(), value);
        }
        return Map.copyOf(result);
    }

    private Map<String, String> secretValues(PlatformConnectionConfigSpecDTO.MethodDTO method, Map<String, String> supplied) {
        Map<String, String> values = supplied == null ? Map.of() : supplied;
        if (values.keySet().stream().anyMatch(key -> method.fields().stream()
                .noneMatch(field -> field.accountOwned() && field.key().equals(key) && field.secret()))) throw invalid();
        var result = new LinkedHashMap<String, String>();
        for (var field : method.fields()) if (field.accountOwned() && field.secret()) {
            var value = values.get(field.key());
            if (value != null && value.length() > field.maxLength()) throw invalid();
            if (value != null && !value.isBlank()) result.put(field.key(), value);
        }
        return result;
    }

    private PlatformConnectionConfigSpecDTO.MethodDTO method(String platformKey, PlatformConnectionConfigSpecDTO config, String key) {
        return configs.resolve(platformKey, config).methods().stream().filter(value -> value.key().equals(key)).findFirst()
                .orElseThrow(() -> new BusinessException(Code.PARAM_VERIFY_FAILED, "所选连接方式不存在或已调整，请重新读取配置"));
    }

    private StoredParametersDTO stored(TbPlatformAccount account) {
        var json = account.getConnectionParametersJson();
        if (json == null || json.isBlank() || "{}".equals(json.strip())) return null;
        try {
            var value = mapper.reader().with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(json);
            if (!value.isObject() || !value.path("schemaVersion").isIntegralNumber()
                    || !value.path("methodKey").isTextual() || !value.path("credentialType").isTextual()
                    || !value.path("values").isObject() || !value.path("secretFields").isArray()) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
            for (var parameter : value.path("values")) if (!parameter.isTextual()) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
            for (var field : value.path("secretFields")) if (!field.isTextual()) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
            StoredParametersDTO result = mapper.readerFor(StoredParametersDTO.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(value);
            if (result == null || result.schemaVersion() < 1 || result.schemaVersion() > 2 || result.methodKey() == null || result.values() == null
                    || result.values().values().stream().anyMatch(Objects::isNull) || result.secretFields() == null
                    || result.secretFields().stream().anyMatch(Objects::isNull) || result.credentialType() == null
                    || !validator.validate(result).isEmpty()
                    || new HashSet<>(result.secretFields()).size() != result.secretFields().size()
                    || result.secretFields().stream().anyMatch(result.values()::containsKey)) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
            if (result.schemaVersion() == 1 && (value.has("adoptedMethod")
                    || value.has("adoptedConnectionConfigVersion") || value.has("adoptedDefinitionHash"))) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
            if (result.adoptedMethod() != null && (!Objects.equals(result.methodKey(), result.adoptedMethod().key())
                    || result.adoptedDefinitionHash() != null && !Objects.equals(result.adoptedDefinitionHash(), configs.methodHash(result.adoptedMethod()))))
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            if (result.adoptedMethod() != null) {
                try {
                    configs.validate(new PlatformConnectionConfigSpecDTO(result.adoptedMethod().authProtocol() == null ? 1 : 2,
                            List.of(result.adoptedMethod())));
                } catch (BusinessException exception) {
                    throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
                }
            }
            return result;
        } catch (java.io.IOException exception) { throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT); }
    }

    private boolean definitionChanged(StoredParametersDTO stored, PlatformConnectionConfigSpecDTO.MethodDTO current) {
        return current == null || stored.adoptedMethod() == null
                || !Objects.equals(configs.methodHash(stored.adoptedMethod()), configs.methodHash(current));
    }

    private String snapshotMethodHash(AccountParametersSnapshotDTO snapshot) {
        return snapshot.methodDefinitionHash() == null ? configs.methodHash(snapshot.method()) : snapshot.methodDefinitionHash();
    }

    private AccountParametersSnapshotDTO snapshot(String json) {
        try {
            var result = mapper.readValue(json, AccountParametersSnapshotDTO.class);
            if (result == null || result.schemaVersion() < 1 || result.schemaVersion() > 2 || result.accountId() == null || result.accountVersion() == null
                    || result.identityVersion() == null || result.authVersion() == null || result.platformVersion() == null
                    || result.method() == null || result.values() == null || result.credentialType() == null) throw invalid();
            configs.validate(new PlatformConnectionConfigSpecDTO(result.method().authProtocol() == null ? 1 : 2, List.of(result.method())));
            if (result.methodDefinitionHash() != null && !configs.methodHash(result.method()).equals(result.methodDefinitionHash())) throw invalid();
            ordinaryValues(result.method(), result.values(), result.values().getOrDefault("externalAccountId", ""));
            return result;
        } catch (JsonProcessingException exception) { throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID); }
    }

    private CommandRefDTO requireCommand(WorkspaceRequestContext context, Long commandId) {
        var result = commands.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!commandType().equals(result.commandType()) || !Objects.equals(result.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(result.requiresConfirmation())) throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        return result;
    }

    private AccountParametersConfirmationDTO confirmation(CommandRefDTO command, AccountParametersSnapshotDTO original) {
        return new AccountParametersConfirmationDTO(command.commandId(), command.workspaceId(), original.accountId(),
                command.status(), command.createTime().plusMinutes(CONFIRMATION_MINUTES), original.method().key(),
                original.method().displayName(), original.values(), original.method().fields().stream()
                        .filter(PlatformConnectionConfigSpecDTO.FieldDTO::accountOwned).toList());
    }

    private void requireVersions(TbPlatformAccount account, PlatformAccountCredentialStateDTO state,
            Long version, Integer identityVersion, Integer authVersion, Long credentialVersion) {
        if (!Objects.equals(account.getVersion(), version) || !Objects.equals(account.getIdentityVersion(), identityVersion)
                || !Objects.equals(account.getAuthVersion(), authVersion)
                || !Objects.equals(state.credentialVersion(), credentialVersion)) throw changed();
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private String commandType() { return AccountCommandTypeEnum.PARAMETERS_SAVE.getValue(); }
    private BusinessException changed() { return new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT); }
    private BusinessException invalid() { return new BusinessException(Code.PARAM_VERIFY_FAILED); }

    /** 仅无秘密元数据；秘密字段只保存键，不保存值、摘要或凭据引用。 */
    private record StoredParametersDTO(
            @Min(1) @Max(2) int schemaVersion,
            @NotBlank @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_]{0,63}") String methodKey,
            @NotNull @Size(max = 16)
            Map<@Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_]{0,63}") String, @NotNull @Size(max = 4096) String> values,
            @NotNull @Size(max = 16)
            List<@Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_]{0,63}") String> secretFields,
            @NotBlank @Size(max = 128) String credentialType,
            @Positive Long adoptedConnectionConfigVersion,
            @jakarta.validation.Valid PlatformConnectionConfigSpecDTO.MethodDTO adoptedMethod,
            @Pattern(regexp = "[a-f0-9]{64}") String adoptedDefinitionHash) {}
}
