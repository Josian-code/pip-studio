package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishManualEvidenceSourceEnum;
import com.pip.studio.common.enums.PublishManualOutcomeEnum;

/** Command 中冻结的人工核对目标和证据摘要，不包含正文、凭据或平台原始响应。 */
public record PublishManualReconciliationSnapshotDTO(Long planId, Long targetId, Long publishAttemptId,
        Long claimId, Long claimVersion, Long platformAccountId, String platformKey,
        PublishManualOutcomeEnum outcome, PublishManualEvidenceSourceEnum evidenceSource,
        String evidenceReference, String note) {
}
