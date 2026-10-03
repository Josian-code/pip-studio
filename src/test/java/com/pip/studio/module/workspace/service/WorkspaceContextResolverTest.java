package com.pip.studio.module.workspace.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountReferenceService;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceContextResolverTest {

    @Mock
    private CurrentUserContext currentUserContext;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private PlatformAccountReferenceService platformAccountReferenceService;

    @Test
    void rejectsMissingCurrentUserBeforeResolvingWorkspaceContext() {
        when(currentUserContext.currentUserId()).thenReturn(null);
        WorkspaceContextService resolver = resolver();

        assertThatThrownBy(() -> resolver.resolveCurrent("web"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.USER_NOT_FOUND.getCode());

        verify(workspaceApplicationService, never()).ensureDefaultWorkspaceShell(any(), any());
        verify(platformAccountReferenceService, never()).activeShellByWorkspaceId(any());
    }

    @Test
    void resolvesActivePlatformAccountFromWorkspaceContext() {
        Long userId = 9L;
        WorkspaceShellDTO workspace = new WorkspaceShellDTO(100L, "默认空间", WorkspaceService.STATUS_ACTIVE, "Asia/Shanghai");
        WorkspaceMemberRefDTO member = new WorkspaceMemberRefDTO(10L, workspace.id(), userId, "owner", WorkspaceService.STATUS_ACTIVE, null);
        PlatformAccountShellDTO channelAccount = PlatformAccountShellDTO.builder()
                .id(300L)
                .workspaceId(workspace.id())
                .platformKey("wechat_mp")
                .build();

        when(currentUserContext.currentUserId()).thenReturn(userId);
        when(workspaceApplicationService.findDefaultWorkspaceShell(userId)).thenReturn(workspace);
        when(workspaceApplicationService.requireWorkspaceMember(workspace.id(), userId)).thenReturn(member);
        when(platformAccountReferenceService.activeShellByWorkspaceId(workspace.id())).thenReturn(channelAccount);
        WorkspaceContextService resolver = resolver();

        WorkspaceRequestContext context = resolver.resolveCurrent("assistant");

        assertThat(context).isNotNull();
        assertThat(context.getWorkspaceId()).isEqualTo(workspace.id());
        assertThat(context.getOperatorUserId()).isEqualTo(userId);
        assertThat(context.getMemberRole()).isEqualTo("owner");
        assertThat(context.getRequestSource()).isEqualTo("assistant");
        assertThat(context.getActivePlatformAccountId()).isEqualTo(channelAccount.getId());
        assertThat(context.getActivePlatformKey()).isEqualTo("wechat_mp");
        assertThat(context.getTraceId()).isNotBlank();
        verify(platformAccountReferenceService).activeShellByWorkspaceId(workspace.id());
        verify(workspaceApplicationService, never()).ensureDefaultWorkspaceShell(any(), any());
        assertThat(context.getPermissions()).doesNotContain("admin.view");
    }

    @Test
    void missingDefaultWorkspaceDoesNotInitializeBusinessData() {
        when(currentUserContext.currentUserId()).thenReturn(9L);

        assertThatThrownBy(() -> resolver().resolveCurrent(null, "web"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());

        verify(workspaceApplicationService, never()).ensureDefaultWorkspaceShell(any(), any());
        verifyNoInteractions(platformAccountReferenceService);
    }

    @Test
    void explicitWorkspaceUsesItsActualRoleAndNeverLoadsActiveAccount() {
        when(currentUserContext.currentUserId()).thenReturn(9L);
        when(workspaceApplicationService.requireWorkspaceMember(200L, 9L))
                .thenReturn(new WorkspaceMemberRefDTO(20L, 200L, 9L, "viewer", "active", null));

        WorkspaceRequestContext context = resolver().resolveCurrent(200L, "web");

        assertThat(context.getWorkspaceId()).isEqualTo(200L);
        assertThat(context.getMemberRole()).isEqualTo("viewer");
        assertThat(context.getActivePlatformAccountId()).isNull();
        assertThat(context.getPermissions()).contains("content.read").doesNotContain("content.write", "publish.write");
        verify(workspaceApplicationService, never()).findDefaultWorkspaceShell(any());
        verifyNoInteractions(platformAccountReferenceService);
    }

    @Test
    void explicitForeignWorkspaceIsRejectedBeforeReadingAccounts() {
        when(currentUserContext.currentUserId()).thenReturn(9L);
        when(workspaceApplicationService.requireWorkspaceMember(200L, 9L))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> resolver().resolveCurrent(200L, "web"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());

        verifyNoInteractions(platformAccountReferenceService);
    }

    @Test
    void executionRechecksMembershipWithoutReadingHttpOrActiveAccount() {
        when(workspaceApplicationService.requirePermission(200L, 9L, WorkspacePermissionEnum.PUBLISH_WRITE))
                .thenReturn(new WorkspaceMemberRefDTO(20L, 200L, 9L, "operator", "active", null));

        WorkspaceRequestContext context = resolver().resolveExecution(200L, 9L, "job", "trace-job",
                WorkspacePermissionEnum.PUBLISH_WRITE);

        assertThat(context.getMemberRole()).isEqualTo("operator");
        assertThat(context.getOperatorUserId()).isEqualTo(9L);
        assertThat(context.getTraceId()).isEqualTo("trace-job");
        assertThat(context.getActivePlatformAccountId()).isNull();
        verifyNoInteractions(currentUserContext, platformAccountReferenceService);
    }

    @Test
    void revokedExecutionIdentityCannotBeRestoredAsOwner() {
        when(workspaceApplicationService.requirePermission(200L, 9L, WorkspacePermissionEnum.PUBLISH_WRITE))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> resolver().resolveExecution(200L, 9L, "job", "trace-job",
                WorkspacePermissionEnum.PUBLISH_WRITE))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());

        verifyNoInteractions(currentUserContext, platformAccountReferenceService);
    }

    private WorkspaceContextService resolver() {
        return new WorkspaceContextService(
                currentUserContext,
                new WorkspaceContextResolver(currentUserContext),
                workspaceApplicationService,
                platformAccountReferenceService
        );
    }
}
