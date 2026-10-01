package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 评审快照，不是平台验证通过证明。 */
public record PlatformRuleReviewDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long ruleVersion, Long sceneVersion, String decision,
        Long offlineRunId, Long controlledReceiptRunId, List<Long> evidenceIds,
        PlatformRuleReviewAssessmentDTO assessment, String reason, Long reviewerUserId,
        LocalDateTime createTime
) {}
