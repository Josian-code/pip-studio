package com.pip.studio.module.workspace.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 工作空间成员列表响应。
 */
@Value
@Builder
@Schema(name = "WorkspaceMemberListVO", description = "工作空间成员列表响应")
public class WorkspaceMemberListVO {

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "成员列表")
    List<WorkspaceMemberVO> records;
}
