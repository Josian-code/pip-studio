package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import java.time.LocalDateTime;

/** 受控草稿回执关联记录；passed 固定为 false，待独立评审真实联调范围。 */
public record PlatformControlledDraftReceiptDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long ruleVersion, Long sceneVersion, Long testGrantId,
        PublishDeliveryEvidenceDTO evidence, LocalDateTime createTime
) {}
