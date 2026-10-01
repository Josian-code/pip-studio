package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 指定账号的灰度批准摘要；不含账号秘密或租户内容。 */
public record PlatformRuleCanaryDTO(
        Long id, String sceneKey, Long workspaceId, Long platformAccountId,
        Long ruleBundleId, String ruleHash, Long verificationId, Long testGrantId, String applicationHash,
        int identityVersion, int authVersion, long credentialVersion,
        int adapterVersion, LocalDateTime validUntilUtc,
        long sceneVersion, String status, String requestId, String reason, Long approverUserId
) {}
