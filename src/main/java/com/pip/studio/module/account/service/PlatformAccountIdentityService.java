package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountIdentityBindingEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import com.pip.studio.module.account.model.dto.AccountContentPolicy;
import com.pip.studio.module.account.model.form.PlatformAccountRecordSaveForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Objects;
import java.net.URI;

/** 通用账号记录与身份版本 Owner，不验证外部凭据，不推导平台发送资格。 */
@Service
@RequiredArgsConstructor
public class PlatformAccountIdentityService {
    /** 当前可管理账号状态。 */
    private static final String ACTIVE_STATUS = "active";
    /** 新账号的身份和授权业务初始版本。 */
    private static final int INITIAL_VERSION = 1;
    /** 账号记录审计资源类型。 */
    private static final String ACCOUNT_RESOURCE = "platform_account";
    /** 通用账号保存审计动作。 */
    private static final String SAVE_RECORD_ACTION = "account.record.save";
    /** 账号头像仅为低频展示引用，原位保存在账号元数据中。 */
    private static final String AVATAR_KEY = "avatarUrl";
    /** 头像公开地址或同源图片路径的最大字符数。 */
    private static final int MAX_AVATAR_LENGTH = 2048;
    /** 元数据用现有 Jackson 严格解析，防止修改头像时丢弃重复键或尾部历史数据。 */
    private static final ObjectReader METADATA_READER = new ObjectMapper().reader()
            .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final TbPlatformAccountMapper accountMapper;
    private final WorkspaceService workspaceService;
    private final SocialPlatformCatalogService catalogService;
    private final AuditLogService auditLogService;
    private final Validator validator;

    /**
     * 读取指定账号的当前身份和已记录授权事实，不取激活账号，不读取秘密。
     *
     * @param context 明确空间和真实操作者
     * @param accountId 明确账号 ID
     * @return 当前只读身份快照；不代表实时有效能力，不产生外部副作用
     */
    public PlatformAccountIdentityDTO snapshot(WorkspaceRequestContext context, Long accountId) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        TbPlatformAccount row = accountId == null ? null : accountMapper.selectOne(Wrappers.<TbPlatformAccount>lambdaQuery()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPlatformAccount::getId, accountId).eq(TbPlatformAccount::getStatus, ACTIVE_STATUS));
        if (row == null) {
            throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        }
        return snapshot(row);
    }

    /**
     * 创建或 CAS 保存通用账号记录。平台身份创建后不可更换，自报身份不等于已授权。
     * 修改外部身份会使旧连接引用和 scope 失效；不会调用平台接口、生成内容或切换激活账号。
     *
     * @param context 服务端解析的空间和操作者
     * @param form 通用账号资料；更新必须提供 expectedVersion
     * @return 保存后的身份快照；写入和审计同一事务
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountIdentityDTO saveRecord(WorkspaceRequestContext context, PlatformAccountRecordSaveForm form) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.ACCOUNT_RECORD_INVALID);
        }
        boolean creating = form.accountId() == null;
        TbPlatformAccount row;
        if (creating) {
            if (form.expectedVersion() != null) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
            requireNewRecordAllowed(form.platformKey());
            row = new TbPlatformAccount();
            row.setWorkspaceId(context.getWorkspaceId());
            row.setPlatformKey(form.platformKey());
            row.setStatus(ACTIVE_STATUS);
            row.setActive(false);
            row.setVersion(0L);
            row.setMetaJson("{}");
            row.setCreateUserId(context.getOperatorUserId());
        } else {
            row = lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
            if (!Objects.equals(row.getVersion(), form.expectedVersion())) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
            if (!Objects.equals(row.getPlatformKey(), form.platformKey())) {
                throw new BusinessException(Code.ACCOUNT_RECORD_INVALID, "已有账号不能更换平台");
            }
        }
        String before = creating ? AccountIdentityBindingEnum.UNKNOWN.getValue() : row.getIdentityBinding();
        applyAvatarUrl(row, form.avatarUrl());
        applyUserReportedIdentity(row, form.externalAccountId(), false);
        row.setName(text(form.name()));
        if (form.displayName() != null) row.setDisplayName(text(form.displayName()));
        else if (creating) row.setDisplayName(text(form.name()));
        if (form.accountUrl() != null) row.setAccountUrl(normalizeAccountUrl(form.accountUrl()));
        if (form.accountType() != null) row.setAccountType(form.accountType());
        row.setAuthorName(text(form.authorName()));
        row.setUpdateUserId(context.getOperatorUserId());
        try {
            requireUpdated(creating ? accountMapper.insert(row) : accountMapper.updateById(row));
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.ACCOUNT_IDENTITY_DUPLICATE);
        }
        auditLogService.recordWorkspaceAction(context, ACCOUNT_RESOURCE, row.getId(), SAVE_RECORD_ACTION,
                before, row.getIdentityBinding(), JsonPayloads.objectNode().put("platformKey", row.getPlatformKey())
                        .put("identityVersion", row.getIdentityVersion()).put("authVersion", row.getAuthVersion()));
        return snapshot(row);
    }

    // 同模块的账号配置和画像服务共享账号行锁；仅供事务内使用，不对其他模块暴露 Entity。
    TbPlatformAccount lockAccount(WorkspaceRequestContext context, Long accountId, WorkspacePermissionEnum permission) {
        requirePermission(context, permission);
        TbPlatformAccount row = accountId == null ? null
                : accountMapper.lockAccount(context.getWorkspaceId(), accountId, ACTIVE_STATUS);
        if (row == null) {
            throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        }
        return row;
    }

    // 旧微信新增与通用新增共用目录门禁，停用不影响已有账号的资料维护。
    void requireNewRecordAllowed(String platformKey) {
        var platform = catalogService.platform(platformKey);
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status()) || !platform.allowAddAccount()) {
            throw new BusinessException(Code.ACCOUNT_PLATFORM_DISABLED);
        }
    }

    // 两个保存入口必须共用失效规则。只改显示名不会丢失授权，改身份不能复用旧身份的秘密。
    void applyUserReportedIdentity(TbPlatformAccount row, String reportedIdentity, boolean newCredential) {
        String nextIdentity = text(reportedIdentity);
        boolean creating = row.getId() == null;
        boolean changed = !Objects.equals(text(row.getExternalAccountId()), nextIdentity);
        requireReportedIdentityChangeAllowed(row, nextIdentity);
        boolean loseVerification = newCredential
                && AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(row.getIdentityBinding());
        if (creating) {
            row.setIdentityVersion(INITIAL_VERSION);
            row.setAuthVersion(INITIAL_VERSION);
            row.setVersion(0L);
        } else {
            requireBusinessVersion(row.getIdentityVersion());
            requireBusinessVersion(row.getAuthVersion());
            if (changed || loseVerification) {
                row.setIdentityVersion(nextVersion(row.getIdentityVersion()));
            }
            if (changed || newCredential) {
                row.setAuthVersion(nextVersion(row.getAuthVersion()));
            }
        }
        if (creating || changed || newCredential) {
            row.setIdentityBinding(nextIdentity.isEmpty() ? AccountIdentityBindingEnum.UNKNOWN.getValue()
                    : AccountIdentityBindingEnum.USER_REPORTED.getValue());
            row.setVerifiedExternalIdentity(null);
            row.setScopesJson("[]");
            row.setAuthExpiresAt(null);
            row.setLastAuthTime(null);
            row.setConnectionVerifiedAt(null);
            row.setConnectionValidUntil(null);
            if (creating || changed) {
                row.setCredentialRef(null);
                row.setConnectionStrategyKey(null);
                row.setConnectionBindingJson(null);
            }
            row.setAuthStatus(nextIdentity.isEmpty() ? AccountAuthorizationStatusEnum.UNCONFIGURED.getValue()
                    : text(row.getCredentialRef()).isEmpty() ? AccountAuthorizationStatusEnum.MISSING_SECRET.getValue()
                    : AccountAuthorizationStatusEnum.CONFIGURED.getValue());
        }
        row.setExternalAccountId(nextIdentity.isEmpty() ? null : nextIdentity);
    }

    // 参数准备复用同一纯校验，不为仍绑定凭据的不同身份创建不可执行确认。
    void requireReportedIdentityChangeAllowed(TbPlatformAccount row, String reportedIdentity) {
        if (row.getId() != null && !Objects.equals(text(row.getExternalAccountId()), text(reportedIdentity))
                && !text(row.getCredentialRef()).isEmpty()) {
            throw new BusinessException(Code.ACCOUNT_BOUND_IDENTITY_IMMUTABLE);
        }
    }

    // 同模块连接状态复用同一行快照，避免拆查询后混合不同版本。
    PlatformAccountIdentityDTO snapshot(TbPlatformAccount row) {
        requireBusinessVersion(row.getIdentityVersion());
        requireBusinessVersion(row.getAuthVersion());
        boolean validBinding = Arrays.stream(AccountIdentityBindingEnum.values())
                .anyMatch(value -> value.getValue().equals(row.getIdentityBinding()));
        boolean validStatus = Arrays.stream(AccountAuthorizationStatusEnum.values())
                .anyMatch(value -> value.getValue().equals(row.getAuthStatus()));
        var scopes = JsonPayloads.parseJson(row.getScopesJson());
        boolean verified = AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(row.getIdentityBinding());
        boolean authorized = AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(row.getAuthStatus());
        boolean credentialVerified = AccountAuthorizationStatusEnum.CREDENTIAL_VERIFIED.getValue().equals(row.getAuthStatus());
        if (!validBinding || !validStatus || scopes == null || !scopes.isArray()
                || (verified && text(row.getVerifiedExternalIdentity()).isEmpty())
                || (!verified && !text(row.getVerifiedExternalIdentity()).isEmpty())
                || (credentialVerified && (!verified || text(row.getCredentialRef()).isEmpty()
                    || text(row.getConnectionStrategyKey()).isEmpty() || row.getConnectionVerifiedAt() == null
                    || row.getConnectionValidUntil() == null || !scopes.isEmpty() || row.getAuthExpiresAt() != null))
                || (authorized && (!verified || text(row.getCredentialRef()).isEmpty()
                    || text(row.getConnectionStrategyKey()).isEmpty() || row.getAuthExpiresAt() == null))) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        for (var scope : scopes) {
            if (!scope.isTextual() || scope.asText().isBlank()) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
        }
        return new PlatformAccountIdentityDTO(row.getId(), row.getWorkspaceId(), row.getVersion(),
                row.getPlatformKey(), row.getName(), text(row.getExternalAccountId()), text(row.getAuthorName()),
                row.getIdentityBinding(), row.getIdentityVersion(), row.getVerifiedExternalIdentity(),
                row.getAuthStatus(), row.getAuthVersion(), JsonPayloads.parseTextArray(row.getScopesJson()),
                row.getAuthExpiresAt(), row.getConnectionStrategyKey(), !text(row.getCredentialRef()).isEmpty(), avatarUrl(row),
                row.getDisplayName(), row.getAccountUrl(), row.getAccountType(),
                AccountContentPolicy.types(row.getContentTypesJson(), true), Boolean.TRUE.equals(row.getActive()),
                row.getStatus(), row.getConnectionVerifiedAt());
    }

    /** 同模块画像 Owner 复用目录边界，避免目录与画像服务循环依赖。 */
    com.pip.studio.module.account.model.dto.SocialPlatformRefDTO platform(String platformKey) {
        return catalogService.platform(platformKey);
    }

    void auditDefault(WorkspaceRequestContext context, Long before, Long after, String action) {
        auditLogService.recordWorkspaceAction(context, ACCOUNT_RESOURCE, after == null ? 0L : after, action,
                before == null ? null : before.toString(), after == null ? null : after.toString(),
                JsonPayloads.objectNode().put("workspaceId", context.getWorkspaceId()));
    }

    private String normalizeAccountUrl(String supplied) {
        if (supplied.isBlank()) return null;
        String value = supplied.strip();
        try {
            var uri = URI.create(value);
            if (("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null) return value;
        } catch (IllegalArgumentException ignored) {}
        throw new BusinessException(Code.ACCOUNT_RECORD_INVALID, "账号主页必须是公开HTTP或HTTPS地址");
    }
    // 同模块资料入口共用头像语义；省略保持全部历史元数据，显式空字符串只移除头像键。
    void applyAvatarUrl(TbPlatformAccount row, String supplied) {
        if (supplied == null) return;
        String normalized = normalizeAvatarUrl(supplied);
        ObjectNode metadata = metadata(row);
        if (normalized == null) metadata.remove(AVATAR_KEY);
        else metadata.put(AVATAR_KEY, normalized);
        row.setMetaJson(metadata.toString());
    }

    // 仅投影有类型头像键，不把其他元数据或连接秘密带入身份响应。
    String avatarUrl(TbPlatformAccount row) {
        var value = metadata(row).get(AVATAR_KEY);
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        try {
            return normalizeAvatarUrl(value.asText());
        } catch (BusinessException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    private ObjectNode metadata(TbPlatformAccount row) {
        try {
            var source = row.getMetaJson();
            var value = METADATA_READER.readTree(source == null || source.isBlank() ? "{}" : source);
            if (!(value instanceof ObjectNode object)) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            return object;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    /** 复用项目公开图片地址语义，只记录地址；不远程抓取，不允许协议相对地址、脚本或任意对象 Key。 */
    private String normalizeAvatarUrl(String supplied) {
        String value = supplied.strip();
        if (value.isEmpty()) return null;
        if (value.length() > MAX_AVATAR_LENGTH || value.indexOf('\\') >= 0) throw invalidAvatar();
        try {
            URI uri = URI.create(value);
            if (uri.isAbsolute()) {
                boolean web = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
                if (web && uri.getHost() != null && uri.getRawUserInfo() == null) return value;
            } else if (uri.getRawAuthority() == null && uri.getRawQuery() == null && uri.getRawFragment() == null) {
                String path = uri.getPath();
                boolean imagePath = path != null && (path.startsWith("assets/images/")
                        || path.startsWith("/assets/images/") || path.startsWith("platform-logos/"));
                if (imagePath && value.equals(uri.normalize().toString()) && !path.contains("..")
                        && value.matches("[a-zA-Z0-9/_\\-.]+")) return value;
            }
        } catch (IllegalArgumentException exception) {
            throw invalidAvatar();
        }
        throw invalidAvatar();
    }

    private BusinessException invalidAvatar() {
        return new BusinessException(Code.PARAM_VERIFY_FAILED, "头像必须使用 HTTP/HTTPS 图片地址或受控同源图片路径");
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private void requireBusinessVersion(Integer version) {
        if (version == null || version < INITIAL_VERSION) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    private int nextVersion(Integer version) {
        requireBusinessVersion(version);
        if (version == Integer.MAX_VALUE) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        return version + 1;
    }

    private void requireUpdated(int count) {
        if (count != 1) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
    }

    private static String text(String value) {
        return TextValues.trimToEmpty(value);
    }
}
