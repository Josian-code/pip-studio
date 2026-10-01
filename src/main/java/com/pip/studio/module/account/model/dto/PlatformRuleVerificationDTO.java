package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;
import java.util.Map;

/** 有有效期和原材料引用的人工验证记录；不等于可灰度或可发布。 */
public record PlatformRuleVerificationDTO(
        Long id, String requestId, Long workspaceId, String sceneKey,
        Long ruleBundleId, String ruleHash, Long sourceRuleVersion,
        Long sceneVersion, Long transitionId, Long reviewId, Long officialEvidenceId,
        Map<String, Long> assessmentIds, Long platformAccountId, String applicationHash,
        String adapterKey, Integer adapterVersion, Long providerStatusReceiptId, LocalDateTime verifiedAtUtc,
        LocalDateTime validUntilUtc, String scopeNote, String reason,
        Long verifierUserId, LocalDateTime createTime
) {}
