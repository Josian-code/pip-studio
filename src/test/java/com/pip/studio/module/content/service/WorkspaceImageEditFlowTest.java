package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceImageStepInputDTO;
import com.pip.studio.module.ai.service.*;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.mapper.TbContentImageEditCandidateMapper;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.execution.model.dto.*;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 用户模型仍走原确认、Job和候选，不制造平台额度或改写原稿。 */
class WorkspaceImageEditFlowTest {
    @Test void startsExactlyOneWorkspaceJobWithoutManagedQuoteReservationOrFallback() {
        var f = new Fixture("awaitingConfirmation");
        when(f.inputs.available(f.context)).thenReturn(true);
        when(f.jobs.findConfirmedJobRef(f.context, 81L)).thenReturn(null, f.job);
        var base = new ContentRevisionDTO(21L, 41L, 11L, null, null, 1, 3L,
                ContentRevisionStatusEnum.WORKING, "a".repeat(64), null, null, null, f.input.document(), null);
        when(f.revisions.lockImageEditBase(eq(f.context), any())).thenReturn(new ContentImageEditBaselineDTO(11L, 2L, base, null));

        var result = f.service.start(f.context, 81L, f.policy.scopeHash());

        assertThat(result.workspacePolicy()).isEqualTo(f.policy);
        assertThat(result.policy()).isNull();
        assertThat(result.quota()).isNull();
        verify(f.workspaceModels).verify(f.context, f.input.workspaceImageInput());
        verify(f.commands).approveCreation(f.context, 81L, f.policy.scopeHash());
        verify(f.jobs).createConfirmedJobRef(eq(f.context), argThat(intent -> intent.maxAttempts() == 1
                && BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(intent.jobType())));
        verifyNoInteractions(f.quotes, f.quota, f.models);
        verify(f.commands, never()).attachCreationBudget(any(), any(), any());
    }

    @Test void usesTheOriginalCandidateAndJobArtifactAfterWorkspaceImageReturns() {
        var f = new Fixture("approved");
        when(f.jobs.findConfirmedJobRef(f.context, 81L)).thenReturn(f.job);
        when(f.workspaceModels.invoke(f.context, f.lease, f.input.workspaceImageInput(), true)).thenReturn(f.image);
        var candidate = new ContentImageEditCandidateDTO(104L, 71L, 83L, 105L, "e".repeat(64), null, null);
        when(f.revisions.appendImageEditCandidate(f.context, f.lease, f.frozen, f.image)).thenReturn(candidate);

        f.service.execute(f.lease);

        verify(f.revisions).appendImageEditCandidate(f.context, f.lease, f.frozen, f.image);
        verify(f.jobs).storeImageEditArtifact(f.lease, 104L, 105L, "e".repeat(64));
        verify(f.jobs).finishLeasedJob(eq(f.lease), eq(JobCompletionStatusEnum.COMPLETED), any(), any());
        verify(f.commands).completeConfirmedAction(eq(f.context), eq(81L), any());
        verifyNoInteractions(f.quotes, f.quota, f.models);
    }

    @Test void archivedWorkspaceImageRecoversOnlyItsLocalCandidate() {
        var f = new Fixture("approved");
        when(f.jobs.findJobRef(83L)).thenReturn(f.job);
        when(f.jobs.findConfirmedJobRef(f.context, 81L)).thenReturn(f.job);
        when(f.contexts.resolveExecution(11L, 12L, "job", "trace", WorkspacePermissionEnum.CONTENT_READ)).thenReturn(f.context);
        when(f.workspaceModels.recorded(f.context, f.job, f.input.workspaceImageInput())).thenReturn(f.image);
        when(f.jobs.claimImageEditLocalRecovery(11L, 83L, 81L)).thenReturn(f.lease);
        when(f.workspaceModels.invoke(f.context, f.lease, f.input.workspaceImageInput(), false)).thenReturn(f.image);
        when(f.revisions.appendImageEditCandidate(f.context, f.lease, f.frozen, f.image)).thenReturn(
                new ContentImageEditCandidateDTO(104L, 71L, 83L, 105L, "e".repeat(64), null, null));

        assertThat(f.service.recoverJob(11L, 83L)).isTrue();
        verify(f.workspaceModels).invoke(f.context, f.lease, f.input.workspaceImageInput(), false);
        verify(f.workspaceModels, never()).invoke(any(), any(), any(), eq(true));
        verifyNoInteractions(f.quotes, f.quota, f.models);
    }

    @Test void invalidReturnedImageFailsWithoutLeavingTheJobInAnEndlessRecoveryLoop() {
        var f = new Fixture("approved");
        when(f.jobs.findJobRef(83L)).thenReturn(f.job);
        when(f.jobs.findConfirmedJobRef(f.context, 81L)).thenReturn(f.job);
        when(f.workspaceModels.invoke(f.context, f.lease, f.input.workspaceImageInput(), true))
                .thenThrow(new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID));
        when(f.workspaceModels.recorded(f.context, f.job, f.input.workspaceImageInput()))
                .thenThrow(new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID));

        f.service.execute(f.lease);

        verify(f.jobs).failLeasedAction(f.lease, Code.MATERIAL_IMAGE_DATA_INVALID);
        verify(f.revisions, never()).appendImageEditCandidate(any(), any(), any(), any());
        verifyNoInteractions(f.quotes, f.quota, f.models);
    }

    @Test void invalidArchivedImageCannotKeepAnExpiredJobAlive() {
        var f = new Fixture("approved");
        when(f.jobs.findJobRef(83L)).thenReturn(f.job);
        when(f.jobs.findConfirmedJobRef(f.context, 81L)).thenReturn(f.job);
        when(f.contexts.resolveExecution(11L, 12L, "job", "trace", WorkspacePermissionEnum.CONTENT_READ)).thenReturn(f.context);
        when(f.workspaceModels.recorded(f.context, f.job, f.input.workspaceImageInput()))
                .thenThrow(new BusinessException(Code.JOB_ARTIFACT_INVALID));
        when(f.jobs.recoverConfirmedJob(11L, 83L)).thenReturn(true);

        assertThat(f.service.recoverJob(11L, 83L)).isTrue();

        verify(f.jobs).recoverConfirmedJob(11L, 83L);
        verify(f.jobs, never()).claimImageEditLocalRecovery(any(), any(), any());
        verify(f.workspaceModels, never()).invoke(any(), any(), any(), anyBoolean());
        verifyNoInteractions(f.quotes, f.quota, f.models);
    }

    private static final class Fixture {
        final ContentImageEditInputService inputs = mock(ContentImageEditInputService.class);
        final ContentRevisionService revisions = mock(ContentRevisionService.class);
        final ContentImageSelectionPatchService patches = mock(ContentImageSelectionPatchService.class);
        final TbContentImageEditCandidateMapper candidates = mock(TbContentImageEditCandidateMapper.class);
        final ManagedImageStepQuoteService quotes = mock(ManagedImageStepQuoteService.class);
        final ManagedImageModelInvocationService models = mock(ManagedImageModelInvocationService.class);
        final WorkspaceImageModelInvocationService workspaceModels = mock(WorkspaceImageModelInvocationService.class);
        final ImmutableImageService images = mock(ImmutableImageService.class);
        final CommandService commands = mock(CommandService.class);
        final JobService jobs = mock(JobService.class);
        final CreationQuotaService quota = mock(CreationQuotaService.class);
        final WorkspaceService workspaces = mock(WorkspaceService.class);
        final WorkspaceContextService contexts = mock(WorkspaceContextService.class);
        final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        final ContentImageEditService service = new ContentImageEditService(inputs, revisions, patches, candidates, quotes,
                models, workspaceModels, images, commands, jobs, quota, workspaces, contexts, transactions, new ObjectMapper());
        final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
        final ContentImageEditFrozenInputDTO input = new ContentImageEditFrozenInputDTO(2, 11L, 21L, 41L, 2L, 3L,
                "a".repeat(64), null, null, "一张图片", 1024, 1024, false, null, "b".repeat(64), null,
                new WorkspaceImageStepInputDTO(1, new ModelSelectionPreviewDTO(CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE,
                        31L, 3L, "c".repeat(64), "用户图片模型", "model", ModelConnectionProtocolEnum.IMAGE_OPENAI,
                        ModelSelectionReasonEnum.CONFIGURED, "", null, null), "一张图片", "1024x1024"));
        final ContentImageEditInputSnapshotDTO frozen = new ContentImageEditInputSnapshotDTO(71L,
                "00000000-0000-0000-0000-000000000001", "d".repeat(64), "e".repeat(64), 81L, input);
        final String request = JsonPayloads.toJsonString(ContentImageEditReferenceDTO.from(frozen));
        final WorkspaceCreationPolicyDTO policy = new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, DigestUtil.sha256Hex(request));
        final JobRefDTO job = new JobRefDTO(83L, 11L, 81L, null, "confirmed:81", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), "running", "{}", "{}", "", 1, 1, 900, false, null, null, null);
        final JobExecutionLeaseDTO lease = new JobExecutionLeaseDTO(83L, 11L, 81L, 12L, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), "worker", "token", "trace");
        final ImmutableImageRefDTO image = new ImmutableImageRefDTO(1, 105L, 11L, "image.png", "image/png", 512L, 1024, 1024, "f".repeat(64));
        Fixture(String status) {
            var command = new CommandRefDTO(81L, 11L, 12L, null, BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType(), "test",
                    frozen.requestId(), status, true, "high", "approved".equals(status) ? LocalDateTime.now() : null,
                    request, null, JsonPayloads.toJsonString(policy), null, null, null, null, "trace", null, null, null);
            when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
            when(commands.workspaceCreationPolicy(command)).thenReturn(policy);
            when(inputs.findByRequest(context, frozen.requestId())).thenReturn(frozen);
            when(contexts.resolveExecution(11L, 12L, "job", "trace", WorkspacePermissionEnum.CONTENT_WRITE)).thenReturn(context);
            when(transactions.getTransaction(any(TransactionDefinition.class))).thenAnswer(call -> new SimpleTransactionStatus());
        }
    }
}
