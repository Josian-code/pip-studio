package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleCanaryDTO;

import java.time.LocalDateTime;

/** 管理端脱敏灰度批准信息，所有 ID 均使用十进制字符串避免 JS 精度丢失。 */
public record PlatformRuleCanaryVO(
        String id, String sceneKey, String workspaceId, String platformAccountId,
        String ruleBundleId, String ruleHash, String verificationId, String testGrantId, String applicationHash,
        int identityVersion, int authVersion, String credentialVersion,
        int adapterVersion, LocalDateTime validUntilUtc,
        String sceneVersion, String status, String requestId, String reason, String approverUserId
) {
    /** 转换只读灰度摘要。 */
    public static PlatformRuleCanaryVO from(PlatformRuleCanaryDTO ref) {
        return new PlatformRuleCanaryVO(String.valueOf(ref.id()), ref.sceneKey(), String.valueOf(ref.workspaceId()),
                String.valueOf(ref.platformAccountId()), String.valueOf(ref.ruleBundleId()), ref.ruleHash(),
                String.valueOf(ref.verificationId()), String.valueOf(ref.testGrantId()), ref.applicationHash(),
                ref.identityVersion(), ref.authVersion(),
                String.valueOf(ref.credentialVersion()), ref.adapterVersion(), ref.validUntilUtc(),
                String.valueOf(ref.sceneVersion()), ref.status(),
                ref.requestId(), ref.reason(), String.valueOf(ref.approverUserId()));
    }
}
