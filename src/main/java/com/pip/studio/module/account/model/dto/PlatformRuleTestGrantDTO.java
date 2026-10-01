package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 不含外部账号身份明文、租户凭据或完整 scope 的联调资格摘要。 */
public record PlatformRuleTestGrantDTO(
        Long id, Long workspaceId, Long platformAccountId, Long operatorUserId,
        String platformKey, String sceneKey, Long sceneVersion, Long ruleBundleId,
        Long ruleVersion, String ruleHash, String adapterKey, String deliveryAction,
        Integer identityVersion, Integer authVersion, Long credentialVersion, String connectionStrategyKey,
        LocalDateTime authExpiresAt, LocalDateTime validUntil, String status,
        String requestId, Long createUserId, Long version, LocalDateTime createTime,
        PlatformProtocolBindingSnapshotDTO protocolBinding
) {
    public PlatformRuleTestGrantDTO(Long id, Long workspaceId, Long platformAccountId, Long operatorUserId,
            String platformKey, String sceneKey, Long sceneVersion, Long ruleBundleId, Long ruleVersion,
            String ruleHash, String adapterKey, String deliveryAction, Integer identityVersion, Integer authVersion,
            Long credentialVersion, String connectionStrategyKey, LocalDateTime authExpiresAt,
            LocalDateTime validUntil, String status, String requestId, Long createUserId, Long version, LocalDateTime createTime) {
        this(id, workspaceId, platformAccountId, operatorUserId, platformKey, sceneKey, sceneVersion, ruleBundleId,
                ruleVersion, ruleHash, adapterKey, deliveryAction, identityVersion, authVersion, credentialVersion,
                connectionStrategyKey, authExpiresAt, validUntil, status, requestId, createUserId, version, createTime, null);
    }
}
