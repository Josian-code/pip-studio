package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.client.TextModelClient;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TextModelRuntimeServiceTest {

    @Test
    void recordTextModelRuntimeAuditWritesWorkspaceScopedSummaryWithoutPromptOrSecret() {
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        UserRefDTO user = user();
        when(workspaceService.findDefaultWorkspaceShell(user.userId()))
                .thenReturn(new WorkspaceShellDTO(100L, "test", "active", "Asia/Shanghai"));
        when(workspaceService.requireWorkspaceMember(100L, user.userId()))
                .thenReturn(new WorkspaceMemberRefDTO(1L, 100L, user.userId(), "owner", "active", null));
        ModelProfileService modelProfileService = mock(ModelProfileService.class);

        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", "llm-executor");
        profile.put("name", "Executor");
        profile.put("provider", "openai");
        profile.put("model", "gpt-4.1-mini");
        profile.put("api_key", "sk-secret-123456789");

        new TextModelRuntimeService(workspaceService, modelProfileService, auditLogService, mock(TextModelClient.class))
                .recordTextModelRuntimeAudit(
                        user,
                        TextModelRuntimeService.ROLE_EXECUTOR,
                        profile,
                        "openai",
                        false,
                        "succeeded",
                        123,
                        2048,
                        60,
                        "authorization=sk-secret-123456789"
                );

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<JsonNode> summaryCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(auditLogService).recordWorkspaceActionResult(
                contextCaptor.capture(),
                eq("modelProfile"),
                eq(0L),
                eq("ai.textModel.invoke"),
                eq("requesting"),
                eq("succeeded"),
                eq("succeeded"),
                eq("200"),
                summaryCaptor.capture()
        );
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(100L);
        assertThat(contextCaptor.getValue().getOperatorUserId()).isEqualTo(77L);
        JsonNode summary = summaryCaptor.getValue();
        assertThat(summary.path("role").asText()).isEqualTo("executor");
        assertThat(summary.path("provider").asText()).isEqualTo("openai");
        assertThat(summary.path("model").asText()).isEqualTo("gpt-4.1-mini");
        assertThat(summary.path("latencyMs").asInt()).isEqualTo(123);
        assertThat(summary.toString()).doesNotContain("sk-secret");
    }

    private UserRefDTO user() {
        return new UserRefDTO(77L, "tester", "", false);
    }
}
