package com.pip.studio.module.publish.model.dto;

import lombok.Data;

/** 场景未移出目标的只读聚合，不包含租户内容、账号标识或回执。 */
@Data
public class PublishRuleImpactCountsDTO {
    private long targetCount;
    private long unconfirmedTargetCount;
    private long missingCurrentPackageCount;
    private long currentPackageCount;
    private long selectedRulePackageCount;
    private long otherRulePackageCount;
    private long reservedClaimCount;
    private long unknownClaimCount;
    private long runningAttemptCount;
}
