package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.ai.model.dto.ModelConfigurationReadinessDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceModelSelectionRefDTO;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class CreationWorkspaceDefaultModelTest {
    private final WorkspaceService workspace = mock(WorkspaceService.class);
    private final TbWorkspaceModelProfileMapper profiles = mock(TbWorkspaceModelProfileMapper.class);
    private final ManagedModelPolicyService managed = mock(ManagedModelPolicyService.class);
    private final CreationModelSelectionService service = new CreationModelSelectionService(workspace, profiles, managed,
            mock(ManagedImageStepQuoteService.class), mock(ManagedModelEndpointClient.class), new ObjectMapper());
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(7L).build();

    @Test
    void missingConfigurationDoesNotFallBackToManagedModels() {
        var result = service.workspaceDefault(context, CreationModelRoleEnum.EXECUTOR);
        assertThat(result.source()).isEqualTo(CreationModelSourceEnum.WORKSPACE);
        assertThat(result.reason()).isEqualTo(ModelSelectionReasonEnum.DEFAULT_MISSING);
        verify(profiles).selectConfigurationReadiness(11L, "llm", "executor", "active");
        verifyNoInteractions(managed);
    }

    @Test
    void usesRoleDefaultDatabaseIdInTheExplicitWorkspaceWithoutExposingEndpoint() {
        when(profiles.selectConfigurationReadiness(11L, "llm", "executor", "active"))
                .thenReturn(new ModelConfigurationReadinessDTO(99L, 2L, true));
        when(profiles.selectForCreation(11L, 99L)).thenReturn(new WorkspaceModelSelectionRefDTO(99L, 2L, "llm",
                "我的模型", "openai", "https://provider.example/v1", "configured-model", "{}", true, false));
        var result = service.workspaceDefault(context, CreationModelRoleEnum.EXECUTOR);
        assertThat(result.configurationId()).isEqualTo(99L);
        assertThat(result.reason()).isEqualTo(ModelSelectionReasonEnum.CONFIGURED);
        assertThat(result.toString()).doesNotContain("provider.example");
        verifyNoInteractions(managed);
    }

    @Test
    void requiresWorkspacePermissionBeforeReadingAnyProfile() {
        doThrow(new IllegalStateException("denied")).when(workspace)
                .requirePermission(11L, 7L, WorkspacePermissionEnum.CONTENT_WRITE);
        assertThatThrownBy(() -> service.workspaceDefault(context, CreationModelRoleEnum.IMAGE)).hasMessage("denied");
        verifyNoInteractions(profiles, managed);
    }

    @Test
    void rejectsReservedPlaceholderModelEndpointBeforeStartingCreation() {
        when(profiles.selectConfigurationReadiness(11L, "llm", "executor", "active"))
                .thenReturn(new ModelConfigurationReadinessDTO(99L, 2L, true));
        when(profiles.selectForCreation(11L, 99L)).thenReturn(new WorkspaceModelSelectionRefDTO(99L, 2L, "llm",
                "示例模型", "openai", "https://api.example.invalid/v1", "gpt-placeholder", "{}", true, false));
        var result = service.workspaceDefault(context, CreationModelRoleEnum.EXECUTOR);
        assertThat(result.reason()).isEqualTo(ModelSelectionReasonEnum.ENDPOINT_UNAVAILABLE);
        verifyNoInteractions(managed);
    }
}
