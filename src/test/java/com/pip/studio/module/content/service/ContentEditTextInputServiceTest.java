package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentEditTextInputServiceTest {
    @Mock private ManagedModelPolicyService policies;
    @Mock private ManagedTextModelInvocationService textModels;
    @Mock private WorkspaceTextModelInvocationService workspaceModels;
    @InjectMocks private ContentEditTextInputService inputs;

    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();

    @Test
    void freezesTheSelectedTextWithTheUsersExecutorWithoutInventingQuota() {
        var model = new ModelSelectionPreviewDTO(CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE,
                23L, 1L, "a".repeat(64), "自己的执行模型", "test", ModelConnectionProtocolEnum.TEXT_OPENAI,
                ModelSelectionReasonEnum.CONFIGURED, "", null, null);
        when(workspaceModels.defaultModel(context, CreationModelRoleEnum.EXECUTOR)).thenReturn(model);
        when(workspaceModels.inputHash(any())).thenReturn("b".repeat(64));

        var compiled = inputs.compile(context, snapshot(), "更简洁");

        var step = ArgumentCaptor.forClass(WorkspaceTextStepInputDTO.class);
        verify(workspaceModels).verify(org.mockito.ArgumentMatchers.eq(context), step.capture());
        assertThat(step.getValue().model()).isEqualTo(model);
        assertThat(step.getValue().userPrompt()).contains("原文", "更简洁", "标题");
        assertThat(step.getValue().userPrompt()).doesNotContain("其他段落");
        assertThat(compiled.workspaceStep()).isEqualTo(step.getValue());
        assertThat(compiled.step()).isNull();
        assertThat(compiled.inputHash()).isEqualTo("b".repeat(64));
        assertThat(compiled.maximumQuotaUnits()).isNull();
        org.mockito.Mockito.verifyNoInteractions(policies, textModels);
    }

    @Test
    void missingUserDefaultNeverFallsBackToManagedPricing() {
        assertThatThrownBy(() -> inputs.compile(context, snapshot(), "更简洁"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.MODEL_SELECTION_INVALID.getCode()));
        verify(textModels, never()).quote(any(), any());
    }

    @Test void cursorInsertionIncludesRealNeighbouringTextWithoutRepeatingTheSelection() throws Exception {
        var model = new ModelSelectionPreviewDTO(CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE,
                23L, 1L, "a".repeat(64), "自己的执行模型", "test", ModelConnectionProtocolEnum.TEXT_OPENAI,
                ModelSelectionReasonEnum.CONFIGURED, "", null, null);
        when(workspaceModels.defaultModel(context, CreationModelRoleEnum.EXECUTOR)).thenReturn(model);
        when(workspaceModels.inputHash(any())).thenReturn("b".repeat(64));
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var tree = mapper.readTree("""
                {"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"上文"}]},
                {"type":"paragraph","content":[{"type":"text","text":"原文"}]},
                {"type":"paragraph","content":[{"type":"text","text":"下文"}]}]}
                """);
        var document = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, null, "标题", "", "", List.of(), tree);
        var base = new ContentRevisionDTO(42L, 43L, null, null, null, 1, null, null, null, null, null, null, document, null);
        var selection = new ContentEditSelectionDTO(42L, 43L, 7L, 2L, "c".repeat(64), List.of(1, 0), 1, 1, "");
        var compiled = inputs.compile(context, new ContentEditSelectionSnapshotDTO(11L, 7L, base, selection), "继续说明", "insertAfter");
        var data = mapper.readTree(compiled.workspaceStep().userPrompt());
        assertThat(data.path("insertionContext").path("beforeCursor").asText()).isEqualTo("上文\n原");
        assertThat(data.path("insertionContext").path("afterCursor").asText()).isEqualTo("文\n下文");
        assertThat(data.path("selectedText").asText()).isEmpty();
        assertThat(compiled.workspaceStep().systemPrompt()).contains("不复述或替换原有文字");
    }

    private ContentEditSelectionSnapshotDTO snapshot() {
        var document = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, null, "标题",
                "", "", List.of(), new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
                    .put("type", "doc").put("unrelated", "其他段落"));
        var base = new ContentRevisionDTO(42L, 43L, null, null, null, 1, null, null, null, null, null, null,
                document, null);
        return new ContentEditSelectionSnapshotDTO(11L, 7L, base,
                new ContentEditSelectionDTO(42L, 43L, 7L, 2L, "c".repeat(64), List.of(0), 0, 2, "原文"));
    }
}
