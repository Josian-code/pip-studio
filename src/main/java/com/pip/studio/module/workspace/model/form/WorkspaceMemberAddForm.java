package com.pip.studio.module.workspace.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 添加工作空间成员请求。
 */
@Data
@Schema(name = "WorkspaceMemberAddForm", description = "添加工作空间成员请求")
public class WorkspaceMemberAddForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "待添加用户 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long userId;

    @Size(max = 32)
    @Schema(description = "成员角色，支持 owner/admin/editor/operator/viewer，默认 viewer")
    private String role;
}
