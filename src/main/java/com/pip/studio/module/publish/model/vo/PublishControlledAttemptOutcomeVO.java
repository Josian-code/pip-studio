package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishControlledAttemptOutcomeDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/**
 * 仅展示受控失败/未知 Attempt 的内部观察，不输出原始请求或供应商回执。
 * 所有 ID 为十进制字符串；payloadHash 是 SHA-256，时间均为服务端事实，
 * adapterVersion 和 testGrantEffectCheckedAtUtc 可为空。
 */
public record PublishControlledAttemptOutcomeVO(
        String workspaceId, String operatorUserId, String platformAccountId,
        String platformKey, String sceneKey, String ruleBundleId, String ruleHash,
        String packageVersionId, String payloadHash, String commandId, String jobId,
        String attemptId, @Schema(description = "内部异常观察回执 ID，不是平台最终回执") String observationReceiptId,
        String claimId, String claimVersion, String testGrantId,
        String adapterKey, Integer adapterVersion, String deliveryAction,
        @Schema(description = "failed 或 unknown；不是供应商最终拒绝或真实测试通过") String attemptStatus,
        @Schema(description = "记录的执行步骤；不代表平台已受理") String step,
        @Schema(description = "外部副作用前资格复核时间，可为空；有值也不证明发生了平台调用")
        LocalDateTime testGrantEffectCheckedAtUtc,
        LocalDateTime startedTime, LocalDateTime finishedTime
) {
    /** 大整数统一转为十进制字符串，避免浏览器精度损失。 */
    public static PublishControlledAttemptOutcomeVO from(PublishControlledAttemptOutcomeDTO value) {
        return new PublishControlledAttemptOutcomeVO(
                String.valueOf(value.workspaceId()), String.valueOf(value.operatorUserId()),
                String.valueOf(value.platformAccountId()), value.platformKey(), value.sceneKey(),
                String.valueOf(value.ruleBundleId()), value.ruleHash(), String.valueOf(value.packageVersionId()),
                value.payloadHash(), String.valueOf(value.commandId()), String.valueOf(value.jobId()),
                String.valueOf(value.attemptId()), String.valueOf(value.observationReceiptId()),
                String.valueOf(value.claimId()),
                String.valueOf(value.claimVersion()), String.valueOf(value.testGrantId()),
                value.adapterKey(), value.adapterVersion(), value.deliveryAction(), value.attemptStatus(),
                value.step(), value.testGrantEffectCheckedAtUtc(), value.startedTime(), value.finishedTime());
    }
}
