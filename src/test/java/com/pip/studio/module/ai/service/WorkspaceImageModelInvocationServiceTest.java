package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 校验原配置和派发顺序；不调用真实供应商、素材存储或数据库。 */
class WorkspaceImageModelInvocationServiceTest {
    private final CreationModelSelectionService selections = mock(CreationModelSelectionService.class);
    private final ImageModelRuntimeService runtime = mock(ImageModelRuntimeService.class);
    private final ImmutableImageService images = mock(ImmutableImageService.class);
    private final JobService jobs = mock(JobService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final JobExecutionLeaseDTO lease = new JobExecutionLeaseDTO(81L, 11L, 71L, 12L, null,
            BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), "worker", "token", "trace");
    private final ImmutableImageRefDTO image = new ImmutableImageRefDTO(1, 91L, 11L, "image.png", "image/png", 32L,
            1024, 1024, "c".repeat(64));

    @Test void exactConfigurationAndDurableDispatchPrecedeTheExistingProviderAndImageOwners() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new WorkspaceImageModelInvocationService(selections, runtime, images, jobs, validation.getValidator());
            var input = input(3L);
            when(jobs.findJobRef(81L)).thenReturn(job("{}"));
            when(selections.preview(context, CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE, 21L)).thenReturn(input.model());
            byte[] bytes = {1, 2, 3};
            when(runtime.invokeFrozenImage(context, input)).thenReturn(bytes);
            when(images.ingestGenerated(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, bytes)).thenReturn(image);

            assertThat(service.invoke(context, lease, input, true)).isEqualTo(image);
            var order = inOrder(jobs, runtime, images);
            order.verify(jobs).beginWorkspaceImageCall(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, service.inputHash(input));
            order.verify(runtime).invokeFrozenImage(context, input);
            order.verify(images).ingestGenerated(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, bytes);
            order.verify(jobs).completeWorkspaceImageCall(eq(lease), eq(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY),
                    eq(service.inputHash(input)), argThat(evidence -> "91".equals(evidence.path("assetId").asText())
                            && image.checksum().equals(evidence.path("checksum").asText())));
            verifyNoMoreInteractions(runtime);
        }
    }

    @Test void configurationChangesAndUnknownDispatchNeverReachTheProvider() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new WorkspaceImageModelInvocationService(selections, runtime, images, jobs, validation.getValidator());
            var input = input(3L);
            when(jobs.findJobRef(81L)).thenReturn(job("{}"));
            when(selections.preview(context, CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE, 21L)).thenReturn(input(4L).model());
            assertThatThrownBy(() -> service.invoke(context, lease, input, true)).isInstanceOf(BusinessException.class);
            verify(jobs, never()).beginWorkspaceImageCall(any(), any(), any());
            when(selections.preview(context, CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE, 21L)).thenReturn(input.model());
            doThrow(new BusinessException(Code.CREATIVE_GENERATION_INTERRUPTED)).when(jobs)
                    .beginWorkspaceImageCall(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, service.inputHash(input));
            assertThatThrownBy(() -> service.invoke(context, lease, input, true)).isInstanceOf(BusinessException.class);
            verifyNoInteractions(runtime);
        }
    }

    @Test void alreadyArchivedImageCompletesItsReceiptWithoutReadingCurrentConfigOrCallingAgain() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new WorkspaceImageModelInvocationService(selections, runtime, images, jobs, validation.getValidator());
            var input = input(3L);
            var output = JsonPayloads.objectNode();
            output.putObject("workspaceCalls").putObject(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)
                    .put("inputHash", service.inputHash(input)).put("status", "dispatched");
            when(jobs.findJobRef(81L)).thenReturn(job(output.toString()));
            when(images.recoverGenerated(context, 81L, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)).thenReturn(image);

            assertThat(service.invoke(context, lease, input, false)).isEqualTo(image);
            verify(jobs).completeWorkspaceImageCall(eq(lease), eq(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY),
                    eq(service.inputHash(input)), any());
            verify(jobs, never()).beginWorkspaceImageCall(any(), any(), any());
            verifyNoInteractions(runtime, selections);
        }
    }

    @Test void recoveryWithoutAnArchivedImageCannotStartANewProviderCall() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new WorkspaceImageModelInvocationService(selections, runtime, images, jobs, validation.getValidator());
            when(jobs.findJobRef(81L)).thenReturn(job("{}"));
            assertThatThrownBy(() -> service.invoke(context, lease, input(3L), false)).isInstanceOf(BusinessException.class);
            verifyNoInteractions(runtime, selections, images);
            verify(jobs, never()).beginWorkspaceImageCall(any(), any(), any());
        }
    }

    private JobRefDTO job(String output) {
        return new JobRefDTO(81L, 11L, 71L, null, "confirmed:71", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), "running", "{}", output, "", 1, 1, 900,
                false, null, null, null);
    }

    public static WorkspaceImageStepInputDTO input(Long version) {
        return new WorkspaceImageStepInputDTO(1, new ModelSelectionPreviewDTO(CreationModelRoleEnum.IMAGE,
                CreationModelSourceEnum.WORKSPACE, 21L, version, "a".repeat(64), "用户图片模型", "model",
                ModelConnectionProtocolEnum.IMAGE_OPENAI, ModelSelectionReasonEnum.CONFIGURED, "", null, null),
                "一张图片", "1024x1024");
    }
}
