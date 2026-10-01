package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformProductionApprovalDTO;

import java.time.LocalDateTime;

/** 正式批准脱敏快照；所有长整数 ID 和 CAS 均以字符串输出。 */
public record PlatformProductionApprovalVO(
        String id, String workspaceId, String sceneKey, String ruleBundleId, String ruleHash,
        String ruleVersion, String sceneVersion, String verificationId, Integer adapterVersion,
        String artifactId, String artifactHash, String artifactUploaderId,
        String accountCoverageNote, String workerDeploymentNote, LocalDateTime validUntilUtc,
        String requestId, String reason, String approverUserId, LocalDateTime createTime
) {
    /** 将内部快照转换为浏览器安全契约。 */
    public static PlatformProductionApprovalVO from(PlatformProductionApprovalDTO row) {
        return new PlatformProductionApprovalVO(String.valueOf(row.id()), String.valueOf(row.workspaceId()),
                row.sceneKey(), String.valueOf(row.ruleBundleId()), row.ruleHash(),
                String.valueOf(row.ruleVersion()), String.valueOf(row.sceneVersion()),
                String.valueOf(row.verificationId()), row.adapterVersion(), String.valueOf(row.artifactId()),
                row.artifactHash(), String.valueOf(row.artifactUploaderId()), row.accountCoverageNote(),
                row.workerDeploymentNote(), row.validUntilUtc(), row.requestId(), row.reason(),
                String.valueOf(row.approverUserId()), row.createTime());
    }
}
