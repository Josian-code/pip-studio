package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.service.TemplateService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TemplateWorkspaceControllerTest {
    private final TemplateService templates = mock(TemplateService.class);
    private final UserService users = mock(UserService.class);
    private final WorkspaceContextService contexts = mock(WorkspaceContextService.class);
    private final HttpSession session = mock(HttpSession.class);
    private final TemplateController controller = new TemplateController(templates, users, contexts);

    @Test
    void readsCatalogAndPackFromTheExplicitAuthorizedWorkspace() {
        var context = WorkspaceRequestContext.builder().workspaceId(22L).operatorUserId(7L).build();
        when(contexts.resolveCurrent(22L, "web")).thenReturn(context);
        when(users.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(7L, "user", "member"));
        controller.templateLibrary(22L, session);
        controller.templateAssetPack("my-template", 22L, session);
        verify(templates).templateLibrary(context, 7L);
        verify(templates).templateAssetPack(22L, "my-template");
        verify(contexts, never()).resolveCurrent("web");
    }

    @Test
    void rejectsAnUnauthorizedWorkspaceBeforeReadingItsTemplates() {
        when(contexts.resolveCurrent(22L, "web")).thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));
        assertThatThrownBy(() -> controller.templateLibrary(22L, session)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> controller.templateAssetPack("my-template", 22L, session)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(templates);
    }
}
