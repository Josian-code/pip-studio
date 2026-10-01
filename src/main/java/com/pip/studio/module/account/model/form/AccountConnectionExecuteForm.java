package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 提交已确认的连接意图，具体操作和账号由服务端恢复。 */
public record AccountConnectionExecuteForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已人工确认的连接 Command ID") Long commandId) {
}
