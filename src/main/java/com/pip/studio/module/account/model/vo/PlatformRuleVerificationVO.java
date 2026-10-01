package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleVerificationDTO;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Collectors;

/** 只提供脱敏验证范围与引用；状态有效不代表场景已开放。 */
public record PlatformRuleVerificationVO(
        String id, String requestId, String workspaceId, String sceneKey,
        String ruleBundleId, String ruleHash, String sourceRuleVersion,
        String sceneVersion, String transitionId, String reviewId, String officialEvidenceId,
        Map<String, String> assessmentIds, String platformAccountId, String applicationHash,
        String adapterKey, Integer adapterVersion, String providerStatusReceiptId, LocalDateTime verifiedAtUtc,
        LocalDateTime validUntilUtc, String scopeNote, String reason,
        String verifierUserId, LocalDateTime createTime
) {
    /** Long ID 以字符串输出，避免浏览器精度丢失。 */
    public static PlatformRuleVerificationVO from(PlatformRuleVerificationDTO value) {
        return new PlatformRuleVerificationVO(String.valueOf(value.id()), value.requestId(),
                String.valueOf(value.workspaceId()), value.sceneKey(), String.valueOf(value.ruleBundleId()),
                value.ruleHash(), String.valueOf(value.sourceRuleVersion()), String.valueOf(value.sceneVersion()),
                String.valueOf(value.transitionId()), String.valueOf(value.reviewId()),
                String.valueOf(value.officialEvidenceId()), value.assessmentIds().entrySet().stream()
                        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                                item -> String.valueOf(item.getValue()))),
                String.valueOf(value.platformAccountId()), value.applicationHash(), value.adapterKey(),
                value.adapterVersion(), value.providerStatusReceiptId() == null ? null
                        : String.valueOf(value.providerStatusReceiptId()),
                value.verifiedAtUtc(), value.validUntilUtc(),
                value.scopeNote(), value.reason(),
                String.valueOf(value.verifierUserId()), value.createTime());
    }
}
