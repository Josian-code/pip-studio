package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO;
import com.pip.studio.module.content.model.form.ContentWorkbenchReviewForm;
import com.pip.studio.module.execution.model.dto.*;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Review 接入的冻结、请求恢复与候选绑定；不连接数据库、模型供应商或旧文章表。 */
@ExtendWith(MockitoExtension.class)
class ContentWorkbenchReviewServiceTest {
    @Mock ContentRevisionService revisions;
    @Mock ContentQualityService quality;
    @Mock WorkspaceTextModelInvocationService models;
    @Mock com.pip.studio.module.ai.service.CreationSystemSettings settings;
    @Mock com.pip.studio.module.external.ai.client.ZhuqueTextDetector detector;
    @Mock CommandService commands;
    @Mock JobService jobs;
    @Mock WorkspaceContextService contexts;
    @Mock WorkspaceService workspaces;
    @Mock PlatformTransactionManager transactions;
    private final ContentProductionFixtures fixture = new ContentProductionFixtures();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();
    private final JobExecutionLeaseDTO lease = new JobExecutionLeaseDTO(91L, 11L, 81L, 12L, null,
            BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(), "review-worker", "lease-token", "trace");

    @AfterEach void close() { fixture.close(); }

    @ParameterizedTest
    @ValueSource(strings = {"humanize-fast", "humanize-deep"})
    void missingRequiredUserModelIsRejectedBeforeAnyCommandOrJob(String mode) throws Exception {
        var parts = mode.split("-");
        var form = form(parts[0], parts[1]);
        working(form);
        assertThatThrownBy(() -> service().start(context, form)).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt()).isEqualTo(Code.MODEL_SELECTION_INVALID.getCode()));
        verify(commands, never()).createConfirmedWorkspaceActionRef(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(jobs);
    }

    @Test void deepRepairNeedsStrategyEvenWhenDetectionModeIsFast() throws Exception {
        var fast = form("humanize", "fast");
        var form = new ContentWorkbenchReviewForm(fast.workspaceId(), fast.contentItemId(), fast.contentBodyId(),
                fast.expectedItemVersion(), fast.expectedBodyVersion(), fast.expectedBodyHash(), fast.requestId(), "humanize", "fast", "deep");
        working(form);
        when(models.defaultModel(context, CreationModelRoleEnum.STRATEGY)).thenReturn(null);
        when(models.defaultModel(context, CreationModelRoleEnum.EXECUTOR)).thenReturn(model(CreationModelRoleEnum.EXECUTOR));
        assertThatThrownBy(() -> service().start(context, form)).isInstanceOf(BusinessException.class);
        verify(models).defaultModel(context, CreationModelRoleEnum.STRATEGY);
        verifyNoInteractions(jobs);
        verify(commands, never()).createConfirmedWorkspaceActionRef(any(), any(), any(), any(), any(), any());
    }

    @Test void staleModelConfigurationIsRejectedBeforeEnqueue() throws Exception {
        var form = form("humanize", "fast");
        working(form);
        when(models.defaultModel(context, CreationModelRoleEnum.EXECUTOR)).thenReturn(model(CreationModelRoleEnum.EXECUTOR));
        doThrow(new BusinessException(Code.MODEL_SELECTION_INVALID)).when(models).verify(eq(context), any());
        assertThatThrownBy(() -> service().start(context, form)).isInstanceOf(BusinessException.class);
        verify(commands, never()).createConfirmedWorkspaceActionRef(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(jobs);
    }

    @Test void staleWorkingDraftCannotResolveModelsOrCreateAJob() throws Exception {
        var original = form("quality", "fast");
        working(original);
        var stale = new ContentWorkbenchReviewForm(11L, 42L, 43L, 8L, 2L, original.expectedBodyHash(),
                original.requestId(), original.operation(), original.aiTasteMode(), original.reduceAiTier());
        assertThatThrownBy(() -> service().start(context, stale)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models, jobs);
    }

    @Test void startFreezesExactDocumentAndConfiguredModelAndReplayDoesNotEnqueueAgain() throws Exception {
        var form = form("quality", "fast");
        working(form);
        var persisted = new AtomicReference<CommandRefDTO>();
        when(commands.createConfirmedWorkspaceActionRef(eq(context), isNull(), eq(form.requestId()), anyString(), any(), anyString()))
                .thenAnswer(call -> {
                    var command = command(form, call.getArgument(3));
                    persisted.set(command);
                    return command;
                });
        when(commands.requireCommandRef(11L, 81L)).thenAnswer(call -> persisted.get());
        when(jobs.createConfirmedJobRef(eq(context), any())).thenReturn(job("queued", "{}"));
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(job("queued", "{}"));

        var first = service().start(context, form);
        when(commands.lockCreationRequest(context, form.requestId())).thenReturn(persisted.get());
        var replay = service().start(context, form);

        assertThat(first).isEqualTo(replay);
        var frozen = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobs).addJobArtifactRef(any(), eq("content.workbench.review.input"), anyString(), frozen.capture(), any(), eq("active"));
        var input = fixture.mapper.treeToValue(frozen.getValue(), ContentWorkbenchReviewService.Frozen.class);
        assertThat(input.form()).isEqualTo(form);
        assertThat(input.document()).isEqualTo(document());
        assertThat(input.executor()).isNull();
        assertThat(input.strategy()).isNull();
        var request = fixture.mapper.readValue(persisted.get().requestJson(), ContentWorkbenchReviewService.Request.class);
        assertThat(request.inputHash()).isEqualTo(fixture.documents.hash(fixture.documents.encode(input)));
        assertThat(persisted.get().requestJson()).doesNotContain("原段落文字", "systemPrompt", "userPrompt");
        verifyNoInteractions(models);
        verify(models, never()).invoke(any(), any(), any(), any());
        verify(jobs).createConfirmedJobRef(eq(context), any());
    }

    @Test void uncertainStartRecoveryOnlyReadsOriginalRequestAndDoesNotCreateAnything() throws Exception {
        assertThat(service().detail(context, null, "review-request-01")).isNull();
        verify(commands).findCreationRequest(context, "review-request-01");
        verifyNoInteractions(models, revisions, jobs);
    }

    @Test void reusedRequestWithChangedOperationCannotStartAnotherModelAction() throws Exception {
        var original = form("quality", "fast");
        when(commands.lockCreationRequest(context, original.requestId())).thenReturn(command(original, "a".repeat(64)));
        assertThatThrownBy(() -> service().start(context, form("humanize", "fast"))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models, revisions, jobs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"inputHash", "bodyHash", "policyHash"})
    void alteredFrozenEvidenceFailsBeforeAnyModelCall(String corruption) throws Exception {
        var form = form("quality", "fast");
        var frozen = new ContentWorkbenchReviewService.Frozen(1, form, document(), null, model(CreationModelRoleEnum.EXECUTOR));
        String hash = fixture.documents.hash(fixture.documents.encode(frozen));
        if (corruption.equals("bodyHash")) {
            var wrong = new ContentWorkbenchReviewForm(11L, 42L, 43L, 7L, 2L, "f".repeat(64), form.requestId(), "quality", "fast", "standard");
            frozen = new ContentWorkbenchReviewService.Frozen(1, wrong, document(), null, model(CreationModelRoleEnum.EXECUTOR));
            form = wrong;
            hash = fixture.documents.hash(fixture.documents.encode(frozen));
        }
        setupExecution(form, frozen, corruption.equals("inputHash") ? "f".repeat(64) : hash,
                corruption.equals("policyHash"));
        service().execute(lease);
        verifyNoInteractions(models, quality);
        verify(jobs).failLeasedAction(lease, Code.CONTENT_REVISION_DATA_INVALID);
        verify(commands, never()).completeConfirmedAction(any(), any(), any());
    }

    @Test void completedStepRecoveryUsesPersistedActualResponseAndDoesNotRepeatModelCall() throws Exception {
        var form = form("quality", "fast");
        var frozen = new ContentWorkbenchReviewService.Frozen(1, form, document(), null, model(CreationModelRoleEnum.EXECUTOR));
        setupExecution(form, frozen, fixture.documents.hash(fixture.documents.encode(frozen)), false);
        var actual = ArticleContentPlanServiceTest.invocation("saved actual report", "stop");
        when(models.resultArtifact(eq(lease), eq("review.step.1"), any())).thenReturn(fixture.mapper.valueToTree(actual));
        var report = fixture.mapper.createObjectNode().put("overall_ai_risk", 63);
        when(quality.workspaceQuality(anyString(), anyString(), eq("fast"), any())).thenAnswer(call -> {
            ContentQualityService.WorkspaceModelCaller caller = call.getArgument(3);
            assertThat(caller.invoke("executor", "original system", "original user", 0.1, 1000, 240)).isEqualTo("saved actual report");
            return report;
        });
        when(quality.workspaceQualityView(report)).thenReturn(report);
        service().execute(lease);
        verify(models, never()).invoke(any(), any(), any(), any());
        verify(models, never()).storeResultArtifact(any(), any(), any(), any());
        verify(commands).completeConfirmedAction(eq(context), eq(81L), argThat(value -> value.path("quality").equals(report)));
        verify(jobs).finishLeasedJob(eq(lease), eq(JobCompletionStatusEnum.COMPLETED), any(), anyString());
        verify(revisions, never()).appendWorkbenchCandidate(any(), any(), any(), any());
    }

    @Test void humanizeStoresOnlyACandidateAndAttachesTheRecheckedCandidateScore() throws Exception {
        var form = form("humanize", "fast");
        var original = document();
        var frozen = new ContentWorkbenchReviewService.Frozen(1, form, original, null, model(CreationModelRoleEnum.EXECUTOR));
        setupExecution(form, frozen, fixture.documents.hash(fixture.documents.encode(frozen)), false);
        var bridge = new ContentWholeRewriteService(new ContentRichTextService(), fixture.documents);
        String html = bridge.sourceHtml(original);
        String changedHtml = html.replace("原段落文字", "改写段落文字");
        var changed = bridge.apply(original, changedHtml);
        var before = fixture.mapper.createObjectNode().put("overall_ai_risk", 63);
        var after = fixture.mapper.createObjectNode().put("overall_ai_risk", 24);
        when(quality.workspaceQuality(eq(original.title()), eq(html), eq("fast"), any())).thenReturn(before);
        when(quality.workspaceRewrite(eq(original.title()), eq(html), eq("standard"), eq(before), any())).thenReturn(changedHtml);
        when(quality.workspaceQuality(eq(original.title()), eq(bridge.sourceHtml(changed)), eq("fast"), any())).thenReturn(after);
        when(quality.workspaceQualityView(after)).thenReturn(after);
        var candidate = new ContentRevisionDTO(42L, 44L, 11L, null, null, 2, 0L, ContentRevisionStatusEnum.CANDIDATE,
                fixture.documents.hash(fixture.documents.encode(changed)), null, 43L, null, changed, null);
        when(revisions.appendWorkbenchCandidate(context, lease, form, changed)).thenReturn(candidate);
        service().execute(lease);
        verify(revisions).appendWorkbenchCandidate(context, lease, form, changed);
        verify(commands).completeConfirmedAction(eq(context), eq(81L), argThat(output -> output.path("quality").equals(after)
                && output.path("candidateBodyId").asText().equals("44") && output.path("candidateBodyHash").asText().equals(candidate.bodyHash())));
        verifyNoMoreInteractions(revisions);
        assertThat(original).isEqualTo(document());
    }

    @Test void truncatedResponseCannotCompleteTheJobOrBecomeAResultArtifact() throws Exception {
        var form = form("quality", "fast");
        var frozen = new ContentWorkbenchReviewService.Frozen(1, form, document(), null, model(CreationModelRoleEnum.EXECUTOR));
        setupExecution(form, frozen, fixture.documents.hash(fixture.documents.encode(frozen)), false);
        when(models.invoke(eq(context), eq(lease), eq("review.step.1"), any()))
                .thenReturn(ArticleContentPlanServiceTest.invocation("partial report", "length"));
        when(quality.workspaceQuality(anyString(), anyString(), eq("fast"), any())).thenAnswer(call -> {
            ContentQualityService.WorkspaceModelCaller caller = call.getArgument(3);
            caller.invoke("executor", "system", "user", 0.1, 1000, 240);
            throw new AssertionError("truncated result should already have failed");
        });
        service().execute(lease);
        verify(jobs).failLeasedAction(lease, Code.AIGC_MODEL_OUTPUT_INVALID);
        verify(models, never()).storeResultArtifact(any(), any(), any(), any());
        verify(commands, never()).completeConfirmedAction(any(), any(), any());
    }

    @Test void resultMustBelongToTheOriginalItemBodyAndHash() throws Exception {
        var form = form("humanize", "fast");
        var command = command(form, "a".repeat(64));
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(job("completed", "{\"candidateBodyId\":\"44\",\"candidateBodyHash\":\"" + form.expectedBodyHash() + "\"}"));
        when(revisions.detail(context, 44L)).thenReturn(revision(99L, 44L, 43L, ContentRevisionStatusEnum.CANDIDATE));
        assertThatThrownBy(() -> service().detail(context, 81L, null)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models);
    }

    private ContentWorkbenchReviewService service() {
        lenient().when(settings.detectorConfigured()).thenReturn(true);
        return new ContentWorkbenchReviewService(revisions, fixture.documents,
                new ContentWholeRewriteService(new ContentRichTextService(), fixture.documents), quality, models,
                commands, jobs, contexts, workspaces, transactions, fixture.mapper, fixture.validation.getValidator(),detector,settings);
    }
    private ContentDocumentDTO document() throws Exception { return ContentWholeRewriteServiceTest.document(fixture); }
    private ContentWorkbenchReviewForm form(String operation, String mode) throws Exception {
        return new ContentWorkbenchReviewForm(11L, 42L, 43L, 7L, 2L, fixture.documents.hash(fixture.documents.encode(document())),
                "review-request-01", operation, mode, "standard");
    }
    private void working(ContentWorkbenchReviewForm form) throws Exception {
        when(revisions.workspace(context, 42L)).thenReturn(new ContentRevisionWorkspaceDTO(42L, 11L, 7L,
                null, CreationContentTypeEnum.ARTICLE, "richArticle", null,
                revision(42L, 43L, null, ContentRevisionStatusEnum.WORKING), null));
    }
    private ContentRevisionDTO revision(Long item, Long id, Long base, ContentRevisionStatusEnum state) throws Exception {
        var document = document();
        return new ContentRevisionDTO(item, id, 11L, null, null, 1, 2L, state,
                fixture.documents.hash(fixture.documents.encode(document)), null, base, null, document, null);
    }
    private ModelSelectionPreviewDTO model(CreationModelRoleEnum role) {
        return new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.WORKSPACE, 23L, 1L, "b".repeat(64),
                "用户模型", "test-model", ModelConnectionProtocolEnum.TEXT_OPENAI, ModelSelectionReasonEnum.CONFIGURED, "", null, null);
    }
    private CommandRefDTO command(ContentWorkbenchReviewForm form, String requestOrHash) {
        String request = requestOrHash.startsWith("{") ? requestOrHash
                : fixture.documents.encode(new ContentWorkbenchReviewService.Request(form, requestOrHash));
        return new CommandRefDTO(81L, 11L, 12L, null, BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getCommandType(),
                "test", form.requestId(), "running", true, "high", null, request, null, null,
                null, null, null, null, "trace", null, null, null);
    }
    private JobRefDTO job(String status, String output) {
        return new JobRefDTO(91L, 11L, 81L, null, "review-91", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(), status, "{}", output, "", 1, 2, 7200, false, null, null, "worker");
    }
    private void setupExecution(ContentWorkbenchReviewForm form, ContentWorkbenchReviewService.Frozen frozen, String hash, boolean wrongPolicy) {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(contexts.resolveExecution(11L, 12L, "job", "trace", WorkspacePermissionEnum.CONTENT_WRITE)).thenReturn(context);
        var command = command(form, hash);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(jobs.readWorkspaceOwnerArtifact(lease, "content.workbench.review.input")).thenReturn(fixture.mapper.valueToTree(frozen));
        lenient().when(commands.workspaceCreationPolicy(command)).thenReturn(new WorkspaceCreationPolicyDTO(1,
                CreationModelSourceEnum.WORKSPACE, wrongPolicy ? "f".repeat(64) : fixture.documents.hash(command.requestJson())));
    }
}
