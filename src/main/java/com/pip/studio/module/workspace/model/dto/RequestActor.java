package com.pip.studio.module.workspace.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 当前请求操作者快照。
 */
@Value
@Builder
@Schema(name = "RequestActor", description = "当前请求操作者快照")
public class RequestActor {

    @Schema(description = "登录用户 ID")
    Long userId;

    @Schema(description = "登录用户名")
    String userName;

    @Schema(description = "用户全局角色")
    String userRole;
}
