package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 创建运营上下文快照请求。
 */
@Data
@Schema(name = "OperatingBriefCreateForm", description = "创建运营上下文快照请求")
public class OperatingBriefCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "平台账号 ID，不传则使用当前激活账号")
    private Long platformAccountId;

    @Schema(description = "快照原因")
    private String snapshotReason;
}
