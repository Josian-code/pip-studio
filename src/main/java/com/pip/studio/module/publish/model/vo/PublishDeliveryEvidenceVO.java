package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 仅对同时具备平台管理读取和该 Workspace 发布读取权限的操作者可见。 */
public record PublishDeliveryEvidenceVO(
        String workspaceId, String operatorUserId, String platformAccountId,
        String platformKey, String sceneKey, String ruleBundleId, String ruleHash,
        String packageVersionId, String payloadHash, String commandId, String jobId,
        String attemptId, String claimId, String claimVersion, String receiptId,
        String adapterKey,
        @Schema(description = "原 Attempt 执行 Worker 的适配器协议版本；历史未知时为空") Integer adapterVersion,
        String deliveryAction, String receiptType,
        @Schema(description = "已核对的受限联调资格 ID；普通发布为空，不表示验证通过") String testGrantId,
        @Schema(description = "最近一次外部副作用前资格复核的 UTC 时间；不代表平台真实验收")
        LocalDateTime testGrantEffectCheckedAtUtc,
        LocalDateTime receivedTime,
        @Schema(description = "用户交接报告的资格核对时间，UTC，不表示外部投递") LocalDateTime handoffCheckedAtUtc
) {
    public static PublishDeliveryEvidenceVO from(PublishDeliveryEvidenceDTO value) {
        return new PublishDeliveryEvidenceVO(String.valueOf(value.workspaceId()),
                String.valueOf(value.operatorUserId()), String.valueOf(value.platformAccountId()),
                value.platformKey(), value.sceneKey(), String.valueOf(value.ruleBundleId()), value.ruleHash(),
                String.valueOf(value.packageVersionId()), value.payloadHash(),
                String.valueOf(value.commandId()), String.valueOf(value.jobId()),
                String.valueOf(value.attemptId()), String.valueOf(value.claimId()),
                String.valueOf(value.claimVersion()), String.valueOf(value.receiptId()),
                value.adapterKey(), value.adapterVersion(), value.deliveryAction(), value.receiptType(),
                value.testGrantId() == null ? null : value.testGrantId().toString(),
                value.testGrantEffectCheckedAtUtc(), value.receivedTime(), value.handoffCheckedAtUtc());
    }
}
