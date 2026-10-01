package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 执行已确认的凭据维护，目标和版本只能从 Command 快照恢复。 */
public record CredentialMaintenanceExecuteForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已人工确认的账号凭据维护 Command ID") Long commandId) {
}
