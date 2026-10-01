package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import java.time.LocalDateTime;

/** 追加式草稿投递观察，passed 恒为 false；不含平台原始回执。 */
public record PlatformDeliveryObservationDTO(
        Long id, String requestId, String sceneKey, Long ruleBundleId, String ruleHash,
        Long ruleVersion, Long sceneVersion, String adapterKey,
        PublishDeliveryEvidenceDTO evidence, LocalDateTime createTime
) {}
