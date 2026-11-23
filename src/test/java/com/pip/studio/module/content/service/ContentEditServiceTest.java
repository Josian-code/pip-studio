package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import com.pip.studio.module.content.mapper.TbContentEditInputMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.mockito.Mockito.when;

/** 只核对原键准备与费用边界，不接触真实模型、数据库或用户业务场景。 */
@ExtendWith(MockitoExtension.class)
class ContentEditServiceTest {
    @Mock private ContentRevisionService revisions;
    @Mock private TbContentEditInputMapper editInputs;
    @Mock private CreationQuotaService quota;
    @Mock private CommandService commands;
    @Mock private JobService jobs;
    @Mock private ManagedTextModelInvocationService text;
    @Mock private com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService workspaceText;
    @Mock private WorkspaceContextService contexts;
    @Mock private WorkspaceService workspaces;
    @Mock private PlatformTransactionManager transactions;
    private final ObjectMapper mapper = new ObjectMapper();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();
    private final ContentEditSelectionDTO selection = new ContentEditSelectionDTO(42L, 43L, 7L, 2L,
            "a".repeat(64), List.of(0), 0, 2, "原文");

    @Test void workspaceCursorEditUsesItsExactProfileAndNeverReservesPlatformQuota() {
        var old = frozen(81L).input();
        var model = new com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO(
                com.pip.studio.common.enums.CreationModelRoleEnum.EXECUTOR,
                com.pip.studio.common.enums.CreationModelSourceEnum.WORKSPACE, 23L, 1L, "b".repeat(64), "用户模型", "test",
                com.pip.studio.common.enums.ModelConnectionProtocolEnum.TEXT_OPENAI,
                com.pip.studio.common.enums.ModelSelectionReasonEnum.CONFIGURED, "", null, null);
        var invocation = new com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO(1, model, "system", "data", 0.3, 4096, 240);
        var input = new ContentEditFrozenInputDTO(4, 11L, 42L, 43L, 7L, 2L, "a".repeat(64), List.of(0, 0),
                1, 1, "", "续写", old.document(), null, "c".repeat(64), null, null, null, invocation, "insertAfter");
        var frozen = new ContentEditInputSnapshotDTO(71L, "d".repeat(64), 81L, input);
        var policy = new com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO(1,
                com.pip.studio.common.enums.CreationModelSourceEnum.WORKSPACE, commandScopeHash());
        var base = command();
        var command = new CommandRefDTO(81L, 11L, 12L, null, base.commandType(), "test", "edit-12345",
                "awaitingConfirmation", true, "high", null, base.requestJson(), null,
                com.pip.studio.common.util.JsonPayloads.toJsonString(policy), null, null, null, null, "trace", null, null, null);
        when(editInputs.schemaReady()).thenReturn(true);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(commands.workspaceCreationPolicy(command)).thenReturn(policy);
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen);
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(null, editJob("queued", false));

        var prepared = service().start(context, 81L, policy.scopeHash());

        verify(revisions).lockEditSelection(context, input.selection(), "insertAfter");
        verify(workspaceText).verify(context, invocation);
        verify(commands).approveCreation(context, 81L, policy.scopeHash());
        verify(jobs).createConfirmedJobRef(eq(context), any());
        verifyNoInteractions(quota, text);
        var view = com.pip.studio.module.content.model.vo.ContentEditVO.from(prepared);
        assertThat(view.modelSource()).isEqualTo(com.pip.studio.common.enums.CreationModelSourceEnum.WORKSPACE);
        assertThat(view.maximumQuotaUnits()).isNull();
        assertThat(view.quota()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void preparationBindsOneCommandContainingOnlyTheFrozenReference(int schema) throws Exception {
        var selected = schema == 3 ? rangeSelection() : selection;
        when(editInputs.schemaReady()).thenReturn(true);
        var current = new AtomicReference<CommandRefDTO>();
        when(commands.lockCreationRequest(context, "edit-12345")).thenAnswer(invocation -> current.get());
        when(revisions.freezeEditInput(context, selected, "更简洁", "edit-12345")).thenReturn(71L);
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen(null, schema), frozen(81L, schema));
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), anyString()))
                .thenAnswer(invocation -> new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN,
                        invocation.getArgument(2)));
        when(commands.createConfirmedArticleEditRef(eq(context), any())).thenAnswer(invocation -> {
            ConfirmedCreationIntentDTO intent = invocation.getArgument(1);
            assertThat(intent.accountId()).isNull();
            assertThat(intent.requestJson()).contains("\"inputId\":71", "\"baseBodyId\":43");
            assertThat(intent.requestJson()).doesNotContain("原文", "更简洁", "systemPrompt", "userPrompt");
            var command = new CommandRefDTO(81L, 11L, 12L, null,
                    "content.article.edit.generate", "test", "edit-12345",
                    "awaitingConfirmation", true, "high", null, intent.requestJson(), null,
                    mapper.writeValueAsString(intent.budget()), 0L, null, null, null, "trace", null, null, null);
            current.set(command);
            return command;
        });

        var first = service().prepare(context, selected, "更简洁", "edit-12345");
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen(81L, schema));
        var replay = service().prepare(context, selected, "更简洁", "edit-12345");

        assertThat(replay).isEqualTo(first);
        assertThat(first.policy().scopeHash()).hasSize(64);
        assertThat(first.quota()).isNull();
        verify(revisions).bindEditCommand(context, 71L, 81L);
        verify(commands).createConfirmedArticleEditRef(eq(context), any());
    }

    @Test
    void changedConfirmationHashCannotReserveOrOpenAJob() {
        when(editInputs.schemaReady()).thenReturn(true);
        var command = command();
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command);
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen(81L));

        assertThatThrownBy(() -> service().start(context, 81L, "f".repeat(64)))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verifyNoInteractions(text, quota);
    }

    @Test
    void replayOfExistingFrozenRequestDoesNotQuoteAgain() {
        when(editInputs.schemaReady()).thenReturn(true);
        when(commands.lockCreationRequest(context, "edit-12345")).thenReturn(command());
        when(revisions.freezeEditInput(context, selection, "更简洁", "edit-12345")).thenReturn(71L);
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen(81L));

        var replay = service().prepare(context, selection, "更简洁", "edit-12345");

        assertThat(replay.command().commandId()).isEqualTo(81L);
        verify(revisions).freezeEditInput(context, selection, "更简洁", "edit-12345");
        verify(commands, org.mockito.Mockito.never()).createConfirmedArticleEditRef(any(), any());
        verifyNoInteractions(quota, text);
    }

    @Test
    void staleWorkingDraftAtConfirmationCannotReserveOrEnqueue() {
        when(editInputs.schemaReady()).thenReturn(true);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command());
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen(81L));
        when(revisions.lockEditSelection(eq(context), any())).thenThrow(
                new com.pip.studio.common.exception.BusinessException(
                        com.pip.studio.common.code.Code.CONTENT_REVISION_CONFLICT));

        assertThatThrownBy(() -> service().start(context, 81L, commandScopeHash()))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class)
                .satisfies(error -> assertThat(((com.pip.studio.common.exception.BusinessException) error).getCodeInt())
                        .isEqualTo(com.pip.studio.common.code.Code.CONTENT_REVISION_CONFLICT.getCode()));
        verifyNoInteractions(text, quota);
        verify(jobs, org.mockito.Mockito.never()).createConfirmedJobRef(any(), any());
        verify(commands, org.mockito.Mockito.never()).approveCreation(any(), any(), any());
    }

    @Test
    void missingEditSchemaCannotCreateACommandOrCharge() {
        assertThat(service().isEditAvailable(context)).isFalse();
        assertThatThrownBy(() -> service().prepare(context, selection, "更简洁", "edit-12345"))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        assertThatThrownBy(() -> service().start(context, 81L, "f".repeat(64)))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verifyNoInteractions(revisions, commands, jobs, quota, text);
    }

    @Test
    void queuedCancellationClosesTheOriginalBudget() {
        when(jobs.findJobRef(83L)).thenReturn(editJob("queued", false));
        when(jobs.cancelConfirmedJob(context, 83L)).thenReturn(editJob("canceled", true));

        assertThat(service().cancelJob(context, 83L).status()).isEqualTo("canceled");
        verify(quota).finishGenerationBudget(11L, 83L);
        verifyNoInteractions(text, revisions);
    }

    @Test
    void runningCancellationKeepsTheBudgetUntilTheDispatchedStepSettles() {
        when(jobs.findJobRef(83L)).thenReturn(editJob("running", false));
        when(jobs.cancelConfirmedJob(context, 83L)).thenReturn(editJob("running", true));

        assertThat(service().cancelJob(context, 83L).cancelRequested()).isTrue();
        verifyNoInteractions(quota, text, revisions);
    }

    @Test
    void recoverySettlesATerminalJobEvenWhenNoStateChangeWasNeeded() {
        when(jobs.findJobRef(83L)).thenReturn(editJob("running", true), editJob("canceled", true));
        when(jobs.recoverConfirmedJob(11L, 83L)).thenReturn(false);

        assertThat(service().recoverJob(11L, 83L)).isFalse();
        verify(quota).finishGenerationBudget(11L, 83L);
        verifyNoInteractions(text, revisions);
    }

    @Test
    void unrelatedJobCannotBeCanceledOrSettledAsAnEdit() {
        when(jobs.findJobRef(83L)).thenReturn(new JobRefDTO(83L, 11L, 81L, null,
                "confirmed:81", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(), "queued",
                "{}", "{}", "", 0, 1, 300, false, null, null, null));

        assertThatThrownBy(() -> service().cancelJob(context, 83L))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        assertThat(service().recoverJob(11L, 83L)).isFalse();
        verify(jobs, org.mockito.Mockito.never()).cancelConfirmedJob(any(), any());
        verify(jobs, org.mockito.Mockito.never()).recoverConfirmedJob(any(), any());
        verifyNoInteractions(quota, text);
    }

    @Test
    void rangeStartUsesTheFrozenSelectionAndOriginalQuoteBeforeCreatingTheJob() {
        when(editInputs.schemaReady()).thenReturn(true);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command());
        var frozen = frozen(81L, 3);
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen);
        when(text.quote(context, frozen.input().textInput())).thenReturn(
                new com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO("c".repeat(64), BigDecimal.TEN));

        var prepared = service().start(context, 81L, commandScopeHash());

        assertThat(prepared.command().commandId()).isEqualTo(81L);
        verify(revisions).lockEditSelection(context, rangeSelection());
        verify(commands).approveCreation(context, 81L, commandScopeHash());
        verify(quota).reserve(context, 81L);
        var intent = org.mockito.ArgumentCaptor.forClass(
                com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO.class);
        verify(jobs).createConfirmedJobRef(eq(context), intent.capture());
        assertThat(intent.getValue().commandId()).isEqualTo(81L);
        assertThat(intent.getValue().jobType()).isEqualTo(BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue());
    }

    @Test
    void rangeStartReplayUsesTheOriginalJobWithoutRepricingOrCheckingANewerDraft() {
        when(editInputs.schemaReady()).thenReturn(true);
        when(commands.requireCommandRef(11L, 81L)).thenReturn(command());
        when(revisions.editInputByRequest(context, "edit-12345")).thenReturn(frozen(81L, 3));
        when(jobs.findConfirmedJobRef(context, 81L)).thenReturn(editJob("running", false));

        assertThat(service().start(context, 81L, commandScopeHash()).job().jobId()).isEqualTo(83L);

        verify(revisions, org.mockito.Mockito.never()).lockEditSelection(any(), any());
        verifyNoInteractions(text, quota);
        verify(jobs, org.mockito.Mockito.never()).createConfirmedJobRef(any(), any());
        verify(commands, org.mockito.Mockito.never()).approveCreation(any(), any(), any());
    }

    private ContentEditService service() {
        return new ContentEditService(revisions, editInputs, quota, commands, jobs, text, contexts,
                workspaces, transactions, mapper, workspaceText);
    }

    private JobRefDTO editJob(String status, boolean cancelRequested) {
        return new JobRefDTO(83L, 11L, 81L, null, "confirmed:81", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), status, "{}", "{}", "",
                1, 1, 300, cancelRequested, null, null, null);
    }

    private ContentEditInputSnapshotDTO frozen(Long commandId) {
        return frozen(commandId, 2);
    }

    private ContentEditSelectionDTO rangeSelection() {
        return new ContentEditSelectionDTO(42L, 43L, 7L, 2L, "a".repeat(64),
                null, null, null, "原文", 2, new ContentEditTextRangeDTO(List.of(0), 0, 0, 1, 1));
    }

    private ContentEditInputSnapshotDTO frozen(Long commandId, int schema) {
        var step = new ManagedTextStepInputDTO(1, 23L, "b".repeat(64),
                "system-private", "{\"selection\":\"原文\",\"instruction\":\"更简洁\"}", 0.3);
        var document = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, null, "标题",
                "", "", List.of(), mapper.createObjectNode().put("type", "doc"));
        var input = schema == 3
                ? new ContentEditFrozenInputDTO(3, 11L, 42L, 43L, 7L, 2L, "a".repeat(64),
                    null, null, null, "原文", "更简洁", document, step, "c".repeat(64), BigDecimal.TEN,
                    2, rangeSelection().range())
                : new ContentEditFrozenInputDTO(2, 11L, 42L, 43L, 7L, 2L,
                    "a".repeat(64), List.of(0), 0, 2, "原文", "更简洁", document,
                    step, "c".repeat(64), BigDecimal.TEN);
        return new ContentEditInputSnapshotDTO(71L, "d".repeat(64), commandId, input);
    }

    private CommandRefDTO command() {
        var reference = com.pip.studio.common.util.JsonPayloads.objectNode()
                .put("inputId", 71L).put("inputHash", "d".repeat(64))
                .put("contentItemId", 42L).put("baseBodyId", 43L)
                .put("baseItemVersion", 7L).put("baseBodyVersion", 2L)
                .put("baseBodyHash", "a".repeat(64)).put("textInputHash", "c".repeat(64));
        String json = reference.toString();
        var policy = new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN, DigestUtil.sha256Hex(json));
        return new CommandRefDTO(81L, 11L, 12L, null,
                "content.article.edit.generate", "test", "edit-12345",
                "awaitingConfirmation", true, "high", null, json, null,
                com.pip.studio.common.util.JsonPayloads.toJsonString(policy),
                null, null, null, null, "trace", null, null, null);
    }

    private String commandScopeHash() {
        return new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN,
                DigestUtil.sha256Hex(command().requestJson())).scopeHash();
    }
}
