package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 运营上下文快照详情查询。
 */
@Data
@Schema(name = "OperatingBriefDetailForm", description = "运营上下文快照详情查询")
public class OperatingBriefDetailForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "运营上下文快照 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long operatingBriefSnapshotId;
}
