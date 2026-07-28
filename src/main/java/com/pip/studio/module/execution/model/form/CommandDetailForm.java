package com.pip.studio.module.execution.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 查询 Command 详情请求。
 */
@Data
@Schema(name = "CommandDetailForm", description = "查询 Command 详情请求")
public class CommandDetailForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "Command ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long commandId;
}
