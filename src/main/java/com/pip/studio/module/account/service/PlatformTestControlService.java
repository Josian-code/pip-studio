package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.form.PlatformTestCatalogControlForm;
import com.pip.studio.module.account.model.form.PlatformTestSceneOpenForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE;

/** 测试协议目录和场景开放 Owner；生产与真实平台没有此旁路。 */
@Service
@RequiredArgsConstructor
public class PlatformTestControlService {
    /** 平台控制事务超时，单位秒；事务内不调用第三方。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 测试协议平台命名空间，必须与环境双重匹配。 */
    private static final String TEST_PREFIX = "test_";

    private final Environment environment;
    private final AdminPermissionService permissions;
    private final TbSocialPlatformMapper platforms;
    private final TbPlatformSceneMapper scenes;
    private final SocialPlatformCatalogService catalog;
    private final PlatformRuleService rules;
    private final PlatformConfigDependencyQueryService dependencies;
    private final AuditLogService audit;
    private final Validator validator;

    /**
     * 单独打开或关闭测试协议平台目录；新场景仍关闭，规则与账号资格仍需独立校验。
     *
     * @param actor 具有规则激活职责的后台操作者
     * @param form 平台原 CAS、目标状态和原因
     * @return 更新后的权威目录快照
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO controlPlatform(CurrentUserIdentity actor, PlatformTestCatalogControlForm form) {
        requireActor(actor, form);
        requireTestPlatform(form.platformKey());
        var row = platforms.lockByPlatformKey(form.platformKey());
        if (row == null || !Objects.equals(row.getVersion(), form.expectedVersion())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        String before = row.getStatus();
        if (form.enabled()
                ? !SocialPlatformStatusEnum.DISABLED.getValue().equals(before)
                    || Boolean.TRUE.equals(row.getAllowAddAccount())
                    || Boolean.TRUE.equals(row.getAllowPrepare())
                    || Boolean.TRUE.equals(row.getAllowSubmit())
                : !SocialPlatformStatusEnum.ACTIVE.getValue().equals(before)) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        String next = form.enabled() ? SocialPlatformStatusEnum.ACTIVE.getValue()
                : SocialPlatformStatusEnum.DISABLED.getValue();
        row.setStatus(next);
        row.setAllowAddAccount(form.enabled());
        row.setAllowPrepare(form.enabled());
        row.setAllowSubmit(form.enabled());
        row.setUpdateUserId(actor.userId());
        if (platforms.updateById(row) != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(actor.userId(), "social_platform", row.getId(),
                "socialPlatform.test.control", before, next, "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("platformKey", row.getPlatformKey())
                        .put("expectedVersion", form.expectedVersion()).put("enabled", form.enabled())
                        .put("reason", form.reason().strip()));
        return catalog.platform(form.platformKey());
    }

    /**
     * 当前生效规则经本实例依赖复核后开放测试场景；关闭仍使用紧急停用动作。
     *
     * @param actor 具有规则激活职责的后台操作者
     * @param form 原场景和规则摘要 CAS
     * @return 更新后的权威场景快照
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformSceneRefDTO openScene(CurrentUserIdentity actor, PlatformTestSceneOpenForm form) {
        requireActor(actor, form);
        var observed = catalog.scene(form.sceneKey());
        requireTestPlatform(observed.platformKey());
        var platform = platforms.lockByPlatformKey(observed.platformKey());
        var row = scenes.lockBySceneKey(form.sceneKey());
        if (row == null || !Objects.equals(row.getPlatformKey(), observed.platformKey())
                || !Objects.equals(row.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(row.getCurrentRuleBundleId(), form.expectedRuleBundleId())
                || row.getCanaryRuleBundleId() != null
                || !Boolean.TRUE.equals(row.getDisabled()) || Boolean.TRUE.equals(row.getEmergencyDisabled())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (platform == null || !SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.getStatus())
                || !Boolean.TRUE.equals(platform.getAllowPrepare())
                || !Boolean.TRUE.equals(platform.getAllowSubmit())) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "请先开放测试平台目录");
        }
        var rule = rules.rule(form.expectedRuleBundleId());
        if (!Objects.equals(rule.sceneKey(), row.getSceneKey())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !PlatformRuleStatusEnum.ACTIVE.getValue().equals(rule.status())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var dependency = dependencies.inspect(catalog.scene(row.getSceneKey()), rule.ruleBundleId(), rule.spec());
        if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "当前实例不具备该测试场景的完整依赖");
        }
        row.setDisabled(false);
        row.setUpdateUserId(actor.userId());
        if (scenes.updateById(row) != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(actor.userId(), "platform_scene", row.getId(),
                "socialPlatform.test.scene.open", "disabled", "enabled", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", row.getSceneKey()).put("platformKey", row.getPlatformKey())
                        .put("ruleBundleId", rule.ruleBundleId()).put("ruleHash", rule.ruleHash())
                        .put("expectedVersion", form.expectedSceneVersion())
                        .put("reason", form.reason().strip()));
        return catalog.scene(row.getSceneKey());
    }

    private void requireActor(CurrentUserIdentity actor, Object form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
        if (form == null || !validator.validate(form).isEmpty()) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private void requireTestPlatform(String key) {
        if (key == null || !key.startsWith(TEST_PREFIX)
                || !environment.acceptsProfiles(Profiles.of("test & !prod"))) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "该目录操作仅供测试环境模拟协议使用");
        }
    }
}
