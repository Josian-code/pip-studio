package com.pip.studio.module.account.model.dto;

/** 规则生效或回滚后的可恢复结果；不代表第三方平台已公开内容。 */
public record PlatformRuleGovernanceResultDTO(
        String action,
        PlatformRuleTransitionDTO transition,
        PlatformSceneRefDTO scene
) {}
