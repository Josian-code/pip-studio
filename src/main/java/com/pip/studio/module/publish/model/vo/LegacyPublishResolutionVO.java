package com.pip.studio.module.publish.model.vo;

/** 人工结论与原始状态分别展示；全部 ID 无损传输。 */
public record LegacyPublishResolutionVO(String resolutionId, int revisionNo, String commandId,
        String outcome, String evidenceSource, String evidenceReference, String note,
        String sourceHash, boolean providerVerified, LegacyPublishClaimVO distributionClaim) { }
