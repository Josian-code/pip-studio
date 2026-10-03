package com.pip.studio.module.workspace.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.WorkspaceRoleEnum;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountReferenceService;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.model.dto.RequestActor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * 工作空间上下文解析入口。
 */
@Component
@RequiredArgsConstructor
public class WorkspaceContextService {

    private final CurrentUserContext currentUserContext;
    private final WorkspaceContextResolver workspaceContextResolver;
    private final WorkspaceService workspaceApplicationService;
    private final PlatformAccountReferenceService platformAccountReferenceService;

    /**
     * 从当前请求用户解析 Workspace-first 请求上下文。
     *
     * @param requestSource 请求来源
     * @return Workspace-first 请求上下文
     */
    public WorkspaceRequestContext resolveRequestContext(String requestSource) {
        WorkspaceRequestContext context = resolveCurrent(null, requestSource);
        PlatformAccountShellDTO active = platformAccountReferenceService.activeShellByWorkspaceId(context.getWorkspaceId());
        return context.toBuilder()
                .activePlatformAccountId(active == null ? null : active.getId())
                .activePlatformKey(active == null ? "" : active.getPlatformKey())
                .build();
    }

    /**
     * 解析指定空间的请求上下文；省略空间时只读查询已有默认空间，不隐式选择账号。
     *
     * @param workspaceId 显式空间 ID，可省略以兼容已有请求
     * @param requestSource 由服务端入口确定的来源，不作为授权依据
     * @return 经过当前有效成员校验的上下文，不创建空间或提升角色
     */
    public WorkspaceRequestContext resolveCurrent(Long workspaceId, String requestSource) {
        Long userId = currentUserContext.currentUserId();
        if (userId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        Long resolvedId = workspaceId;
        if (resolvedId == null) {
            WorkspaceShellDTO workspace = workspaceApplicationService.findDefaultWorkspaceShell(userId);
            if (workspace == null) {
                throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
            }
            resolvedId = workspace.id();
        }
        WorkspaceMemberRefDTO member = workspaceApplicationService.requireWorkspaceMember(resolvedId, userId);
        return workspaceContextResolver.assemble(
                resolvedId,
                member.role(),
                permissionsForRole(member.role()),
                null,
                "",
                requestSource
        );
    }

    /**
     * 从当前请求用户解析 Workspace-first 请求上下文。
     *
     * @param requestSource 请求来源
     * @return Workspace-first 请求上下文
     */
    public WorkspaceRequestContext resolveCurrent(String requestSource) {
        return resolveRequestContext(requestSource);
    }

    /**
     * 从已持久化任务身份恢复上下文，并在执行前重新检查权限；不读取 HTTP 会话。
     *
     * @param workspaceId 任务记录中的空间 ID
     * @param operatorUserId 任务记录中的真实操作者 ID
     * @param requestSource 服务端执行入口来源
     * @param traceId 已持久化链路标识，为空时新建
     * @param permission 即将执行的业务权限
     * @return 无隐式账号、无缓存角色的执行上下文；已撤权时拒绝
     */
    public WorkspaceRequestContext resolveExecution(Long workspaceId, Long operatorUserId, String requestSource,
                                                    String traceId, WorkspacePermissionEnum permission) {
        WorkspaceMemberRefDTO member = workspaceApplicationService.requirePermission(workspaceId, operatorUserId, permission);
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(operatorUserId)
                .actor(RequestActor.builder().userId(operatorUserId).build())
                .memberRole(member.role())
                .permissions(permissionsForRole(member.role()))
                .requestSource(requestSource)
                .traceId(traceId == null || traceId.isBlank() ? UUID.randomUUID().toString() : traceId)
                .build();
    }

    private List<String> permissionsForRole(String role) {
        return WorkspaceRoleEnum.fromValue(role)
                .map(value -> value.getPermissions().stream().map(WorkspacePermissionEnum::getValue).toList())
                .orElse(List.of());
    }
}
