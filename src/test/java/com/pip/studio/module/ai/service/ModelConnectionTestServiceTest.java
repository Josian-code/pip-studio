package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.ai.model.form.ModelConnectionTestForm;
import com.pip.studio.module.ai.model.form.ModelProfileTestForm;
import com.pip.studio.module.ai.model.vo.ModelConnectionTestVO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeResultDTO;
import com.pip.studio.module.external.ai.client.TextModelConnectionProbeClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ModelConnectionTestServiceTest {

    @Test
    void testTextModelConnectionReturnsVoForMissingApiKey() {
        ModelProfileTestForm profile = new ModelProfileTestForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("");
        ModelConnectionTestForm form = new ModelConnectionTestForm();
        form.setType("llm");
        form.setProfileId(profile.getId());
        form.setProfile(profile);

        ModelConnectionTestVO result = service(resolvedProfile("llm-openai", "")).testTextModelConnection(user(), form);

        assertThat(result.getOk()).isFalse();
        assertThat(result.getMessage()).contains("API Key");
        assertThat(result.getLatencyMs()).isNull();
        assertThat(result.getProfile().getId()).isEqualTo("llm-openai");
        assertThat(result.getProfile().getName()).isEqualTo("OpenAI");
        assertThat(result.getProfile().getModel()).isEqualTo("gpt-4.1-mini");
    }

    @Test
    void testTextModelConnectionWritesWorkspaceAuditForMissingApiKey() {
        ModelProfileTestForm profile = new ModelProfileTestForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("");
        ModelConnectionTestForm form = new ModelConnectionTestForm();
        form.setType("llm");
        form.setProfileId(profile.getId());
        form.setProfile(profile);
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        ModelProfileService modelProfileService = modelProfileService(resolvedProfile("llm-openai", ""));
        AuditLogService auditLogService = mock(AuditLogService.class);
        when(workspaceService.ensureDefaultWorkspaceId(77L, "tester")).thenReturn(100L);

        ModelConnectionTestVO result = new ModelConnectionTestService(null, workspaceService, modelProfileService, auditLogService, textModelConnectionProbeClient())
                .testTextModelConnection(user(), form);

        assertThat(result.getOk()).isFalse();
        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<JsonNode> summaryCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(auditLogService).recordWorkspaceAction(
                contextCaptor.capture(),
                eq("modelProfile"),
                eq(0L),
                eq("ai.modelConnection.test"),
                eq("notStarted"),
                eq("failed"),
                summaryCaptor.capture()
        );
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(100L);
        assertThat(summaryCaptor.getValue().path("profileId").asText()).isEqualTo("llm-openai");
        assertThat(summaryCaptor.getValue().path("provider").asText()).isEqualTo("openai");
        assertThat(summaryCaptor.getValue().path("message").asText()).contains("API Key");
        assertThat(summaryCaptor.getValue().toString()).doesNotContain("sk-");
    }

    @Test
    void testTextModelConnectionUsesSavedKeyWhenSubmittedKeyIsMasked() {
        ModelProfileTestForm profile = new ModelProfileTestForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("sk-***789");
        ModelConnectionTestForm form = new ModelConnectionTestForm();
        form.setType("llm");
        form.setProfileId(profile.getId());
        form.setProfile(profile);

        TextModelConnectionProbeClient probeService = textModelConnectionProbeClient();

        ModelConnectionTestVO result = new ModelConnectionTestService(
                null,
                workspaceService(),
                modelProfileService(resolvedProfile("llm-openai", "sk-secret-789")),
                null,
                probeService
        ).testTextModelConnection(user(), form);

        assertThat(result.getOk()).isTrue();
        assertThat(result.getMessage()).contains("测试成功", "ms");
        assertThat(result.getMessage()).doesNotContain("API Key");
        ArgumentCaptor<TextModelConnectionProbeRequestDTO> requestCaptor = ArgumentCaptor.forClass(TextModelConnectionProbeRequestDTO.class);
        verify(probeService).probe(requestCaptor.capture());
        assertThat(requestCaptor.getValue().apiKey()).isEqualTo("sk-secret-789");
    }

    @Test
    void testTextModelConnectionPreservesProviderErrorCodeAndMessage() {
        ModelProfileTestForm profile = new ModelProfileTestForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("sk-secret-789");
        ModelConnectionTestForm form = new ModelConnectionTestForm();
        form.setType("llm");
        form.setProfileId(profile.getId());
        form.setProfile(profile);
        String providerMessage = "HTTP 401 Unauthorized: {\"error\":{\"code\":\"invalid_api_key\",\"message\":\"Incorrect API key provided\"}}";
        TextModelConnectionProbeClient probeService = mock(TextModelConnectionProbeClient.class);
        when(probeService.probe(any(TextModelConnectionProbeRequestDTO.class)))
                .thenReturn(new TextModelConnectionProbeResultDTO(false, 401, "https://api.openai.com/v1/chat/completions", "", 0, providerMessage));

        ModelConnectionTestVO result = new ModelConnectionTestService(
                null,
                workspaceService(),
                modelProfileService(resolvedProfile("llm-openai", "sk-secret-789")),
                null,
                probeService
        ).testTextModelConnection(user(), form);

        assertThat(result.getOk()).isFalse();
        assertThat(result.getMessage()).isEqualTo("测试失败：" + providerMessage);
        assertThat(result.getProviderResponse()).isEqualTo(providerMessage);
        assertThat(result.getMessage()).contains("invalid_api_key", "Incorrect API key provided");
    }

    @Test
    void testTextModelConnectionDoesNotBlockSubmittedProfileWhenWorkspaceFallbackFails() {
        ModelProfileTestForm profile = new ModelProfileTestForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("sk-secret-789");
        ModelConnectionTestForm form = new ModelConnectionTestForm();
        form.setType("llm");
        form.setProfileId(profile.getId());
        form.setProfile(profile);
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        when(workspaceService.ensureDefaultWorkspaceId(77L, "tester")).thenThrow(new BusinessException(Code.PARAM_VERIFY_FAILED));
        ModelProfileService modelProfileService = mock(ModelProfileService.class);
        when(modelProfileService.resolveTestTextProfilePayload(nullable(Long.class), any()))
                .thenReturn(resolvedProfile("llm-openai", "sk-secret-789"));
        TextModelConnectionProbeClient probeService = textModelConnectionProbeClient();

        ModelConnectionTestVO result = new ModelConnectionTestService(
                null,
                workspaceService,
                modelProfileService,
                null,
                probeService
        ).testTextModelConnection(user(), form);

        assertThat(result.getOk()).isTrue();
        assertThat(result.getMessage()).contains("测试成功", "ms");
        assertThat(result.getProviderResponse()).isBlank();
    }

    @Test
    void testTextModelConnectionLoadsCurrentUserRefById() {
        ModelProfileTestForm profile = new ModelProfileTestForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("");
        ModelConnectionTestForm form = new ModelConnectionTestForm();
        form.setType("llm");
        form.setProfileId(profile.getId());
        form.setProfile(profile);

        UserService userService = mock(UserService.class);
        when(userService.requireUserRef(77L)).thenReturn(user());

        ModelConnectionTestVO result = new ModelConnectionTestService(userService, workspaceService(), modelProfileService(resolvedProfile("llm-openai", "")), null, textModelConnectionProbeClient()).testTextModelConnection(77L, form);

        assertThat(result.getOk()).isFalse();
        assertThat(result.getMessage()).contains("API Key");
        assertThat(result.getProfile().getId()).isEqualTo("llm-openai");
        verify(userService).requireUserRef(77L);
    }

    private ModelConnectionTestService service(ObjectNode resolvedProfile) {
        return new ModelConnectionTestService(null, workspaceService(), modelProfileService(resolvedProfile), null, textModelConnectionProbeClient());
    }

    private ModelProfileService modelProfileService(ObjectNode resolvedProfile) {
        ModelProfileService modelProfileService = mock(ModelProfileService.class);
        when(modelProfileService.resolveTestTextProfilePayload(anyLong(), any())).thenReturn(resolvedProfile);
        return modelProfileService;
    }

    private ObjectNode resolvedProfile(String id, String apiKey) {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", id);
        profile.put("name", "OpenAI");
        profile.put("provider", "openai");
        profile.put("base_url", "https://api.openai.com/v1");
        profile.put("model", "gpt-4.1-mini");
        profile.put("api_key", apiKey);
        return profile;
    }

    private WorkspaceService workspaceService() {
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        when(workspaceService.ensureDefaultWorkspaceId(77L, "tester")).thenReturn(100L);
        return workspaceService;
    }

    private TextModelConnectionProbeClient textModelConnectionProbeClient() {
        TextModelConnectionProbeClient service = mock(TextModelConnectionProbeClient.class);
        when(service.probe(any(TextModelConnectionProbeRequestDTO.class)))
                .thenReturn(new TextModelConnectionProbeResultDTO(true, 200, "https://api.openai.com/v1/chat/completions", "{\"id\":\"chatcmpl-test\"}", 0, "{\"id\":\"chatcmpl-test\"}"));
        return service;
    }

    private UserRefDTO user() {
        return new UserRefDTO(77L, "tester", "user", false);
    }
}
