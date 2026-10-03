package com.pip.studio.module.execution.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.content.model.dto.LegacyStickerPlanEvidenceDTO;
import com.pip.studio.module.content.service.LegacyContentMigrationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyCreationRecoveryServiceTest {
    @Mock TbCommandRequestMapper commandMapper;
    @Mock TbJobMapper jobMapper;
    @Mock WorkspaceService workspaceService;
    @Mock LegacyContentMigrationService legacyContentMigrationService;
    @Mock BillingService billingService;

    @Test
    void commandWithoutJobRemainsUnresolvedAndDoesNotReadPayload() throws Exception {
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(command(4L));
        when(jobMapper.listLegacyCreationJobs(2L, 3L, 4L, 21)).thenReturn(List.of());

        var result = service().recover(context(), 4L, null);

        assertThat(result.commandId()).isEqualTo("4");
        assertThat(result.jobs()).isEmpty();
        assertThat(result.hasMoreJobs()).isFalse();
        assertThat(new ObjectMapper().writeValueAsString(result)).doesNotContain("must-not-leak", "requestJson");
        verify(workspaceService).requirePermission(2L, 3L, WorkspacePermissionEnum.CONTENT_READ);
    }

    @Test
    void stickerPlanningWithoutJobCannotBeClassifiedAsUnexecuted() {
        var context = context();
        TbCommandRequest sticker = command(4L);
        sticker.setCommandType("content.generate_sticker_post");
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(sticker);
        when(legacyContentMigrationService.findStickerPlanEvidence(context, 4L, null, null))
                .thenReturn(new LegacyStickerPlanEvidenceDTO(null, 0));

        var result = service().recover(context, 4L, null);

        assertThat(result.commandType()).isEqualTo("content.generate_sticker_post");
        assertThat(result.jobs()).isEmpty();
        assertThat(result.stickerPlan().contentItemId()).isNull();
        assertThat(result.stickerPlan().usageRecordsAtLeast()).isZero();
        verify(jobMapper, never()).listLegacyCreationJobs(any(), any(), any(), any(Integer.class));
    }

    @Test
    void completedStickerPlanOnlyExposesBoundedEvidenceAndVerifiedItemId() throws Exception {
        var context = context();
        TbCommandRequest sticker = command(4L);
        sticker.setCommandType("content.generate_sticker_post");
        sticker.setStatus("succeeded");
        sticker.setActivePlatformAccountId(12L);
        sticker.setResultJson("{\"legacyStickerPlanPhase\":\"completed\",\"response\":{\"contentItemId\":19},\"secret\":\"must-not-leak\"}");
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(sticker);
        when(legacyContentMigrationService.findStickerPlanEvidence(context, 4L, 12L, 19L))
                .thenReturn(new LegacyStickerPlanEvidenceDTO(19L, 1));
        when(billingService.legacyStickerPlanUsageCountAtLeast(context, 4L)).thenReturn(2);

        var result = service().recover(context, 4L, null);

        assertThat(result.stickerPlan().contentItemId()).isEqualTo("19");
        assertThat(result.stickerPlan().contentCandidatesAtLeast()).isEqualTo(1);
        assertThat(result.stickerPlan().usageRecordsAtLeast()).isEqualTo(2);
        assertThat(result.stickerPlan().executionPhase()).isEqualTo("completed");
        assertThat(new ObjectMapper().writeValueAsString(result))
                .doesNotContain("must-not-leak", "requestJson", "resultJson", "model", "cost");
    }

    @Test
    void ambiguousStickerItemsNeverOfferAReviewLink() {
        var context = context();
        TbCommandRequest sticker = command(4L);
        sticker.setCommandType("content.generate_sticker_post");
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(sticker);
        when(legacyContentMigrationService.findStickerPlanEvidence(context, 4L, null, null))
                .thenReturn(new LegacyStickerPlanEvidenceDTO(null, 2));
        when(billingService.legacyStickerPlanUsageCountAtLeast(context, 4L)).thenReturn(1);

        var result = service().recover(context, 4L, null);

        assertThat(result.stickerPlan().contentItemId()).isNull();
        assertThat(result.stickerPlan().contentCandidatesAtLeast()).isEqualTo(2);
        assertThat(result.stickerPlan().usageRecordsAtLeast()).isEqualTo(1);
    }

    @Test
    void stickerImageExposesOnlyBoundedUsageAndExecutionPhase() throws Exception {
        var context = context();
        TbCommandRequest image = command(4L);
        image.setCommandType("content.generate_media");
        image.setRequestJson("{\"contentType\":\"stickerPost\",\"promptLength\":12,\"secret\":\"must-not-leak\"}");
        image.setResultJson("{\"legacyStickerImagePhase\":\"completed\","
                + "\"response\":{\"url\":\"https://example.com/private-image.png\"}}");
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(image);
        when(billingService.legacyStickerImageUsageCountAtLeast(context, 4L)).thenReturn(2);

        var result = service().recover(context, 4L, null);

        assertThat(result.jobs()).isEmpty();
        assertThat(result.stickerPlan()).isNull();
        assertThat(result.stickerImage().usageRecordsAtLeast()).isEqualTo(2);
        assertThat(result.stickerImage().executionPhase()).isEqualTo("completed");
        assertThat(new ObjectMapper().writeValueAsString(result))
                .doesNotContain("private-image.png", "must-not-leak", "promptLength", "resultJson");
    }

    @Test
    void unrelatedMediaCommandDoesNotClaimStickerImageUsage() {
        TbCommandRequest media = command(4L);
        media.setCommandType("content.generate_media");
        media.setRequestJson("{\"mediaType\":\"audio\"}");
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(media);

        var result = service().recover(context(), 4L, null);

        assertThat(result.stickerImage()).isNull();
        verify(billingService, never()).legacyStickerImageUsageCountAtLeast(any(), any());
    }

    @Test
    void exactJobMustBelongToRequestedCommand() {
        when(jobMapper.findLegacyCreationJob(2L, 3L, 8L)).thenReturn(job(8L, 5L));

        assertThatThrownBy(() -> service().recover(context(), 4L, 8L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.JOB_NOT_FOUND.getCode());
        verify(commandMapper, never()).findLegacyCreationCommand(any(), any(), any());
    }

    @Test
    void commandOfAnotherOperatorCannotBeUsedToRecoverJob() {
        when(jobMapper.findLegacyCreationJob(2L, 3L, 8L)).thenReturn(job(8L, 4L));

        assertThatThrownBy(() -> service().recover(context(), null, 8L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
        verify(commandMapper).findLegacyCreationCommand(2L, 3L, 4L);
    }

    @Test
    void explicitJobWithoutCommandReturnsOnlyItsStatus() {
        TbJob job = job(8L, null);
        job.setArticleId(13L);
        when(jobMapper.findLegacyCreationJob(2L, 3L, 8L)).thenReturn(job);

        var result = service().recover(context(), null, 8L);

        assertThat(result.commandId()).isNull();
        assertThat(result.jobs()).singleElement().satisfies(summary -> {
            assertThat(summary.jobId()).isEqualTo("8");
            assertThat(summary.legacyArticleId()).isEqualTo("13");
        });
        verify(commandMapper, never()).findLegacyCreationCommand(any(), any(), any());
    }

    @Test
    void stickerCommandCannotClaimAnArticleGenerationJob() {
        TbCommandRequest sticker = command(4L);
        sticker.setCommandType("content.generate_sticker_post");
        when(jobMapper.findLegacyCreationJob(2L, 3L, 8L)).thenReturn(job(8L, 4L));
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(sticker);

        assertThatThrownBy(() -> service().recover(context(), 4L, 8L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.JOB_NOT_FOUND.getCode());
        verify(jobMapper, never()).listLegacyCreationJobs(any(), any(), any(), any(Integer.class));
    }

    @Test
    void boundedCommandJobsNeverImplyThereAreNoOlderJobs() {
        when(commandMapper.findLegacyCreationCommand(2L, 3L, 4L)).thenReturn(command(4L));
        List<TbJob> jobs = new ArrayList<>();
        for (long id = 1; id <= 21; id++) jobs.add(job(id, 4L));
        when(jobMapper.listLegacyCreationJobs(2L, 3L, 4L, 21)).thenReturn(jobs);

        var result = service().recover(context(), 4L, null);

        assertThat(result.jobs()).hasSize(20);
        assertThat(result.hasMoreJobs()).isTrue();
    }

    @Test
    void invalidKeysDoNotQueryPersistence() {
        assertThatThrownBy(() -> service().recover(context(), null, null))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        verify(commandMapper, never()).findLegacyCreationCommand(any(), any(), any());
        verify(jobMapper, never()).findLegacyCreationJob(any(), any(), any());
    }

    @Test
    void revokedContentReadCannotProbeCommandOrJob() {
        when(workspaceService.requirePermission(2L, 3L, WorkspacePermissionEnum.CONTENT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().recover(context(), 4L, 8L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(commandMapper, never()).findLegacyCreationCommand(any(), any(), any());
        verify(jobMapper, never()).findLegacyCreationJob(any(), any(), any());
    }

    private LegacyCreationRecoveryService service() {
        return new LegacyCreationRecoveryService(commandMapper, jobMapper, workspaceService,
                legacyContentMigrationService, billingService);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(2L).operatorUserId(3L).build();
    }

    private TbCommandRequest command(Long id) {
        TbCommandRequest command = new TbCommandRequest();
        command.setId(id);
        command.setCommandType("content.generate_article");
        command.setStatus("approved");
        command.setRequestJson("{\"secret\":\"must-not-leak\"}");
        return command;
    }

    private TbJob job(Long id, Long commandId) {
        TbJob job = new TbJob();
        job.setId(id);
        job.setCommandId(commandId);
        job.setType("article_generate");
        job.setStatus("running");
        job.setInputJson("{\"secret\":\"must-not-leak\"}");
        return job;
    }
}
