package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishRecoveryDispositionEnum;

/** 发布恢复的最小决策，不向 execution 返回发布实体、正文或凭据。 */
public record PublishRecoveryDecisionDTO(
        Long planId, Long attemptId, PublishRecoveryDispositionEnum disposition) {
}
