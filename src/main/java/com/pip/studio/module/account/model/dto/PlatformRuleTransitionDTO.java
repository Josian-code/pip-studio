package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 审核中转移事实；不承载规则批准或发布授权。 */
public record PlatformRuleTransitionDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long sceneVersion, Long ruleVersionBefore, Long ruleVersionAfter,
        String beforeStatus, String afterStatus, Long reviewId, Long operatorUserId,
        LocalDateTime createTime, Long productionApprovalId
) {}
