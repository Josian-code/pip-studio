package com.pip.studio.module.execution.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 查询 Job 详情请求。
 */
@Data
@Schema(name = "JobDetailForm", description = "查询 Job 详情请求")
public class JobDetailForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "Job ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long jobId;
}
