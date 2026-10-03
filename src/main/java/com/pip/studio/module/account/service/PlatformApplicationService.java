package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformApplication;
import com.pip.studio.module.account.mapper.TbPlatformApplicationMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformApplicationRefDTO;
import com.pip.studio.module.account.model.form.PlatformApplicationSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_INTEGRATION_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 平台接入应用配置 Owner；不调用第三方协议，也不读取租户账号密文。 */
@Service
@RequiredArgsConstructor
public class PlatformApplicationService {
    private static final int MAX_PAGE_SIZE = 100;
    /**
     * 当前已部署的平台级应用凭据解析器只支持环境变量受控引用。
     * 新的凭据后端接入时必须显式扩展此策略和对应 external resolver。
     */
    private static final Pattern MANAGED_CREDENTIAL_REF = Pattern.compile("env:[A-Z][A-Z0-9_]{1,127}");

    private final TbPlatformApplicationMapper applications;
    private final TbSocialPlatformMapper platforms;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;

    public PageResponseVO<PlatformApplicationRefDTO> page(CurrentUserIdentity actor, String platformKey,
            String query, int page, int pageSize) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String keyword = query == null ? "" : query.strip();
        var wrapper = Wrappers.<TbPlatformApplication>lambdaQuery()
                .eq(platformKey != null && !platformKey.isBlank(),
                        TbPlatformApplication::getPlatformKey, platformKey)
                .and(!keyword.isEmpty(), w -> w.like(TbPlatformApplication::getApplicationKey, keyword)
                        .or().like(TbPlatformApplication::getApplicationName, keyword))
                .orderByAsc(TbPlatformApplication::getPlatformKey)
                .orderByAsc(TbPlatformApplication::getApplicationKey);
        var result = applications.selectPage(new Page<>(page, pageSize), wrapper);
        return new PageResponseVO<>(result.getRecords().stream().map(this::ref).toList(), result.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public PlatformApplicationRefDTO save(CurrentUserIdentity actor, PlatformApplicationSaveForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_INTEGRATION_EDIT);
        if (form == null || validator.validate(form).stream().findAny().isPresent()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (platforms.selectOne(Wrappers.<com.pip.studio.module.account.entity.TbSocialPlatform>lambdaQuery()
                .eq(com.pip.studio.module.account.entity.TbSocialPlatform::getPlatformKey, form.platformKey())) == null) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
        validateJsonArrayOrObject(form.scopesJson(), "Scope");
        if (form.externalIdentityMappingJson() != null && !form.externalIdentityMappingJson().isBlank()) {
            var mapping = JsonPayloads.parseJson(form.externalIdentityMappingJson());
            if (mapping == null || !mapping.isObject()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "外部身份映射必须是 JSON 对象");
            }
        }
        String credentialRef = clean(form.credentialRef());
        if (credentialRef != null && !MANAGED_CREDENTIAL_REF.matcher(credentialRef).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "凭据引用必须是受控的 env:NAME 格式");
        }
        if ("clientHandoff".equals(form.authType()) && credentialRef != null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "客户端接力应用不应保存服务端凭据引用");
        }
        if ("active".equals(form.status()) && !"clientHandoff".equals(form.authType())
                && (credentialRef == null || credentialRef.isBlank())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "服务端接入应用启用前必须绑定受控凭据引用");
        }
        if (credentialRef != null && !MANAGED_CREDENTIAL_REF.matcher(credentialRef).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "凭据引用必须是受控的 env:NAME 格式");
        }
        if ("disabled".equals(form.status())
                && (form.disabledReason() == null || form.disabledReason().isBlank())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "停用接入应用必须填写停用原因");
        }
        TbPlatformApplication row = form.applicationId() == null ? null : applications.selectById(form.applicationId());
        boolean creating = row == null;
        if (!creating && !form.platformKey().equals(row.getPlatformKey())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (!creating && (form.expectedVersion() == null || !form.expectedVersion().equals(row.getVersion()))) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (creating) {
            row = new TbPlatformApplication();
            row.setPlatformKey(form.platformKey());
            row.setApplicationKey(form.applicationKey());
            row.setCreateUserId(actor.userId());
            row.setVersion(0L);
        }
        row.setApplicationName(form.applicationName().strip());
        row.setCredentialRef(credentialRef);
        row.setAuthType(form.authType());
        row.setScopesJson(form.scopesJson().strip());
        row.setCallbackPolicy(clean(form.callbackPolicy()));
        row.setTokenRefreshPolicy(clean(form.tokenRefreshPolicy()));
        row.setRevokePolicy(clean(form.revokePolicy()));
        row.setExternalIdentityMappingJson(clean(form.externalIdentityMappingJson()));
        row.setAppVersion(clean(form.appVersion()));
        row.setStatus(form.status());
        row.setDisabledReason(clean(form.disabledReason()));
        row.setUpdateUserId(actor.userId());
        try {
            if ((creating ? applications.insert(row) : applications.updateById(row)) != 1) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "同一平台下的应用标识已存在");
        }
        audit.recordSystemAction(actor.userId(), "platform_application", row.getId(),
                "platformApplication.save", creating ? "missing" : "existing", row.getStatus(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("platformKey", row.getPlatformKey())
                        .put("applicationKey", row.getApplicationKey())
                        .put("status", row.getStatus())
                        .put("reason", form.reason()));
        return ref(row);
    }

    private PlatformApplicationRefDTO ref(TbPlatformApplication row) {
        return new PlatformApplicationRefDTO(row.getId(), row.getPlatformKey(), row.getApplicationKey(),
                row.getApplicationName(), row.getCredentialRef(), row.getAuthType(), row.getScopesJson(),
                row.getCallbackPolicy(), row.getTokenRefreshPolicy(), row.getRevokePolicy(),
                row.getExternalIdentityMappingJson(), row.getAppVersion(), row.getStatus(),
                row.getDisabledReason(), row.getVersion());
    }

    private String clean(String value) {
        if (value == null) return null;
        String result = value.strip();
        return result.isEmpty() ? null : result;
    }

    private void validateJsonArrayOrObject(String value, String label) {
        var node = JsonPayloads.parseJson(value);
        if (node == null || !(node.isArray() || node.isObject())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, label + "必须是合法 JSON 数组或对象");
        }
    }
}
