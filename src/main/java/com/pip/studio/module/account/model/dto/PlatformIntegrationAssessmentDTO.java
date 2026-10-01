package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 脱敏的材料核对意见，不是平台规则批准或场景验证通过。 */
public record PlatformIntegrationAssessmentDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long ruleVersion, Long sceneVersion, Long submissionId,
        Long observationRunId, Long attemptId, Long artifactId, String artifactSha256,
        String scope, String decision, String reason, Long reviewerUserId, LocalDateTime createTime
) {}
