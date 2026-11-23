package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 真实冻结身份与调用顺序，不使用模型、账户或数据库。 */
class WorkspaceTextModelInvocationServiceTest {
    private final CreationModelSelectionService selections = mock(CreationModelSelectionService.class);
    private final TextModelRuntimeService runtime = mock(TextModelRuntimeService.class);
    private final JobService jobs = mock(JobService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final JobExecutionLeaseDTO lease = new JobExecutionLeaseDTO(81L, 11L, 71L, 12L, null, "article_generate", "worker", "token", "trace");

    @Test void originalProfileAndDispatchAreRequiredBeforeTheSingleProviderCall() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new WorkspaceTextModelInvocationService(selections, runtime, jobs, new ObjectMapper(), validation.getValidator());
            var input = input(3L);
            when(selections.preview(context, CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE, 21L))
                    .thenReturn(input.model());
            var result = new TextModelInvocationDTO("openai", "正文", null);
            when(runtime.invokeFrozenText(context, input)).thenReturn(result);
            assertThat(service.invoke(context, lease, "article.compose", input)).isSameAs(result);
            var order = inOrder(jobs, runtime);
            order.verify(jobs).beginWorkspaceTextCall(lease, "article.compose", service.inputHash(input));
            order.verify(runtime).invokeFrozenText(context, input);
            order.verify(jobs).completeWorkspaceTextCall(eq(lease), eq("article.compose"), eq(service.inputHash(input)), any());
            verifyNoMoreInteractions(runtime);
        }
    }

    @Test void changedConfigurationAndReplayedDispatchNeverReachTheProvider() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new WorkspaceTextModelInvocationService(selections, runtime, jobs, new ObjectMapper(), validation.getValidator());
            var input = input(3L);
            when(selections.preview(context, CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE, 21L))
                    .thenReturn(input(4L).model());
            assertThatThrownBy(() -> service.invoke(context, lease, "article.compose", input)).isInstanceOf(BusinessException.class);
            verifyNoInteractions(runtime, jobs);
            when(selections.preview(context, CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE, 21L))
                    .thenReturn(input.model());
            doThrow(new BusinessException(com.pip.studio.common.code.Code.CREATIVE_GENERATION_INTERRUPTED))
                    .when(jobs).beginWorkspaceTextCall(lease, "article.compose", service.inputHash(input));
            assertThatThrownBy(() -> service.invoke(context, lease, "article.compose", input)).isInstanceOf(BusinessException.class);
            verifyNoInteractions(runtime);
        }
    }

    static WorkspaceTextStepInputDTO input(Long version) {
        return new WorkspaceTextStepInputDTO(1, new ModelSelectionPreviewDTO(CreationModelRoleEnum.EXECUTOR,
                CreationModelSourceEnum.WORKSPACE, 21L, version, "a".repeat(64), "用户模型", "model",
                ModelConnectionProtocolEnum.TEXT_OPENAI, ModelSelectionReasonEnum.CONFIGURED, "", null, null),
                "system", "user", 0.85, 8192, 240);
    }

    @Test void optionalSearchPreservesOldFrozenBytesAndChangesNewInvocationHash() throws Exception {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var mapper = new ObjectMapper();
            var service = new WorkspaceTextModelInvocationService(selections, runtime, jobs, mapper, validation.getValidator());
            var old = input(3L);
            String json = com.pip.studio.common.util.JsonPayloads.toJsonString(old);
            assertThat(json).doesNotContain("webSearch");
            assertThat(service.inputHash(mapper.readValue(json, WorkspaceTextStepInputDTO.class))).isEqualTo(service.inputHash(old));
            var search = new WorkspaceTextStepInputDTO(old.schemaVersion(), old.model(), old.systemPrompt(), old.userPrompt(),
                    old.temperature(), old.maxOutputTokens(), old.timeoutSeconds(), true);
            assertThat(service.inputHash(search)).isNotEqualTo(service.inputHash(old));
        }
    }
}
