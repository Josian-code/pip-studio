package com.pip.studio.module.workspace.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 移除工作空间成员请求。
 */
@Data
@Schema(name = "WorkspaceMemberRemoveForm", description = "移除工作空间成员请求")
public class WorkspaceMemberRemoveForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "成员用户 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long userId;
}
