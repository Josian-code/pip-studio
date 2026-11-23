package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.client.ImageModelGenerationClient;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;

class ImageModelRuntimeServiceTest {

    @Test
    void frozenImageUsesExplicitWorkspaceAndVersionThroughOriginalProviderClient() {
        var workspaces = mock(WorkspaceService.class);
        var profiles = mock(ModelProfileService.class);
        var client = mock(ImageModelGenerationClient.class);
        var audit = mock(AuditLogService.class);
        var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
        var input = WorkspaceImageModelInvocationServiceTest.input(3L);
        when(profiles.resolveFrozenImageProfilePayload(11L, 21L, 3L)).thenReturn(imageProfile().put("provider", "openai").put("model", "model"));
        byte[] image = {1, 2, 3};
        when(client.generateOpenAiImage(any())).thenReturn(image);
        var runtime = new ImageModelRuntimeService(workspaces, profiles, audit, client);

        assertThat(runtime.invokeFrozenImage(context, input)).isSameAs(image);
        verify(profiles).resolveFrozenImageProfilePayload(11L, 21L, 3L);
        verify(workspaces, never()).ensureDefaultWorkspaceId(any(), any());
        verify(profiles, never()).resolveImageProfilePayload(any());
        verify(audit).recordWorkspaceAction(eq(context), eq("modelProfile"), eq(0L), eq("ai.imageModel.generate"),
                eq("requesting"), eq("succeeded"), any());
    }

    @Test
    void resolveActiveImageProfileUsesWorkspaceModelProfile() {
        WorkspaceService workspaceService = workspaceService();
        ModelProfileService modelProfileService = mock(ModelProfileService.class);
        when(modelProfileService.resolveImageProfilePayload(100L)).thenReturn(imageProfile());
        UserRefDTO user = user();

        ModelProfileSnapshot profile = service(workspaceService, modelProfileService, null).resolveActiveImageProfile(user);

        assertThat(profile.id()).isEqualTo("image-doubao");
        assertThat(profile.provider()).isEqualTo("doubao");
        assertThat(profile.baseUrl()).isEqualTo("https://ark.cn-beijing.volces.com/api/v3");
        assertThat(profile.model()).isEqualTo("doubao-seedream-5-0-260128");
        assertThat(profile.apiKey()).isEqualTo("sk-doubao");
        assertThat(service(workspaceService, modelProfileService, null).ready(user)).isTrue();
    }

    @Test
    void resolveActiveImageProfileFallsBackWhenWorkspaceHasNoConfiguredRows() {
        WorkspaceService workspaceService = workspaceService();
        ModelProfileService modelProfileService = mock(ModelProfileService.class);
        ObjectNode profilePayload = ModelProfilePayloads.objectNode();
        profilePayload.put("id", "default-image");
        profilePayload.put("name", "默认图片模型");
        profilePayload.put("provider", "openai");
        profilePayload.put("base_url", "https://api.openai.com/v1");
        profilePayload.put("model", "gpt-image-1");
        profilePayload.put("api_key", "");
        when(modelProfileService.resolveImageProfilePayload(100L)).thenReturn(profilePayload);

        ModelProfileSnapshot profile = service(workspaceService, modelProfileService, null).resolveActiveImageProfile(user());

        assertThat(profile.provider()).isEqualTo("openai");
        assertThat(profile.baseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(profile.model()).isEqualTo("gpt-image-1");
        assertThat(profile.apiKey()).isBlank();
    }

    @Test
    void recordImageModelRuntimeAuditWritesWorkspaceScopedSummaryWithoutPromptOrSecret() {
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        ModelProfileService modelProfileService = mock(ModelProfileService.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        UserRefDTO user = user();
        when(workspaceService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(100L);

        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", "image-openai");
        profile.put("name", "OpenAI Images");
        profile.put("provider", "openai");
        profile.put("model", "gpt-image-1");
        profile.put("api_key", "sk-secret-123456789");

        service(workspaceService, modelProfileService, auditLogService)
                .recordImageModelRuntimeAudit(
                        user,
                        profile,
                        "1024x1024",
                        "failed",
                        456,
                        10240,
                        "authorization=sk-secret-123456789 prompt=用户原始提示词"
                );

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<JsonNode> summaryCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(auditLogService).recordWorkspaceAction(
                contextCaptor.capture(),
                eq("modelProfile"),
                eq(0L),
                eq("ai.imageModel.generate"),
                eq("requesting"),
                eq("failed"),
                summaryCaptor.capture()
        );
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(100L);
        assertThat(contextCaptor.getValue().getOperatorUserId()).isEqualTo(77L);
        JsonNode summary = summaryCaptor.getValue();
        assertThat(summary.path("provider").asText()).isEqualTo("openai");
        assertThat(summary.path("model").asText()).isEqualTo("gpt-image-1");
        assertThat(summary.path("size").asText()).isEqualTo("1024x1024");
        assertThat(summary.path("latencyMs").asInt()).isEqualTo(456);
        assertThat(summary.path("imageBytes").asInt()).isEqualTo(10240);
        assertThat(summary.toString()).doesNotContain("sk-secret");
    }

    private ImageModelRuntimeService service() {
        return service(null, null, null);
    }

    private ImageModelRuntimeService service(WorkspaceService workspaceService, ModelProfileService modelProfileService, AuditLogService auditLogService) {
        return new ImageModelRuntimeService(workspaceService, modelProfileService, auditLogService, mock(ImageModelGenerationClient.class));
    }

    private WorkspaceService workspaceService() {
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        when(workspaceService.ensureDefaultWorkspaceId(anyLong(), eq("tester"))).thenReturn(100L);
        return workspaceService;
    }

    private UserRefDTO user() {
        return new UserRefDTO(77L, "tester", "", false);
    }

    private ObjectNode imageProfile() {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", "image-doubao");
        profile.put("name", "Doubao Images");
        profile.put("provider", "doubao");
        profile.put("base_url", "https://ark.cn-beijing.volces.com/api/v3");
        profile.put("model", "doubao-seedream-5-0-260128");
        profile.put("api_key", "sk-doubao");
        return profile;
    }
}
