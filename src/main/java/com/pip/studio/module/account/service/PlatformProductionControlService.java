package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.form.PlatformProductionControlForm;
import com.pip.studio.module.account.model.form.PlatformProductionSceneOpenForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.publish.model.dto.PlatformDisableImpactDTO;
import com.pip.studio.module.publish.service.PlatformDisableImpactQueryService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE;

/** 正式平台目录及场景开放 Owner；批准、规则激活与目录开放是三个独立事实。 */
@Service
@RequiredArgsConstructor
public class PlatformProductionControlService {
    /** 纯数据库治理事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    private final AdminPermissionService permissions;
    private final TbSocialPlatformMapper platforms;
    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper rules;
    private final PlatformProductionApprovalService approvals;
    private final PlatformConfigDependencyQueryService dependencies;
    private final PlatformRuleService ruleService;
    private final SocialPlatformCatalogService catalog;
    private final AuditLogService audit;
    private final Validator validator;
    private final PlatformDisableImpactQueryService disableImpactQuery;

    /** 按原平台 CAS 开关正式目录；开放要求同平台至少一个已批准的当前规则，场景仍各自关闭。 */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO controlPlatform(CurrentUserIdentity actor, PlatformProductionControlForm form) {
        requireActor(actor, form);
        var platform = platforms.lockByPlatformKey(form.platformKey());
        boolean active = platform != null && SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.getStatus());
        // 已能建档的平台可在原目录版本上开放投递，无需先停用全部账号入口。
        boolean openDelivery = active && form.enabled()
                && (!Boolean.TRUE.equals(platform.getAllowPrepare()) || !Boolean.TRUE.equals(platform.getAllowSubmit()));
        if (platform == null || form.platformKey().startsWith("test_")
                || !Objects.equals(platform.getVersion(), form.expectedVersion())
                || (form.enabled() ? !openDelivery && !SocialPlatformStatusEnum.DISABLED.getValue().equals(platform.getStatus())
                    : !active)) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (form.enabled()) {
            var scene = scenes.lockBySceneKey(form.sceneKey());
            if (scene == null || !Objects.equals(scene.getPlatformKey(), form.platformKey())
                    || scene.getCurrentRuleBundleId() == null || scene.getCanaryRuleBundleId() != null) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            var rule = rules.lockForGovernance(scene.getCurrentRuleBundleId());
            if (rule == null || !Objects.equals(rule.getSceneKey(), scene.getSceneKey())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "当前规则与平台场景不一致");
            }
            var dependency = dependencies.inspect(catalog.scene(scene.getSceneKey()), rule.getId(),
                    ruleService.rule(rule.getId()).spec());
            if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID,
                        "当前平台场景仍有未实现或未就绪的适配依赖");
            }
            approvals.requireOpening(actor, form.productionApprovalId(), scene, rule);
        }
        String before = platform.getStatus();
        PlatformDisableImpactDTO impact = form.enabled() ? null : disableImpactQuery.query(form.platformKey());
        platform.setStatus(form.enabled() ? SocialPlatformStatusEnum.ACTIVE.getValue()
                : SocialPlatformStatusEnum.DISABLED.getValue());
        if (!openDelivery) platform.setAllowAddAccount(form.enabled());
        platform.setAllowPrepare(form.enabled());
        platform.setAllowSubmit(form.enabled());
        if (impact != null) {
            platform.setDisabledImpactJson(disableImpactJson(impact));
        } else if (form.enabled()) {
            platform.setDisabledImpactJson(null);
        }
        platform.setUpdateUserId(actor.userId());
        if (platforms.updateById(platform) != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(actor.userId(), "social_platform", platform.getId(),
                openDelivery ? "socialPlatform.production.openDelivery" : "socialPlatform.production.control",
                before, platform.getStatus(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("platformKey", platform.getPlatformKey()).put("expectedVersion", form.expectedVersion())
                        .put("allowPrepare", platform.getAllowPrepare()).put("allowSubmit", platform.getAllowSubmit())
                        .put("sceneKey", form.sceneKey()).put("productionApprovalId", form.productionApprovalId())
                        .put("enabled", form.enabled()).put("reason", form.reason().strip()));
        return catalog.platform(form.platformKey());
    }

    private String disableImpactJson(PlatformDisableImpactDTO impact) {
        return JsonPayloads.objectNode()
                .put("recordedAccountCount", impact.recordedAccountCount())
                .put("activeConnectionCount", impact.activeConnectionCount())
                .put("pendingPackageCount", impact.pendingPackageCount())
                .put("pendingExecutionCount", impact.pendingExecutionCount())
                .put("runningAttemptCount", impact.runningAttemptCount())
                .put("unknownAttemptCount", impact.unknownAttemptCount())
                .put("capturedAt", java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).toString())
                .toString();
    }

    /** 按场景/规则 CAS 开放已正式激活且依赖兼容的场景；紧急停用仍走原专用动作。 */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformSceneRefDTO openScene(CurrentUserIdentity actor, PlatformProductionSceneOpenForm form) {
        requireActor(actor, form);
        var observed = catalog.scene(form.sceneKey());
        var platform = platforms.lockByPlatformKey(observed.platformKey());
        var scene = scenes.lockBySceneKey(form.sceneKey());
        if (scene == null || scene.getPlatformKey().startsWith("test_")
                || !Objects.equals(scene.getPlatformKey(), observed.platformKey())
                || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(scene.getCurrentRuleBundleId(), form.expectedRuleBundleId())
                || scene.getCanaryRuleBundleId() != null || !Boolean.TRUE.equals(scene.getDisabled())
                || Boolean.TRUE.equals(scene.getEmergencyDisabled())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (platform == null || !SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.getStatus())
                || !Boolean.TRUE.equals(platform.getAllowPrepare()) || !Boolean.TRUE.equals(platform.getAllowSubmit())) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "请先开放正式平台目录");
        }
        var rule = rules.lockForGovernance(form.expectedRuleBundleId());
        if (rule == null || !Objects.equals(rule.getRuleHash(), form.expectedRuleHash())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var dependency = dependencies.inspect(catalog.scene(scene.getSceneKey()), rule.getId(),
                ruleService.rule(rule.getId()).spec());
        if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID,
                    "当前场景仍有未实现或未就绪的适配依赖");
        }
        approvals.requireOpening(actor, form.productionApprovalId(), scene, rule);
        scene.setDisabled(false);
        scene.setUpdateUserId(actor.userId());
        if (scenes.updateById(scene) != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(actor.userId(), "platform_scene", scene.getId(),
                "socialPlatform.production.scene.open", "disabled", "enabled", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", scene.getSceneKey()).put("ruleBundleId", rule.getId())
                        .put("ruleHash", rule.getRuleHash()).put("expectedVersion", form.expectedSceneVersion())
                        .put("productionApprovalId", form.productionApprovalId()).put("reason", form.reason().strip()));
        return catalog.scene(scene.getSceneKey());
    }

    private void requireActor(CurrentUserIdentity actor, Object form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
        if (form == null || !validator.validate(form).isEmpty()) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }
}
