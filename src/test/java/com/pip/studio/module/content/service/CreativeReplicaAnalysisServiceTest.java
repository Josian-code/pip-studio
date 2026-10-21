package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisFrozenDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisInputDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisCandidateDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeReplicaAnalysisAdoptForm;
import com.pip.studio.module.content.entity.TbCreativeReplicaAnalysisCandidate;
import com.pip.studio.module.content.mapper.TbCreativeReplicaAnalysisCandidateMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** 验证受控准备、原键回放与候选采用边界；不调用模型或目标数据库。 */
@ExtendWith(MockitoExtension.class)
class CreativeReplicaAnalysisServiceTest {
    @Mock private CreativeReplicaAnalysisInputService inputs;
    @Mock private CreativeBriefService briefs;
    @Mock private CreativeSourceSnapshotService sources;
    @Mock private CreationQuotaService quota;
    @Mock private CommandService commands;
    @Mock private JobService jobs;
    @Mock private ManagedTextModelInvocationService text;
    @Mock private CreativeReplicaAnalysisResultParser parser;
    @Mock private TbCreativeReplicaAnalysisCandidateMapper candidates;
    @Mock private WorkspaceContextService contexts;
    @Mock private WorkspaceService workspaces;
    @Mock private PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();

    @Test
    void preparationStoresOnlyFrozenReferenceAndReplaysOriginalQuote() {
        var service = service();
        var frozen = frozen();
        var command = new AtomicReference<CommandRefDTO>();
        when(commands.lockCreationRequest(context, "analysis-123")).thenAnswer(invocation -> command.get());
        when(inputs.freeze(context, 42L, 3L, "analysis-123")).thenReturn(frozen);
        when(briefs.detail(context, 42L)).thenReturn(brief());
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), anyString()))
                .thenAnswer(invocation -> new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN,
                        invocation.getArgument(2)));
        when(commands.createConfirmedReplicaAnalysisRef(eq(context), any()))
                .thenAnswer(invocation -> {
                    ConfirmedCreationIntentDTO intent = invocation.getArgument(1);
                    assertThat(intent.requestJson()).contains("\"inputId\":71", "\"accountId\":77");
                    assertThat(intent.requestJson()).doesNotContain("private source", "system");
                    var value = new CommandRefDTO(81L, 11L, 12L, intent.accountId(),
                            "content.replica.analysis.generate", "test", intent.idempotencyKey(),
                            "awaitingConfirmation", true, "high", null, intent.requestJson(), null,
                            objectMapper.writeValueAsString(intent.budget()), null, null, null, null,
                            "trace", null, null, null);
                    command.set(value);
                    return value;
                });

        var first = service.prepare(context, 42L, 3L, "analysis-123");
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen);
        var replay = service.prepare(context, 42L, 3L, "analysis-123");

        assertThat(first).isEqualTo(replay);
        assertThat(first.inputId()).isEqualTo(71L);
        assertThat(first.policy().scopeHash()).hasSize(64);
        verify(inputs).freeze(context, 42L, 3L, "analysis-123");
        verify(briefs).detail(context, 42L);
    }

    @Test
    void reusedKeyWithAnotherBriefVersionIsRejectedWithoutRepricing() {
        var service = service();
        when(commands.lockCreationRequest(context, "analysis-123"))
                .thenReturn(new CommandRefDTO(81L, 11L, 12L, 77L,
                        "content.replica.analysis.generate", "test", "analysis-123",
                        "awaitingConfirmation", true, "high", null, "{}", null, "{}",
                        null, null, null, null, "trace", null, null, null));
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());

        assertThatThrownBy(() -> service.prepare(context, 42L, 4L, "analysis-123"))
                .isInstanceOf(BusinessException.class);
        verifyNoMoreInteractions(briefs, quota);
    }

    @Test
    void recoveryReadsOriginalRequestWithoutRepricingOrOpeningAnotherJob() {
        var original = command(12L, "awaitingConfirmation");
        when(commands.findCreationRequest(context, "analysis-123")).thenReturn(original);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(original);
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());

        var recovered = service().recover(context, "analysis-123");

        assertThat(recovered.command().commandId()).isEqualTo(81L);
        assertThat(recovered.policy().scopeHash()).isEqualTo(scopeHash(original));
        verifyNoInteractions(briefs, text, quota);
        verify(jobs).findConfirmedJobRef(context, 81L);
        verifyNoMoreInteractions(jobs);
    }

    @Test
    void completedCandidateCanBeAdoptedOnlyThroughOriginalBrief() {
        var form = adoptionForm(93L, 3L);
        completedAnalysis();
        var source = new CreativeSourceSnapshotDTO(91L, 11L, 42L, 3L, 83L,
                "input", "b".repeat(64), "reader", List.of());
        when(sources.detail(context, 91L)).thenReturn(source);
        when(briefs.adoptAnalyzedReplicaMethod(context, form, frozen(), source)).thenReturn(brief());

        assertThat(service().adopt(context, form)).isEqualTo(brief());
        verify(briefs).adoptAnalyzedReplicaMethod(context, form, frozen(), source);
    }

    @Test
    void candidateFromAnotherAnalysisCannotBeAdopted() {
        completedAnalysis();

        assertThatThrownBy(() -> service().adopt(context, adoptionForm(94L, 3L)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(briefs, sources);
    }

    @Test
    void changedSourceCannotAdoptOriginalCandidate() {
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command(12L, "succeeded"));
        var stale = new CreativeReplicaAnalysisAdoptForm(11L, 42L, 3L, 81L, 93L, 91L,
                "f".repeat(64), "审阅后的原创方法");

        assertThatThrownBy(() -> service().adopt(context, stale))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(inputs, jobs, candidates, briefs, sources);
    }

    @Test
    void foreignWorkspaceCannotAdoptEvenWithOriginalIdentifiers() {
        var foreign = WorkspaceRequestContext.builder().workspaceId(22L).operatorUserId(12L)
                .requestSource("test").build();

        assertThatThrownBy(() -> service().adopt(foreign, adoptionForm(93L, 3L)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(commands, inputs, jobs, candidates, briefs, sources);
    }

    @Test
    void staleBriefVersionCannotAdoptCompletedAnalysis() {
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command(12L, "succeeded"));

        assertThatThrownBy(() -> service().adopt(context, adoptionForm(93L, 4L)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(briefs, sources, jobs, candidates);
    }

    @Test
    void anotherOperatorCannotReadOrAdoptOriginalCandidate() {
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command(13L, "succeeded"));

        assertThatThrownBy(() -> service().adopt(context, adoptionForm(93L, 3L)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(inputs, briefs, sources, jobs, candidates);
    }

    @Test
    void confirmedJobReplayDoesNotRequoteOrReserve() {
        var command = command(12L, "approved");
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(analysisJob("running", false));

        var original = service().start(context, 81L, scopeHash(command));

        assertThat(original.job().jobId()).isEqualTo(83L);
        verifyNoInteractions(briefs, text, quota);
    }

    @Test
    void changedBriefCannotStartQuotedAnalysis() {
        var command = command(12L, "awaitingConfirmation");
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());
        when(briefs.lockForSourceResolution(context, 42L, 3L))
                .thenThrow(new BusinessException(com.pip.studio.common.code.Code.CREATIVE_BRIEF_VERSION_CONFLICT));

        assertThatThrownBy(() -> service().start(context, 81L, scopeHash(command)))
                .isInstanceOf(BusinessException.class);
        verify(briefs).lockForSourceResolution(context, 42L, 3L);
        verifyNoInteractions(text, quota);
        verify(commands, org.mockito.Mockito.never()).approveCreation(any(), any(), any());
        verify(jobs, org.mockito.Mockito.never()).createConfirmedJobRef(any(), any());
    }

    @Test
    void changedSourceUnderLockedBriefCannotStartQuotedAnalysis() {
        var command = command(12L, "awaitingConfirmation");
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());
        when(briefs.lockForSourceResolution(context, 42L, 3L)).thenReturn(
                new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1,
                        CreativeBriefStatusEnum.INCOMPLETE, 92L, brief().preview()));

        assertThatThrownBy(() -> service().start(context, 81L, scopeHash(command)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(text, quota);
        verify(commands, org.mockito.Mockito.never()).approveCreation(any(), any(), any());
        verify(jobs, org.mockito.Mockito.never()).createConfirmedJobRef(any(), any());
    }

    @Test
    void changedScopeCannotReserveOrRequoteOriginalAnalysis() {
        var command = command(12L, "awaitingConfirmation");
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());

        assertThatThrownBy(() -> service().start(context, 81L, "f".repeat(64)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(briefs, text, quota);
    }

    @Test
    void queuedCancellationSettlesOriginalBudget() {
        when(jobs.findJobRef(83L)).thenReturn(analysisJob("queued", false));
        when(jobs.cancelConfirmedJob(context, 83L)).thenReturn(analysisJob("canceled", true));

        assertThat(service().cancelJob(context, 83L).status()).isEqualTo("canceled");
        verify(quota).finishGenerationBudget(11L, 83L);
    }

    @Test
    void runningCancellationWaitsForOriginalStepSettlement() {
        when(jobs.findJobRef(83L)).thenReturn(analysisJob("running", false));
        when(jobs.cancelConfirmedJob(context, 83L)).thenReturn(analysisJob("running", true));

        assertThat(service().cancelJob(context, 83L).cancelRequested()).isTrue();
        verifyNoInteractions(quota);
    }

    private void completedAnalysis() {
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command(12L, "succeeded"));
        when(inputs.frozenByRequest(context, "analysis-123")).thenReturn(frozen());
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(analysisJob("completed", false));
        var candidate = new CreativeReplicaAnalysisCandidateDTO(List.of(), List.of(),
                new CreativeReplicaAnalysisCandidateDTO.Method("切入", "结构", "节奏", "表达"),
                "原创方向", List.of());
        var row = new TbCreativeReplicaAnalysisCandidate();
        row.setId(93L);
        row.setCandidateJson(JsonPayloads.toJsonString(candidate));
        when(candidates.find(11L, 71L, 83L, 12L)).thenReturn(row);
    }

    private JobRefDTO analysisJob(String status, boolean cancelRequested) {
        return new JobRefDTO(83L, 11L, 81L, null, "confirmed:81", "trace", 12L, 77L, null,
                BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(), status, "{}", "{}", "",
                1, 1, 300, cancelRequested, null, null, null);
    }

    private CreativeReplicaAnalysisAdoptForm adoptionForm(Long candidateId, Long version) {
        return new CreativeReplicaAnalysisAdoptForm(11L, 42L, version, 81L, candidateId, 91L,
                "b".repeat(64), "审阅后的原创方法");
    }

    private CommandRefDTO command(Long operatorId, String status) {
        var reference = JsonPayloads.objectNode()
                .put("inputId", 71L).put("inputHash", "e".repeat(64))
                .put("briefId", 42L).put("briefVersion", 3L)
                .put("sourceSnapshotId", 91L).put("sourceSnapshotHash", "b".repeat(64))
                .put("contextHash", "c".repeat(64)).put("textInputHash", "d".repeat(64))
                .put("accountId", 77L);
        var policy = new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN,
                DigestUtil.sha256Hex(reference.toString()));
        try {
            return new CommandRefDTO(81L, 11L, operatorId, 77L,
                    BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getCommandType(),
                    "test", "analysis-123", status, true, "high", null,
                    reference.toString(), null, objectMapper.writeValueAsString(policy),
                    null, null, null, null, "trace", null, null, null);
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new AssertionError(exception);
        }
    }

    private String scopeHash(CommandRefDTO command) {
        try {
            return objectMapper.readValue(command.policySnapshotJson(), CreationBudgetPolicyDTO.class).scopeHash();
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new AssertionError(exception);
        }
    }

    private CreativeReplicaAnalysisFrozenDTO frozen() {
        var text = new ManagedTextStepInputDTO(1, 99L, "a".repeat(64),
                "system", "private source", 0.3D);
        var input = new CreativeReplicaAnalysisInputDTO(42L, 3L, 91L, "b".repeat(64),
                "c".repeat(64), text, "d".repeat(64), BigDecimal.TEN);
        return new CreativeReplicaAnalysisFrozenDTO(71L, "e".repeat(64), input);
    }

    private CreativeReplicaAnalysisService service() {
        return new CreativeReplicaAnalysisService(inputs, briefs, sources, quota, commands, jobs, text, parser,
                candidates, contexts, workspaces, transactionManager, objectMapper);
    }

    private CreativeBriefSnapshotDTO brief() {
        var input = new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.SOCIAL,
                CreationMethodEnum.REPLICA, CreationContentTypeEnum.ARTICLE, null, 77L, null,
                "原创意图", CreativeRequirementsDTO.empty(), List.of(), null);
        var preview = new CreativeBriefPreviewDTO(input, null,
                new CreativeRequirementMergeDTO(CreativeRequirementsDTO.empty(), List.of(), List.of(), null),
                List.of(), true, false);
        return new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1,
                CreativeBriefStatusEnum.INCOMPLETE, 91L, preview);
    }
}
