package com.pip.studio.module.execution.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 确认 Command 请求。
 */
@Data
@Schema(name = "CommandConfirmForm", description = "确认 Command 请求")
public class CommandConfirmForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "Command ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long commandId;

    @NotBlank
    @Size(max = 32)
    @Schema(description = "确认决策：confirmed/rejected", requiredMode = Schema.RequiredMode.REQUIRED)
    private String decision;

    @Schema(description = "决策 JSON 字符串，默认 {}")
    private String decisionJson;
}
