package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 执行已通过 Command 确认的人工核对，结论只能从 Command 快照恢复。 */
public record PublishManualReconciliationExecuteForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已确认的人工核对 Command ID") Long commandId) {
}
