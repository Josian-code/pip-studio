package com.pip.studio.module.publish.model.dto;

/** 规则变更前的计数快照；各阶段计数有交集，不能据此批准或执行变更。 */
public record PublishRuleImpactDTO(
        String sceneKey, Long sceneVersion, Long ruleBundleId, Long ruleVersion, String ruleHash,
        long targetCount, long unconfirmedTargetCount, long missingCurrentPackageCount,
        long currentPackageCount, long selectedRulePackageCount, long otherRulePackageCount,
        long reservedClaimCount, long unknownClaimCount, long runningAttemptCount
) {}
