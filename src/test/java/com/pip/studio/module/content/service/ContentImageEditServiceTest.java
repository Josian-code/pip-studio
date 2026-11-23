package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.service.ManagedImageModelInvocationService;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.ai.service.WorkspaceImageModelInvocationService;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageReceiptDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageStepRecordDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSnapshotDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.mapper.TbContentImageEditCandidateMapper;
import com.pip.studio.module.content.model.dto.ContentImageEditCandidateDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditIntentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditReferenceDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallEvidenceDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 单图编辑取消由原Job与费用Owner收尾；不接触真实模型或数据库。 */
@ExtendWith(MockitoExtension.class)
class ContentImageEditServiceTest {
    @Mock private ContentImageEditInputService inputs;
    @Mock private ContentRevisionService revisions;
    @Mock private ContentImageSelectionPatchService patches;
    @Mock private TbContentImageEditCandidateMapper candidates;
    @Mock private ManagedImageStepQuoteService quotes;
    @Mock private ManagedImageModelInvocationService models;
    @Mock private WorkspaceImageModelInvocationService workspaceModels;
    @Mock private ImmutableImageService images;
    @Mock private CommandService commands;
    @Mock private JobService jobs;
    @Mock private CreationQuotaService quota;
    @Mock private WorkspaceService workspaces;
    @Mock private WorkspaceContextService contexts;
    @Mock private PlatformTransactionManager transactionManager;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private ContentImageEditService service;

    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();

    @Test
    void replayOfTheOriginalRequestDoesNotCaptureReferenceRequoteOrCreateAnotherCommand() {
        var intent = new ContentImageEditIntentDTO(11L, null, "原图片要求", 1024, 1024,
                false, "00000000-0000-0000-0000-000000000001");
        var frozenInput = new ContentImageEditFrozenInputDTO(1, 11L, 21L, 41L, 2L, 3L,
                "a".repeat(64), null, null, "原图片要求", 1024, 1024, false, null,
                "b".repeat(64), BigDecimal.TEN);
        var frozen = new ContentImageEditInputSnapshotDTO(71L, intent.requestId(), "c".repeat(64),
                "d".repeat(64), 81L, frozenInput);
        var reference = ContentImageEditReferenceDTO.from(frozen);
        var policy = new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN,
                DigestUtil.sha256Hex(JsonPayloads.toJsonString(reference)));
        var command = new CommandRefDTO(81L, 11L, 12L, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType(), "test", intent.requestId(),
                "awaitingConfirmation", true, "high", null, JsonPayloads.toJsonString(reference), null,
                JsonPayloads.toJsonString(policy), 0L, null, null, null, "trace", null, null, null);
        when(inputs.available(context)).thenReturn(true);
        when(inputs.requestHash(context, intent)).thenReturn(frozen.requestHash());
        when(inputs.findByRequest(context, intent.requestId())).thenReturn(frozen);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);

        var first = service.prepare(context, intent);
        var replay = service.prepare(context, intent);

        assertThat(replay).isEqualTo(first);
        assertThat(first.command().commandId()).isEqualTo(81L);
        assertThat(first.quota()).isNull();
        verify(inputs, never()).compile(any(), any());
        verify(inputs, never()).freezeAndBind(any(), any(), any());
        verifyNoInteractions(revisions, patches, quotes, models, images, quota);
        verify(commands, never()).createConfirmedImageEditRef(any(), any());
    }

    @Test
    void settledAssetCompletesTheOriginalLocalCandidateWithoutCallingTheModelAgain() {
        var lease = localRecoveryFixture();
        var candidate = new ContentImageEditCandidateDTO(104L, 71L, 83L, 105L,
                "d".repeat(64), null, null);
        when(revisions.appendImageEditCandidate(any(), any(), any(), any())).thenReturn(candidate);

        assertThat(service.recoverJob(11L, 83L)).isTrue();

        verify(jobs).claimImageEditLocalRecovery(11L, 83L, 81L);
        verify(revisions).appendImageEditCandidate(context, lease, frozenForRecovery(),
                new ImmutableImageRefDTO(1, 105L, 11L, "original.png", "image/png", 512,
                        1024, 1024, "f".repeat(64)));
        verify(jobs).storeImageEditArtifact(lease, 104L, 105L, "d".repeat(64));
        verify(quota).finishGenerationBudget(11L, 83L);
        verifyNoInteractions(models);
    }

    @Test
    void failedLocalCandidateWriteRetainsTheSettledAssetAndDoesNotDispatchAgain() {
        localRecoveryFixture();
        when(revisions.appendImageEditCandidate(any(), any(), any(), any()))
                .thenThrow(new BusinessException(com.pip.studio.common.code.Code.CONTENT_REVISION_CONFLICT));

        assertThat(service.recoverJob(11L, 83L)).isTrue();

        verify(jobs, never()).storeImageEditArtifact(any(), any(), any(), any());
        verify(jobs, never()).finishLeasedJob(any(), any(), any(), any());
        verify(quota, never()).finishGenerationBudget(11L, 83L);
        verifyNoInteractions(models);
    }

    @Test
    void queuedCancellationClosesOnlyTheOriginalBudget() {
        when(jobs.findJobRef(83L)).thenReturn(job("queued", false));
        when(jobs.cancelConfirmedJob(context, 83L)).thenReturn(job("canceled", true));

        assertThat(service.cancelJob(context, 83L).status()).isEqualTo("canceled");
        verify(quota).finishGenerationBudget(11L, 83L);
        verifyNoInteractions(models, images, revisions);
    }

    @Test
    void runningCancellationKeepsTheBudgetForTheOriginalImageReceipt() {
        when(jobs.findJobRef(83L)).thenReturn(job("running", false));
        when(jobs.cancelConfirmedJob(context, 83L)).thenReturn(job("running", true));

        assertThat(service.cancelJob(context, 83L).cancelRequested()).isTrue();
        verify(quota, never()).finishGenerationBudget(11L, 83L);
        verifyNoInteractions(models, images, revisions);
    }

    @Test
    void unrelatedJobCannotBeCanceledAsAnImageEdit() {
        when(jobs.findJobRef(83L)).thenReturn(new JobRefDTO(83L, 11L, 81L, null,
                "confirmed:81", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.IMAGE.getValue(), "queued",
                "{}", "{}", "", 0, 1, 300, false, null, null, null));

        assertThatThrownBy(() -> service.cancelJob(context, 83L)).isInstanceOf(BusinessException.class);
        verify(jobs, never()).cancelConfirmedJob(context, 83L);
        verifyNoInteractions(quota, models, images);
    }

    private JobRefDTO job(String status, boolean cancelRequested) {
        return new JobRefDTO(83L, 11L, 81L, null, "confirmed:81", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), status, "{}", "{}", "",
                1, 1, 300, cancelRequested, null, null, null);
    }

    private ContentImageEditInputSnapshotDTO frozenForRecovery() {
        var step = new ManagedImageStepInputDTO(1, 51L, "e".repeat(64), "原图片要求", "1024x1024");
        var input = new ContentImageEditFrozenInputDTO(1, 11L, 21L, 41L, 2L, 3L,
                "a".repeat(64), null, null, "原图片要求", 1024, 1024, false, step,
                "b".repeat(64), BigDecimal.TEN);
        return new ContentImageEditInputSnapshotDTO(71L, "00000000-0000-0000-0000-000000000001",
                "c".repeat(64), "d".repeat(64), 81L, input);
    }

    private JobExecutionLeaseDTO localRecoveryFixture() {
        var frozen = frozenForRecovery();
        var reference = ContentImageEditReferenceDTO.from(frozen);
        var policy = new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN,
                DigestUtil.sha256Hex(JsonPayloads.toJsonString(reference)));
        var command = new CommandRefDTO(81L, 11L, 12L, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType(), "test", frozen.requestId(),
                "approved", true, "high", LocalDateTime.now(), JsonPayloads.toJsonString(reference), null,
                JsonPayloads.toJsonString(policy), 77L, null, null, null, "trace", null, null, null);
        var running = job("running", false);
        var lease = new JobExecutionLeaseDTO(83L, 11L, 81L, 12L, null,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), "local-worker", "lease-token", "trace");
        var evidence = new ManagedImageCallEvidenceDTO(ModelCallObservationStatusEnum.RETURNED,
                "e".repeat(64), "f".repeat(64), 512, true);
        var receipt = new QuotaImageReceiptDTO(51L, "e".repeat(64), frozen.input().imageInputHash(),
                evidence, 105L, "f".repeat(64), null);
        var record = new QuotaImageStepRecordDTO(new QuotaStepSnapshotDTO(91L, 77L, 83L,
                ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, BigDecimal.TEN, BigDecimal.ONE, QuotaStepStatusEnum.SETTLED),
                frozen.input().imageInputHash(), receipt);
        var image = new ImmutableImageRefDTO(1, 105L, 11L, "original.png", "image/png", 512,
                1024, 1024, "f".repeat(64));
        when(jobs.findJobRef(83L)).thenReturn(running);
        when(contexts.resolveExecution(11L, 12L, "job", "trace", WorkspacePermissionEnum.CONTENT_READ)).thenReturn(context);
        when(contexts.resolveExecution(11L, 12L, "job", "trace", WorkspacePermissionEnum.CONTENT_WRITE)).thenReturn(context);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(inputs.findByRequest(context, frozen.requestId())).thenReturn(frozen);
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(running);
        when(quota.imageSteps(context, 77L, 83L, List.of(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)))
                .thenReturn(List.of(record));
        when(quota.imageStep(lease, 77L, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)).thenReturn(record);
        when(images.reference(context, 105L)).thenReturn(image);
        when(jobs.claimImageEditLocalRecovery(11L, 83L, 81L)).thenReturn(lease);
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(
                invocation -> new SimpleTransactionStatus());
        return lease;
    }
}
