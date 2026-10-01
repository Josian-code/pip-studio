package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishRuleImpactDTO;

/** 脱敏只读计数，所有数据库 bigint 均以十进制字符串交付。 */
public record PublishRuleImpactVO(
        String sceneKey, String sceneVersion, String ruleBundleId, String ruleVersion, String ruleHash,
        String targetCount, String unconfirmedTargetCount, String missingCurrentPackageCount,
        String currentPackageCount, String selectedRulePackageCount, String otherRulePackageCount,
        String reservedClaimCount, String unknownClaimCount, String runningAttemptCount
) {
    public static PublishRuleImpactVO from(PublishRuleImpactDTO value) {
        return new PublishRuleImpactVO(value.sceneKey(), String.valueOf(value.sceneVersion()),
                String.valueOf(value.ruleBundleId()), String.valueOf(value.ruleVersion()), value.ruleHash(),
                String.valueOf(value.targetCount()), String.valueOf(value.unconfirmedTargetCount()),
                String.valueOf(value.missingCurrentPackageCount()), String.valueOf(value.currentPackageCount()),
                String.valueOf(value.selectedRulePackageCount()), String.valueOf(value.otherRulePackageCount()),
                String.valueOf(value.reservedClaimCount()), String.valueOf(value.unknownClaimCount()),
                String.valueOf(value.runningAttemptCount()));
    }
}
