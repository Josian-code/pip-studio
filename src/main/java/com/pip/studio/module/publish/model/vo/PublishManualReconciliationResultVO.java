package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 人工核对执行结果，只表达本地受控结论，不表达供应商已验证。 */
public record PublishManualReconciliationResultVO(
        @Schema(description = "Attempt ID") String publishAttemptId,
        @Schema(description = "人工核对回执 ID") String receiptId,
        @Schema(description = "Claim 当前状态") String claimStatus,
        @Schema(description = "计划当前状态") String planStatus,
        @Schema(description = "固定为 false，人工证据不冒充供应商验证") boolean providerVerified) {
}
