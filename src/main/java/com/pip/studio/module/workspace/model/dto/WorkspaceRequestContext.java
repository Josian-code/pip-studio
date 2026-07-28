package com.pip.studio.module.workspace.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Workspace-first 请求上下文。
 */
@Value
@Builder(toBuilder = true)
@Schema(name = "WorkspaceRequestContext", description = "Workspace-first 请求上下文")
public class WorkspaceRequestContext {

    @Schema(description = "当前工作空间 ID")
    Long workspaceId;

    @Schema(description = "当前请求操作者")
    RequestActor actor;

    @Schema(description = "当前操作者用户 ID")
    Long operatorUserId;

    @Schema(description = "操作者在当前工作空间内的角色")
    String memberRole;

    @Builder.Default
    @Schema(description = "操作者在当前工作空间内的权限码")
    List<String> permissions = List.of();

    @Schema(description = "当前平台账号 ID")
    Long activePlatformAccountId;

    @Schema(description = "当前平台标识")
    String activePlatformKey;

    @Schema(description = "请求来源")
    String requestSource;

    @Schema(description = "链路追踪 ID")
    String traceId;

    /**
     * 读取操作者用户 ID。
     *
     * @return 当前操作者用户 ID
     */
    public Long getOperatorUserId() {
        if (operatorUserId != null) {
            return operatorUserId;
        }
        return actor == null ? null : actor.getUserId();
    }

    /**
     * 判断当前上下文是否包含指定权限。
     *
     * @param permission 权限码
     * @return 包含权限时返回 true
     */
    public boolean hasPermission(String permission) {
        return permission != null && permissions != null && permissions.contains(permission);
    }
}
