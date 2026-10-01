package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformIntegrationAssessmentDTO;
import java.time.LocalDateTime;

/** 独立核对意见展示；长整数 ID 以字符串传给前端。 */
public record PlatformIntegrationAssessmentVO(
        String id, String requestId, String workspaceId, String sceneKey, String ruleBundleId,
        String ruleHash, String ruleVersion, String sceneVersion, String submissionId,
        String observationRunId, String attemptId, String artifactId, String artifactSha256,
        String scope, String decision, String reason, String reviewerUserId, LocalDateTime createTime
) {
    public static PlatformIntegrationAssessmentVO from(PlatformIntegrationAssessmentDTO value) {
        return new PlatformIntegrationAssessmentVO(
                String.valueOf(value.id()), value.requestId(), String.valueOf(value.workspaceId()),
                value.sceneKey(), String.valueOf(value.ruleBundleId()), value.ruleHash(),
                String.valueOf(value.ruleVersion()), String.valueOf(value.sceneVersion()),
                String.valueOf(value.submissionId()), String.valueOf(value.observationRunId()),
                String.valueOf(value.attemptId()), String.valueOf(value.artifactId()),
                value.artifactSha256(), value.scope(), value.decision(), value.reason(),
                String.valueOf(value.reviewerUserId()), value.createTime());
    }
}
