package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 人工核对待确认摘要；确认后仍须调用执行接口。 */
public record PublishManualReconciliationConfirmationVO(
        @Schema(description = "Command ID") String commandId,
        @Schema(description = "Attempt ID") String publishAttemptId,
        @Schema(description = "Command 当前状态") String status,
        @Schema(description = "人工结论") String outcome,
        @Schema(description = "人工证据来源") String evidenceSource,
        @Schema(description = "工单号或平台侧非秘密引用") String evidenceReference,
        @Schema(description = "人工核对摘要") String note,
        @Schema(description = "确认有效期") LocalDateTime expiresAt) {
}
