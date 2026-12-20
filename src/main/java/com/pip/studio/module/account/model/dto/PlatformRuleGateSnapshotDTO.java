package com.pip.studio.module.account.model.dto;

import java.util.List;

/** 规则治理的只读事实汇总，不是正式验证、批准或生效许可。 */
public record PlatformRuleGateSnapshotDTO(
        Long workspaceId, String sceneKey, Long ruleBundleId, Long sceneVersion,
        Long ruleVersion, String ruleHash, String ruleStatus, Long currentRuleBundleId,
        boolean sceneDisabled, boolean emergencyDisabled, Long latestReviewId,
        String latestDecision, boolean reviewCurrent, boolean officialReferenceLinked,
        boolean offlineRunLinked, boolean controlledDraftReceiptLinked,
        boolean controlledSubmissionReceiptLinked, boolean controlledHandoffReceiptLinked,
        boolean localAdapterDeclared, Integer localAdapterVersion,
        List<String> localMissingCapabilities, List<String> unverifiedScopes,
        List<PlatformIntegrationOpinionCountDTO> materialOpinionCounts
) {}
