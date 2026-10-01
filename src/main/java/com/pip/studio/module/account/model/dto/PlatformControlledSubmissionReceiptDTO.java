package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import java.time.LocalDateTime;

/** 受控投稿受理关联；passed 固定 false，不表示审核通过。 */
public record PlatformControlledSubmissionReceiptDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long ruleVersion, Long sceneVersion, Long testGrantId,
        PublishDeliveryEvidenceDTO evidence, LocalDateTime createTime
) {}
