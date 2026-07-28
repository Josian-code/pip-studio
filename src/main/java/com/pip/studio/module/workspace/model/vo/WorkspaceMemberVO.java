package com.pip.studio.module.workspace.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 工作空间成员响应。
 */
@Value
@Builder
@Schema(name = "WorkspaceMemberVO", description = "工作空间成员响应")
public class WorkspaceMemberVO {

    @Schema(description = "成员关系 ID")
    Long memberId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "用户 ID")
    Long userId;

    @Schema(description = "用户名")
    String userName;

    @Schema(description = "成员角色")
    String role;

    @Schema(description = "成员状态")
    String status;

    @Schema(description = "加入时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime joinedTime;

    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
