package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleReviewDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleReviewAssessmentDTO;
import java.time.LocalDateTime;
import java.util.List;

/** 仅展示评审人的建议和依据引用，不展示为生效资格。 */
public record PlatformRuleReviewVO(
        String id, String requestId, String workspaceId, String sceneKey, String ruleBundleId,
        String ruleHash, String ruleVersion, String sceneVersion, String decision,
        String offlineRunId, String controlledReceiptRunId, List<String> evidenceIds,
        PlatformRuleReviewAssessmentDTO assessment, String reason, String reviewerUserId,
        LocalDateTime createTime
) {
    public static PlatformRuleReviewVO from(PlatformRuleReviewDTO value) {
        return new PlatformRuleReviewVO(String.valueOf(value.id()), value.requestId(),
                String.valueOf(value.workspaceId()), value.sceneKey(), String.valueOf(value.ruleBundleId()),
                value.ruleHash(), String.valueOf(value.ruleVersion()), String.valueOf(value.sceneVersion()),
                value.decision(), value.offlineRunId() == null ? null : String.valueOf(value.offlineRunId()),
                value.controlledReceiptRunId() == null ? null : String.valueOf(value.controlledReceiptRunId()),
                value.evidenceIds().stream().map(String::valueOf).toList(), value.assessment(),
                value.reason(), String.valueOf(value.reviewerUserId()), value.createTime());
    }
}
