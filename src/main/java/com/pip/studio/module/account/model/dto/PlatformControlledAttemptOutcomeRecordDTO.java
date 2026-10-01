package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.publish.model.dto.PublishControlledAttemptOutcomeDTO;
import java.time.LocalDateTime;

/** 受控异常 Attempt 的追加式内部观察，不构成真实平台最终结论。 */
public record PlatformControlledAttemptOutcomeRecordDTO(
        Long id, String requestId, Long workspaceId, String sceneKey, Long ruleBundleId,
        String ruleHash, Long ruleVersion, Long sceneVersion,
        PublishControlledAttemptOutcomeDTO outcome, LocalDateTime createTime
) {}
