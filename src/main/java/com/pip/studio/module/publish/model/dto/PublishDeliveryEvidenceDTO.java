package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;

/** 已有平台草稿回执的只读核对结果；可含受控资格的副作用前检查时间，不代表联调通过。 */
public record PublishDeliveryEvidenceDTO(
        Long workspaceId, Long operatorUserId, Long platformAccountId,
        String platformKey, String sceneKey, Long ruleBundleId, String ruleHash,
        Long packageVersionId, String payloadHash, Long commandId, Long jobId,
        Long attemptId, Long claimId, Long claimVersion, Long receiptId,
        String adapterKey, Integer adapterVersion, String deliveryAction, String receiptType,
        Long testGrantId, LocalDateTime testGrantEffectCheckedAtUtc, LocalDateTime receivedTime,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        LocalDateTime handoffCheckedAtUtc
) {
    /** 交接记录的是本地报告前的资格核验时间，不冒充平台副作用。 */
    public LocalDateTime grantCheckedAtUtc() {
        return "handoff".equals(deliveryAction) ? handoffCheckedAtUtc : testGrantEffectCheckedAtUtc;
    }
}
