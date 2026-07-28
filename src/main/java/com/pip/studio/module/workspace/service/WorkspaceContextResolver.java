package com.pip.studio.module.workspace.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.module.workspace.model.dto.RequestActor;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 通用 Workspace 请求上下文组装器。
 */
@Component
@RequiredArgsConstructor
public class WorkspaceContextResolver {

    private final CurrentUserContext currentUserContext;

    /**
     * 读取当前请求操作者。
     *
     * @return 当前操作者
     */
    public RequestActor currentActor() {
        Long userId = currentUserContext.currentUserId();
        if (userId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        var user = currentUserContext.currentUser();
        return RequestActor.builder()
                .userId(userId)
                .userName(user == null ? "" : blankDefault(user.getName(), ""))
                .userRole(user == null ? "" : blankDefault(user.getRole(), ""))
                .build();
    }

    /**
     * 组装 Workspace-first 请求上下文。
     *
     * @param workspaceId             工作空间 ID
     * @param memberRole              工作空间成员角色
     * @param permissions             工作空间权限码
     * @param activePlatformAccountId 当前平台账号 ID
     * @param activePlatformKey       当前平台标识
     * @param requestSource           请求来源
     * @return Workspace 请求上下文
     */
    public WorkspaceRequestContext assemble(
            Long workspaceId,
            String memberRole,
            Collection<String> permissions,
            Long activePlatformAccountId,
            String activePlatformKey,
            String requestSource
    ) {
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .actor(currentActor())
                .operatorUserId(currentUserContext.currentUserId())
                .memberRole(blankDefault(memberRole, "member"))
                .permissions(permissions == null ? List.of() : List.copyOf(permissions))
                .activePlatformAccountId(activePlatformAccountId)
                .activePlatformKey(blankDefault(activePlatformKey, ""))
                .requestSource(blankDefault(requestSource, "web"))
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private String blankDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
