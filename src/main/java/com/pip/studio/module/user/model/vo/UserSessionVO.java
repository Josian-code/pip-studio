package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 用户会话响应。
 */
@Value
@Builder
@Schema(name = "UserSessionVO", description = "用户会话响应")
public class UserSessionVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "是否已登录")
    Boolean authenticated;

    @Schema(description = "当前用户")
    UserShellUserVO user;

    @Schema(description = "当前激活平台账号")
    UserShellAccountVO activePlatformAccount;

    @Schema(description = "当前 Workspace 平台账号列表")
    List<UserShellAccountVO> platformAccounts;

    @Schema(description = "当前激活工作空间 ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
    Long activeWorkspaceId;

    @Schema(description = "当前激活工作空间")
    UserShellWorkspaceVO activeWorkspace;

    @Schema(description = "当前用户工作空间列表")
    List<UserShellWorkspaceVO> workspaces;

    @Schema(description = "当前 Workspace 成员角色")
    String memberRole;

    @Schema(description = "当前 Workspace 权限码")
    List<String> permissions;
}
