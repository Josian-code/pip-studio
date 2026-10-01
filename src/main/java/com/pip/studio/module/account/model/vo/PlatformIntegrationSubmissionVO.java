package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformIntegrationSubmissionDTO;
import java.time.LocalDateTime;

/** 管理员可见的脱敏材料索引；所有 ID 以字符串传输避免前端精度丢失。 */
public record PlatformIntegrationSubmissionVO(
        String id, String requestId, String workspaceId, String sceneKey, String ruleBundleId,
        String ruleHash, String ruleVersion, String sceneVersion, String observationRunId,
        String observationType, String attemptId, String platformAccountId, String testGrantId,
        String adapterKey, Integer adapterVersion, String sourceKind, String reportedOutcome,
        String artifactSha256, String artifactReference, String applicationHash,
        String deviceScope, LocalDateTime observedAtUtc, String scopeNote,
        String submitterUserId, LocalDateTime createTime
) {
    public static PlatformIntegrationSubmissionVO from(PlatformIntegrationSubmissionDTO row) {
        return new PlatformIntegrationSubmissionVO(
                String.valueOf(row.id()), row.requestId(), String.valueOf(row.workspaceId()),
                row.sceneKey(), String.valueOf(row.ruleBundleId()), row.ruleHash(),
                String.valueOf(row.ruleVersion()), String.valueOf(row.sceneVersion()),
                String.valueOf(row.observationRunId()), row.observationType(),
                String.valueOf(row.attemptId()), String.valueOf(row.platformAccountId()),
                String.valueOf(row.testGrantId()), row.adapterKey(), row.adapterVersion(),
                row.sourceKind(), row.reportedOutcome(), row.artifactSha256(),
                row.artifactReference(), row.applicationHash(), row.deviceScope(),
                row.observedAtUtc(), row.scopeNote(), String.valueOf(row.submitterUserId()), row.createTime());
    }
}
