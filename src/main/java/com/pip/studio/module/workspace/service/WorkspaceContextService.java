package com.pip.studio.module.workspace.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountReferenceService;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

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
        Long userId = currentUserContext.currentUserId();
        if (userId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(userId, null);
        WorkspaceMemberRefDTO member = workspaceApplicationService.activeMemberRef(workspace.id(), userId);
        PlatformAccountShellDTO activePlatformAccount = platformAccountReferenceService.activeShellByWorkspaceId(workspace.id());
        String memberRole = member == null ? WorkspaceService.ROLE_OWNER : member.role();
        return workspaceContextResolver.assemble(
                workspace.id(),
                memberRole,
                permissionsForRole(memberRole),
                activePlatformAccount == null ? null : activePlatformAccount.getId(),
                activePlatformAccount == null ? "" : activePlatformAccount.getPlatformKey(),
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

    private List<String> permissionsForRole(String role) {
        if (WorkspaceService.ROLE_OWNER.equals(role)) {
            return List.of(
                    "workspace.manage",
                    "account.manage",
                    "content.write",
                    "material.write",
                    "publish.write",
                    "execution.read",
                    "admin.view"
            );
        }
        if (WorkspaceService.ROLE_ADMIN.equals(role)) {
            return List.of(
                    "account.manage",
                    "content.write",
                    "material.write",
                    "publish.write",
                    "execution.read"
            );
        }
        return List.of("content.write", "material.read", "execution.read");
    }
}
