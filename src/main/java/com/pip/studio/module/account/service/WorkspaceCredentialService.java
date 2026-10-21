package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CredentialStorageStatusEnum;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbWorkspaceCredential;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbWorkspaceCredentialMapper;
import com.pip.studio.module.account.model.dto.CredentialStorageMetadataDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialStateDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** 账号模块唯一凭据存储入口；外部授权验证和发布状态机不在这里实现。 */
@Service
@RequiredArgsConstructor
public class WorkspaceCredentialService {
    /** 仅用于辨认历史存储，发布读取绝不接受该格式。 */
    static final String LEGACY_FORMAT = "legacy_plaintext";
    /** 凭据用途由已实现连接策略指定，不能是 URL、脚本或用户秘密。 */
    private static final Pattern TYPE_PATTERN = Pattern.compile("[a-z][a-z0-9_.-]{1,63}");
    /** 可读取凭据状态。 */
    private static final String ACTIVE_STATUS = "active";
    /** 凭据存储审计资源类型。 */
    private static final String AUDIT_RESOURCE = "workspace_credential";
    /** 新保存或替换秘密的稳定审计动作。 */
    private static final String SAVE_ACTION = "account.credential.store";
    /** 显式历史存储迁移的审计动作。 */
    private static final String MIGRATE_ACTION = "account.credential.migrate";
    /** 存储密钥轮换的审计动作，不表示外部 Secret 已轮换。 */
    private static final String ROTATE_ACTION = "account.credential.rotate";
    /** 存储加密上下文用途标识，防止其他加密数据被当作账号秘密。 */
    private static final String CIPHER_CONTEXT = "pip-studio.account-credential";
    /** 历史环境变量引用不允许由业务数据选择任意部署秘密。 */
    private static final String ENV_REFERENCE_PREFIX = "env:";

    private final TbWorkspaceCredentialMapper credentialMapper;
    private final TbPlatformAccountMapper accountMapper;
    private final PlatformAccountIdentityService identityService;
    private final WorkspaceService workspaceService;
    private final AuditLogService auditLogService;
    private final CredentialCipher cipher;

    /**
     * 读取明确账号的存储状态，只查询无秘密投影，不解密或迁移。
     *
     * @param context 当前空间和操作者
     * @param accountId 明确账号 ID
     * @return 存储摘要，不代表可发送或已授权
     */
    public PlatformAccountCredentialStateDTO state(WorkspaceRequestContext context, Long accountId) {
        var identity = identityService.snapshot(context, accountId);
        TbPlatformAccount account = accountMapper.selectOne(Wrappers.<TbPlatformAccount>lambdaQuery()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPlatformAccount::getId, identity.id()).eq(TbPlatformAccount::getStatus, ACTIVE_STATUS));
        if (account == null) {
            throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        }
        return state(account);
    }

    // 同模块只读存储投影。账号数据由调用方按当前权限获取，不拉取 f_secret_value。
    PlatformAccountCredentialStateDTO state(TbPlatformAccount account) {
        CredentialStorageMetadataDTO metadata = text(account.getCredentialRef()).isEmpty() ? null
                : credentialMapper.storageMetadata(account.getWorkspaceId(), account.getCredentialRef());
        CredentialStorageStatusEnum status = storageStatus(account, metadata);
        return new PlatformAccountCredentialStateDTO(account.getWorkspaceId(), account.getId(),
                account.getIdentityVersion(), account.getAuthVersion(), metadata == null ? null : metadata.version(),
                status.getValue(), metadata == null ? null : metadata.cipherFormat(),
                metadata == null ? null : metadata.keyId(), status == CredentialStorageStatusEnum.ENCRYPTED);
    }

    // 只在已确认的凭据配置事务里写入；账号行锁必须先于凭据行锁，不自动验证平台。
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    void saveSecret(WorkspaceRequestContext context, TbPlatformAccount account, String credentialType,
            String secret, Long commandId) {
        requirePermission(context, account, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        requireType(credentialType);
        String ref = text(account.getCredentialRef());
        requireManagedReference(ref);
        TbWorkspaceCredential row = credentialMapper.lockCredential(account.getWorkspaceId(), ref);
        boolean creating = row == null;
        if (creating) {
            row = new TbWorkspaceCredential();
            row.setWorkspaceId(account.getWorkspaceId());
            row.setCredentialRef(ref);
            row.setCredentialType(credentialType);
            row.setVersion(0L);
            row.setMetaJson("{}");
            row.setCreateUserId(context.getOperatorUserId());
        } else {
            requireBinding(account, row, true);
            if (!Objects.equals(row.getCredentialType(), credentialType)) {
                throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
            }
        }
        String beforeFormat = row.getCipherFormat();
        row.setCredentialName(TextValues.blankDefault(account.getName(), "微信公众号发布凭据"));
        row.setPlatformAccountId(account.getId());
        row.setStatus(ACTIVE_STATUS);
        row.setLastMaintenanceCommandId(0L);
        encryptInto(row, TextValues.trimToEmpty(secret), cipher.activeKeyId());
        row.setUpdateUserId(context.getOperatorUserId());
        requireUpdated(creating ? credentialMapper.insert(row) : credentialMapper.updateById(row));
        advanceOwnerVersion(account);
        auditLogService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, row.getId(), SAVE_ACTION,
                beforeFormat, row.getCipherFormat(), JsonPayloads.objectNode()
                        .put("accountId", account.getId()).put("keyId", row.getKeyId()), commandId, 0L);
    }

    // 用独立短事务锁定账号再读秘密，防止将新秘密与旧授权版本拼成缓存上下文；不持锁调用平台。
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    String readSecret(WorkspaceRequestContext context, TbPlatformAccount account, String expectedType) {
        requirePermission(context, account, WorkspacePermissionEnum.PUBLISH_WRITE);
        TbPlatformAccount current = identityService.lockAccount(context, account.getId(), WorkspacePermissionEnum.PUBLISH_WRITE);
        if (!Objects.equals(current.getIdentityVersion(), account.getIdentityVersion())
                || !Objects.equals(current.getAuthVersion(), account.getAuthVersion())
                || !Objects.equals(current.getExternalAccountId(), account.getExternalAccountId())
                || !Objects.equals(current.getCredentialRef(), account.getCredentialRef())
                || !Objects.equals(current.getPlatformKey(), account.getPlatformKey())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        account = current;
        if (AccountAuthorizationStatusEnum.REVOKED.getValue().equals(account.getAuthStatus())
                || AccountAuthorizationStatusEnum.EXPIRED.getValue().equals(account.getAuthStatus())) {
            throw new BusinessException(Code.ACCOUNT_AUTHORIZATION_UNAVAILABLE);
        }
        requireType(expectedType);
        String ref = text(account.getCredentialRef());
        if (ref.isEmpty()) {
            return "";
        }
        requireManagedReference(ref);
        TbWorkspaceCredential row = credentialMapper.selectOne(Wrappers.<TbWorkspaceCredential>lambdaQuery()
                .eq(TbWorkspaceCredential::getWorkspaceId, account.getWorkspaceId())
                .eq(TbWorkspaceCredential::getCredentialRef, ref).eq(TbWorkspaceCredential::getStatus, ACTIVE_STATUS));
        if (row == null || !Objects.equals(expectedType, row.getCredentialType())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        if (LEGACY_FORMAT.equals(row.getCipherFormat())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UPGRADE_REQUIRED);
        }
        requireBinding(account, row, false);
        String secret = decrypt(row);
        if (secret.isBlank()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        return secret;
    }

    // 账号连接 Owner 已锁定账号；管理权限与发布权限分离，已撤销连接不能用旧秘密重新激活。
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    String readConnectionSecret(WorkspaceRequestContext context, TbPlatformAccount account,
            String expectedType, Long expectedVersion) {
        requirePermission(context, account, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        requireType(expectedType);
        if (AccountAuthorizationStatusEnum.REVOKED.getValue().equals(account.getAuthStatus())) {
            throw new BusinessException(Code.ACCOUNT_AUTHORIZATION_UNAVAILABLE);
        }
        TbWorkspaceCredential row = lockForMaintenance(account);
        if (!Objects.equals(row.getVersion(), expectedVersion)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        if (!Objects.equals(row.getCredentialType(), expectedType)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        if (LEGACY_FORMAT.equals(row.getCipherFormat())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UPGRADE_REQUIRED);
        }
        String secret = decrypt(row);
        if (secret.isBlank()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        return secret;
    }

    // 参数 Owner 已锁账号并冻结用途；仅为保留同方式的未改秘密解密，GET 不调用此方法。
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    String readParameterSecret(WorkspaceRequestContext context, TbPlatformAccount account,
            String expectedType, Long expectedVersion) {
        return readConnectionSecret(context, account, expectedType, expectedVersion);
    }

    // 协议凭据 Owner 已在同一事务锁账号；固定用途权限不能由 HTTP 提供，不重开事务锁账号。
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    String readProtocolSecret(WorkspaceRequestContext context, TbPlatformAccount account,
            String expectedType, Long expectedVersion, WorkspacePermissionEnum permission) {
        if (permission != WorkspacePermissionEnum.PUBLISH_WRITE && permission != WorkspacePermissionEnum.PUBLISH_READ) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        requirePermission(context, account, permission);
        requireType(expectedType);
        TbWorkspaceCredential row = lockForMaintenance(account);
        if (expectedVersion == null || !Objects.equals(row.getVersion(), expectedVersion)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        if (!Objects.equals(row.getCredentialType(), expectedType)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        if (LEGACY_FORMAT.equals(row.getCipherFormat())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UPGRADE_REQUIRED);
        }
        requireBinding(account, row, false);
        String secret = decrypt(row);
        if (secret.isBlank()) throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        return secret;
    }

    // 本地断开只停用本账号绑定的存储；不调用供应商、不影响其他账号、不删除历史事实。
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    void disconnect(WorkspaceRequestContext context, TbPlatformAccount account) {
        requirePermission(context, account, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        String ref = text(account.getCredentialRef());
        if (ref.isEmpty() || ref.startsWith(ENV_REFERENCE_PREFIX)) {
            return;
        }
        var row = credentialMapper.lockCredential(account.getWorkspaceId(), ref);
        if (row == null) {
            return;
        }
        try {
            requireBinding(account, row, true);
        } catch (BusinessException exception) {
            if (exception.getCodeInt() == Code.ACCOUNT_CREDENTIAL_UNAVAILABLE.getCode()
                    || exception.getCodeInt() == Code.ACCOUNT_DATA_CONFLICT.getCode()) {
                // 共享或异常引用不允许停用别人存储，但不能阻止当前账号在 Owner 中断开。
                return;
            }
            throw exception;
        }
        if (AccountAuthorizationStatusEnum.REVOKED.getValue().equals(row.getStatus())) {
            return;
        }
        row.setStatus(AccountAuthorizationStatusEnum.REVOKED.getValue());
        row.setUpdateUserId(context.getOperatorUserId());
        requireUpdated(credentialMapper.updateById(row));
        advanceOwnerVersion(account);
    }

    // 维护命令执行阶段使用；调用方先锁账号并复核身份/授权版本。
    TbWorkspaceCredential lockForMaintenance(TbPlatformAccount account) {
        requireManagedReference(account.getCredentialRef());
        TbWorkspaceCredential row = credentialMapper.lockCredential(account.getWorkspaceId(), account.getCredentialRef());
        if (row == null || !ACTIVE_STATUS.equals(row.getStatus()) || text(row.getSecretValue()).isEmpty()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        requireBinding(account, row, true);
        return row;
    }

    // 仅在已确认的存储维护事务中调用，不改变外部秘密或账号授权版本。
    void reencrypt(WorkspaceRequestContext context, TbPlatformAccount account, TbWorkspaceCredential row,
            Long commandId, String targetKeyId, boolean migrateLegacy) {
        requirePermission(context, account, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!Objects.equals(targetKeyId, cipher.activeKeyId())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        boolean legacy = LEGACY_FORMAT.equals(row.getCipherFormat());
        if (legacy != migrateLegacy || (!legacy && !CredentialCipher.FORMAT.equals(row.getCipherFormat()))) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
        String plaintext = legacy ? row.getSecretValue() : decrypt(row);
        String beforeFormat = row.getCipherFormat();
        row.setPlatformAccountId(account.getId());
        encryptInto(row, plaintext, targetKeyId);
        row.setLastMaintenanceCommandId(commandId);
        row.setUpdateUserId(context.getOperatorUserId());
        requireUpdated(credentialMapper.updateById(row));
        advanceOwnerVersion(account);
        auditLogService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, row.getId(),
                migrateLegacy ? MIGRATE_ACTION : ROTATE_ACTION,
                beforeFormat, row.getCipherFormat(), JsonPayloads.objectNode()
                        .put("accountId", account.getId()).put("keyId", row.getKeyId()), commandId, 0L);
    }

    private CredentialStorageStatusEnum storageStatus(TbPlatformAccount account, CredentialStorageMetadataDTO metadata) {
        if (metadata == null || !metadata.hasValue()) {
            return text(account.getCredentialRef()).startsWith(ENV_REFERENCE_PREFIX)
                    ? CredentialStorageStatusEnum.UNAVAILABLE : CredentialStorageStatusEnum.MISSING;
        }
        if (!ACTIVE_STATUS.equals(metadata.status()) || !TYPE_PATTERN.matcher(text(metadata.credentialType())).matches()) {
            return CredentialStorageStatusEnum.UNAVAILABLE;
        }
        if (LEGACY_FORMAT.equals(metadata.cipherFormat())
                && (metadata.platformAccountId() == null || Objects.equals(metadata.platformAccountId(), account.getId()))) {
            return CredentialStorageStatusEnum.LEGACY;
        }
        if (!CredentialCipher.FORMAT.equals(metadata.cipherFormat())
                || !Objects.equals(metadata.platformAccountId(), account.getId())) {
            return CredentialStorageStatusEnum.UNAVAILABLE;
        }
        return cipher.hasKey(metadata.keyId()) ? CredentialStorageStatusEnum.ENCRYPTED
                : CredentialStorageStatusEnum.KEY_UNAVAILABLE;
    }

    private void requireBinding(TbPlatformAccount account, TbWorkspaceCredential row, boolean allowLegacy) {
        boolean legacy = allowLegacy && LEGACY_FORMAT.equals(row.getCipherFormat());
        if (!Objects.equals(account.getWorkspaceId(), row.getWorkspaceId())
                || !Objects.equals(account.getCredentialRef(), row.getCredentialRef())
                || !TYPE_PATTERN.matcher(text(row.getCredentialType())).matches()
                || (row.getPlatformAccountId() != null && !Objects.equals(row.getPlatformAccountId(), account.getId()))
                || (row.getPlatformAccountId() == null && !legacy)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        // 历史无账号绑定的凭据只能在唯一引用成立时迁移，不能猜测共享 App 凭据属于谁。
        if (legacy && accountMapper.selectCount(Wrappers.<TbPlatformAccount>lambdaQuery()
                .eq(TbPlatformAccount::getWorkspaceId, account.getWorkspaceId())
                .eq(TbPlatformAccount::getCredentialRef, row.getCredentialRef())
                .ne(TbPlatformAccount::getId, account.getId())) > 0) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    private void encryptInto(TbWorkspaceCredential row, String plaintext, String keyId) {
        row.setCipherFormat(CredentialCipher.FORMAT);
        row.setKeyId(keyId);
        row.setSecretValue(cipher.encrypt(plaintext, keyId, authenticatedContext(row)));
    }

    private String decrypt(TbWorkspaceCredential row) {
        if (!CredentialCipher.FORMAT.equals(row.getCipherFormat())) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        return cipher.decrypt(row.getSecretValue(), row.getKeyId(), authenticatedContext(row));
    }

    private byte[] authenticatedContext(TbWorkspaceCredential row) {
        if (row.getWorkspaceId() == null || row.getPlatformAccountId() == null || row.getKeyId() == null) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        return JsonPayloads.toJsonString(List.of(CIPHER_CONTEXT, row.getWorkspaceId(), row.getPlatformAccountId(),
                row.getCredentialRef(), row.getCredentialType(), row.getCipherFormat(), row.getKeyId()))
                .getBytes(StandardCharsets.UTF_8);
    }

    private void requirePermission(WorkspaceRequestContext context, TbPlatformAccount account, WorkspacePermissionEnum permission) {
        if (context == null || !Objects.equals(context.getWorkspaceId(), account.getWorkspaceId())) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private void requireManagedReference(String ref) {
        if (text(ref).isEmpty() || text(ref).startsWith(ENV_REFERENCE_PREFIX)) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
    }

    private void requireType(String value) {
        if (value == null || !TYPE_PATTERN.matcher(value).matches()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
    }

    private void requireUpdated(int count) {
        if (count != 1) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        }
    }

    /** 同账号行中的凭据区域写入后同步锁内对象CAS，后续身份保存不能使用旧版本。 */
    private void advanceOwnerVersion(TbPlatformAccount account) {
        if (account.getVersion() == null || account.getVersion() == Long.MAX_VALUE)
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        account.setVersion(account.getVersion() + 1);
    }

    private static String text(String value) {
        return TextValues.trimToEmpty(value);
    }
}
