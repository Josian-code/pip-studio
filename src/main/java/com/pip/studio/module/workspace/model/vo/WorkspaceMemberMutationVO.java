package com.pip.studio.module.workspace.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 工作空间成员变更响应。
 */
@Value
@Builder
@Schema(name = "WorkspaceMemberMutationVO", description = "工作空间成员变更响应")
public class WorkspaceMemberMutationVO {

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "成员关系 ID")
    Long memberId;

    @Schema(description = "用户 ID")
    Long userId;

    @Schema(description = "成员角色")
    String role;

    @Schema(description = "成员状态")
    String status;
}
