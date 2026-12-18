package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.model.form.*;
import com.pip.studio.module.content.service.production.ImageProductionRetryService;
import com.pip.studio.module.execution.model.dto.*;
import com.pip.studio.module.execution.service.*;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 原输入确认和唯一 Job 仍成立；自带模型不读取、创建或结算平台预算。 */
class WorkspaceGenerationFlowTest {
    @Test void originalRequestReplaysAndStartCreatesOneJobWithoutPlatformWallet() throws Exception {
        try (var f = new ContentProductionFixtures()) {
            var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
            var versions = mock(CreativeBriefVersionService.class);
            var inputs = mock(CreativeGenerationInputService.class);
            var revisions = mock(ContentRevisionService.class);
            var commands = mock(CommandService.class);
            var jobs = mock(JobService.class);
            var quota = mock(CreationQuotaService.class);
            doCallRealMethod().when(commands).workspaceCreationPolicy(any());
            var owner = new CreativeGenerationService(versions, inputs, f.registry, mock(ImageProductionRetryService.class),
                    mock(ContentGenerationCandidateService.class), revisions, f.documents, commands, jobs, quota,
                    mock(WorkspaceService.class), mock(WorkspaceContextService.class), mock(PlatformTransactionManager.class),
                    f.mapper, f.validation.getValidator());
            var original = f.input("article");
            var model = new ModelSelectionPreviewDTO(CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE,
                    21L, 3L, "a".repeat(64), "模型", "model", ModelConnectionProtocolEnum.TEXT_OPENAI,
                    ModelSelectionReasonEnum.CONFIGURED, "", null, null);
            var oldStep = original.textSteps().getFirst();
            var step = new CreativeFrozenInputDTO.TextStep(oldStep.stepKey(), oldStep.promptVersion(), oldStep.outputContract(),
                    null, null, null, new WorkspaceTextStepInputDTO(1, model, "system", "user", 0.85, 8192, 240));
            var frozen = new CreativeFrozenInputDTO(3, 11L, 42L, 3L, original.input(), null, original.requirements(),
                    null, null, List.of(step), List.of(), null, f.article.descriptor().ref());
            var version = new CreativeBriefVersionDTO(51L, 1L, 4L, new CreativeBriefPreparationDTO(frozen, "b".repeat(64)));
            when(versions.detail(context, 51L)).thenReturn(version);
            var savedCommand = new AtomicReference<CommandRefDTO>();
            var savedJob = new AtomicReference<JobRefDTO>();
            when(commands.lockCreationRequest(context, "workspace-123")).thenAnswer(call -> savedCommand.get());
            when(commands.createConfirmedWorkspaceCreationRef(eq(context), isNull(), eq("workspace-123"), anyString(), any()))
                    .thenAnswer(call -> {
                        var command = command(call.getArgument(3), JsonPayloads.toJsonString((Object) call.getArgument(4)), "awaitingConfirmation");
                        savedCommand.set(command);
                        return command;
                    });
            when(commands.requireCommandRef(11L, 61L)).thenAnswer(call -> savedCommand.get());
            when(commands.approveCreation(eq(context), eq(61L), anyString())).thenAnswer(call -> {
                var current = savedCommand.get();
                var approved = command(current.requestJson(), current.policySnapshotJson(), "approved");
                savedCommand.set(approved);
                return approved;
            });
            when(jobs.findConfirmedJobRef(context, 61L)).thenAnswer(call -> savedJob.get());
            when(jobs.createConfirmedJobRef(eq(context), any())).thenAnswer(call -> {
                ConfirmedJobIntentDTO intent = call.getArgument(1);
                assertThat(intent.maxAttempts()).isEqualTo(2);
                var job = new JobRefDTO(71L, 11L, 61L, null, "confirmed:61", "trace", 12L, null, null,
                        intent.jobType(), "queued", "{}", "{}", "等待", 0, intent.maxAttempts(), 900, false, null, null, null);
                savedJob.set(job);
                return job;
            });
            var form = new CreativeGenerationPrepareForm(11L, 51L, "b".repeat(64), 81L, 1L, 91L, 1L,
                    "c".repeat(64), "workspace-123");
            var prepared = owner.prepare(context, form);
            assertThat(owner.prepare(context, form)).isEqualTo(prepared);
            assertThat(prepared.policy()).isNull();
            assertThat(prepared.quota()).isNull();
            var start = new CreativeGenerationStartForm(11L, 61L, prepared.workspacePolicy().scopeHash());
            assertThat(owner.start(context, start).job().jobId()).isEqualTo(71L);
            assertThat(owner.start(context, start).job().jobId()).isEqualTo(71L);
            var outcome = new CreativeGenerationOutcomeDTO(81L, 92L, "d".repeat(64), null);
            ObjectNode completed = f.mapper.valueToTree(outcome);
            completed.putObject("workspaceCalls").putObject("article.compose").put("status", "returned");
            String type = savedJob.get().type();
            savedJob.set(completedJob(type, completed.toString()));
            assertThat(owner.detail(context, 61L).outcome()).isEqualTo(outcome);
            assertThat(owner.detail(context, 61L).job().outputJson()).isEqualTo(completed.toString());
            for (String invalid : List.of(completed.deepCopy().put("unknown", 1).toString(),
                    completed.deepCopy().put("contentItemId", 82).toString(),
                    completed.deepCopy().put("workspaceCalls", false).toString(),
                    completed.toString().replaceFirst("\\{", "{\"candidateBodyId\":93,"),
                    completed + " {}")) {
                savedJob.set(completedJob(type, invalid));
                assertThatThrownBy(() -> owner.detail(context, 61L)).isInstanceOf(BusinessException.class);
            }
            verify(jobs, times(1)).createConfirmedJobRef(eq(context), any());
            verify(commands, never()).attachCreationBudget(any(), any(), any());
            verifyNoInteractions(quota);
        }
    }

    private JobRefDTO completedJob(String type, String output) {
        return new JobRefDTO(71L, 11L, 61L, null, "confirmed:61", "trace", 12L, null, null,
                type, "completed", "{}", output, "候选已保存", 1, 2, 900, false, null, null, null);
    }

    private CommandRefDTO command(String request, String policy, String status) {
        return new CommandRefDTO(61L, 11L, 12L, null, ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue(), "test",
                "workspace-123", status, true, "high", status.equals("approved") ? LocalDateTime.now() : null,
                request, null, policy, null, null, null, null, "trace", null, null, null);
    }
}
