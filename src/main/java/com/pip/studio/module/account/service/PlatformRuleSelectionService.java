package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** 普通创作和投递共用的规则选择边界；受控草稿资格不经过此入口。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleSelectionService {
    private final PlatformRuleService rules;
    private final PlatformRuleCanaryService canaries;

    /** 账号实际命中的版本及来源，不能只靠规则状态推断灰度资格。 */
    public record Selection(PlatformSceneRuleRefDTO rule, boolean canary) {}

    /**
     * 读取场景明确指向的规则并核对归属；未设置指针返回空，不猜测最新版本。
     *
     * @param scene 当前数据库场景快照
     * @return 已校验的规则，或无生效指针时为空
     */
    public PlatformSceneRuleRefDTO configured(PlatformSceneRefDTO scene) {
        if (scene == null || scene.sceneKey() == null) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID);
        }
        if (scene.currentRuleBundleId() == null) {
            return null;
        }
        var rule = rules.rule(scene.currentRuleBundleId());
        if (!Objects.equals(scene.sceneKey(), rule.sceneKey())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "场景规则指针归属不一致");
        }
        return rule;
    }

    /**
     * 普通路径只接受当前指针的 active 规则；validated 和 canary 不自动扩大受众。
     *
     * @param scene 当前数据库场景快照
     * @return 可用于冻结新作品或新发布包的规则
     */
    public PlatformSceneRuleRefDTO requireActive(PlatformSceneRefDTO scene) {
        var rule = configured(scene);
        if (!isActive(scene, rule)) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        return rule;
    }

    /**
     * 按稳定 Workspace + 明确账号选择规则，受众失效时拒绝而不回退旧生效指针。
     *
     * @param scene 当前场景数据库快照
     * @param context 当前空间和操作者
     * @param accountId 本次实际目标账号
     * @return 当前可见规则；非灰度受众仍按普通生效指针读取
     */
    public Selection forTarget(PlatformSceneRefDTO scene, WorkspaceRequestContext context, Long accountId) {
        if (context == null || context.getWorkspaceId() == null || accountId == null) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID);
        }
        var canary = canaries.forTarget(scene, context, accountId);
        return canary != null ? new Selection(canary, true) : new Selection(configured(scene), false);
    }

    /**
     * 创建计划和冻结作品时必须选到可用规则，不为非受众打开 canary。
     *
     * @param scene 当前场景
     * @param context 目标空间
     * @param accountId 目标账号
     * @return 可用选择
     */
    public Selection requireForTarget(PlatformSceneRefDTO scene, WorkspaceRequestContext context, Long accountId) {
        var selection = forTarget(scene, context, accountId);
        if (selection.rule() == null || !selection.canary() && !isActive(scene, selection.rule())) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        return selection;
    }

    /**
     * 确认与 Worker 对照原冻结包，不让账号离开受众后继续投递旧包。
     *
     * @param scene 当前场景
     * @param context 目标空间
     * @param accountId 冻结目标账号
     * @param ruleId 冻结规则 ID
     * @param ruleHash 冻结摘要
     * @return 规则选择仍匹配且有效
     */
    public boolean matchesFrozenForTarget(PlatformSceneRefDTO scene, WorkspaceRequestContext context,
            Long accountId, Long ruleId, String ruleHash) {
        var selected = forTarget(scene, context, accountId);
        return selected.rule() != null
                && (selected.canary() || isActive(scene, selected.rule()))
                && Objects.equals(selected.rule().ruleBundleId(), ruleId)
                && Objects.equals(selected.rule().ruleHash(), ruleHash);
    }

    /**
     * 检查已读取的规则是否仍对应当前场景快照的普通生效指针。
     *
     * @param scene 当前场景快照
     * @param rule 已校验的规则，可为空
     * @return 仅 active 且指针一致时为 true
     */
    public boolean isActive(PlatformSceneRefDTO scene, PlatformSceneRuleRefDTO rule) {
        return scene != null && rule != null
                && Objects.equals(scene.sceneKey(), rule.sceneKey())
                && Objects.equals(scene.currentRuleBundleId(), rule.ruleBundleId())
                && PlatformRuleStatusEnum.ACTIVE.getValue().equals(rule.status());
    }

    /**
     * 将原包冻结的规则与当前普通路径资格比较，不在确认或 Worker 阶段换版。
     *
     * @param scene 当前数据库场景快照
     * @param ruleId 冻结的规则 ID
     * @param ruleHash 冻结的规则摘要
     * @return 原包仍选择同一 active 规则时为 true
     */
    public boolean matchesActiveFrozen(PlatformSceneRefDTO scene, Long ruleId, String ruleHash) {
        if (scene == null || !Objects.equals(scene.currentRuleBundleId(), ruleId)) {
            return false;
        }
        var rule = configured(scene);
        return isActive(scene, rule) && Objects.equals(rule.ruleHash(), ruleHash);
    }
}
