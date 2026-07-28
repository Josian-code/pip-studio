package com.pip.studio.module.workspace.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 查询工作空间成员列表请求。
 */
@Data
@Schema(name = "WorkspaceMemberListForm", description = "查询工作空间成员列表请求")
public class WorkspaceMemberListForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;
}
