package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.model.dto.PublishRuleImpactDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 按场景和明确规则版本聚合发布事实，不跨模块读取持久化对象。 */
@Service
@RequiredArgsConstructor
public class PublishRuleImpactQueryService {
    private final AdminPermissionService permissions;
    private final SocialPlatformCatalogService scenes;
    private final PlatformRuleService rules;
    private final TbPublishPlanTargetMapper targets;

    /**
     * 读取当前非移出目标的脱敏影响快照；不修改状态，也不证明可审批、灰度或上线。
     *
     * @param actor 当前具有全局平台读取职责的管理员
     * @param sceneKey 明确场景键
     * @param ruleBundleId 已查看的候选规则 ID
     * @param expectedSceneVersion 已查看的场景 CAS
     * @param expectedRuleVersion 已查看的规则 CAS
     * @param expectedRuleHash 已查看的规则摘要
     * @return 本次数据库快照的目标和包数量，不能作为下一次写动作的锁或资格凭证
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishRuleImpactDTO impact(CurrentUserIdentity actor, String sceneKey, Long ruleBundleId,
            Long expectedSceneVersion, Long expectedRuleVersion, String expectedRuleHash) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (sceneKey == null || sceneKey.isBlank() || ruleBundleId == null || ruleBundleId <= 0
                || expectedSceneVersion == null || expectedRuleVersion == null
                || expectedRuleHash == null || !expectedRuleHash.matches("[a-f0-9]{64}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var scene = scenes.scene(sceneKey);
        var rule = rules.rule(ruleBundleId);
        if (!Objects.equals(scene.version(), expectedSceneVersion)
                || !Objects.equals(rule.sceneKey(), sceneKey)
                || !Objects.equals(rule.version(), expectedRuleVersion)
                || !Objects.equals(rule.ruleHash(), expectedRuleHash)) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var counts = targets.countRuleImpact(sceneKey, ruleBundleId);
        if (counts == null) {
            throw new BusinessException(Code.DB_EXCEPTION);
        }
        return new PublishRuleImpactDTO(sceneKey, scene.version(), rule.ruleBundleId(), rule.version(),
                rule.ruleHash(), counts.getTargetCount(), counts.getUnconfirmedTargetCount(),
                counts.getMissingCurrentPackageCount(), counts.getCurrentPackageCount(),
                counts.getSelectedRulePackageCount(), counts.getOtherRulePackageCount(),
                counts.getReservedClaimCount(), counts.getUnknownClaimCount(), counts.getRunningAttemptCount());
    }
}
