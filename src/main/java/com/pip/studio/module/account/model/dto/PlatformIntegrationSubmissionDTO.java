package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 待独立核验的联调材料索引，不表示供应商事实、规则通过或生产资格。 */
public record PlatformIntegrationSubmissionDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long ruleVersion, Long sceneVersion, Long observationRunId,
        String observationType, Long attemptId, Long platformAccountId, Long testGrantId,
        String adapterKey, Integer adapterVersion, String sourceKind, String reportedOutcome,
        String artifactSha256, String artifactReference, String applicationHash,
        String deviceScope, LocalDateTime observedAtUtc, String scopeNote,
        Long submitterUserId, LocalDateTime createTime
) {}
