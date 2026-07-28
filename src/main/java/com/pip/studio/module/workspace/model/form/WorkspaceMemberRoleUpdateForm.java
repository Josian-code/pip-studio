package com.pip.studio.module.workspace.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改工作空间成员角色请求。
 */
@Data
@Schema(name = "WorkspaceMemberRoleUpdateForm", description = "修改工作空间成员角色请求")
public class WorkspaceMemberRoleUpdateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "成员用户 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long userId;

    @NotBlank
    @Size(max = 32)
    @Schema(description = "成员角色，支持 owner/admin/editor/operator/viewer", requiredMode = Schema.RequiredMode.REQUIRED)
    private String role;
}
