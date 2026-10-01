package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 人工扩大开放范围的批准快照；不是供应商或整个集群自动认证。 */
public record PlatformProductionApprovalDTO(
        Long id, Long workspaceId, String sceneKey, Long ruleBundleId, String ruleHash,
        Long ruleVersion, Long sceneVersion, Long verificationId, Integer adapterVersion,
        Long artifactId, String artifactHash, Long artifactUploaderId,
        String accountCoverageNote, String workerDeploymentNote, LocalDateTime validUntilUtc,
        String requestId, String reason, Long approverUserId, LocalDateTime createTime
) {}
