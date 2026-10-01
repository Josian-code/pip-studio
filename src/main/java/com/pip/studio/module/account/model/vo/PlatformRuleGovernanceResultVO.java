package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleGovernanceResultDTO;

/** 规则治理动作结果，ID 与 CAS 以字符串交付前端。 */
public record PlatformRuleGovernanceResultVO(
        String action,
        PlatformRuleTransitionVO transition,
        PlatformSceneVO scene
) {
    /** 转换治理结果，不推断外部平台状态。 */
    public static PlatformRuleGovernanceResultVO from(PlatformRuleGovernanceResultDTO value) {
        return new PlatformRuleGovernanceResultVO(value.action(),
                PlatformRuleTransitionVO.from(value.transition()),
                PlatformSceneVO.from(value.scene()));
    }
}
