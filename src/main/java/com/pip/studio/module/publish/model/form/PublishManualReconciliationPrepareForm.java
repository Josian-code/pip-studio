package com.pip.studio.module.publish.model.form;

import com.pip.studio.common.enums.PublishManualEvidenceSourceEnum;
import com.pip.studio.common.enums.PublishManualOutcomeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 准备人工核对 Command；不接受任意状态、供应商身份或原始平台响应。 */
public record PublishManualReconciliationPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "待核对 Attempt ID") Long publishAttemptId,
        @NotNull @Positive @Schema(description = "读取时 Claim 代次") Long expectedClaimVersion,
        @NotNull @Schema(description = "人工结论") PublishManualOutcomeEnum outcome,
        @NotNull @Schema(description = "人工证据来源") PublishManualEvidenceSourceEnum evidenceSource,
        @Size(max = 256) @Schema(description = "工单号或平台侧非秘密引用，可空") String evidenceReference,
        @Size(max = 500) @Schema(description = "人工核对摘要，不填写正文、凭据或隐私原文") String note,
        @NotBlank @Size(max = 100) @Schema(description = "空间内幂等键") String idempotencyKey) {
}
