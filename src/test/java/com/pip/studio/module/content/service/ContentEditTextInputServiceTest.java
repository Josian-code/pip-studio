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
    @InjectMocks private ContentEditTextInputService inputs;

    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();

    @Test
    void freezesOnlyTheSelectedTextAndUserInstructionWithOriginalPolicyAndQuote() {
        var policy = new ManagedModelPolicySnapshotDTO(23L, "editor", "编辑", CreationModelRoleEnum.EXECUTOR,
                null, null, null, "a".repeat(64), true, true, 1L);
        when(policies.selectedDefault(CreationModelRoleEnum.EXECUTOR)).thenReturn(policy);
        when(textModels.quote(any(), any())).thenReturn(new ManagedTextStepQuoteDTO(
                "b".repeat(64), new BigDecimal("1.2500")));

        var compiled = inputs.compile(context, snapshot(), "更简洁");

        var step = ArgumentCaptor.forClass(ManagedTextStepInputDTO.class);
        verify(textModels).quote(org.mockito.ArgumentMatchers.eq(context), step.capture());
        assertThat(step.getValue().policyId()).isEqualTo(23L);
        assertThat(step.getValue().configurationHash()).isEqualTo("a".repeat(64));
        assertThat(step.getValue().userPrompt()).contains("原文", "更简洁", "标题");
        assertThat(step.getValue().userPrompt()).doesNotContain("其他段落");
        assertThat(compiled.step()).isEqualTo(step.getValue());
        assertThat(compiled.inputHash()).isEqualTo("b".repeat(64));
        assertThat(compiled.maximumQuotaUnits()).isEqualByComparingTo("1.2500");
    }

    @Test
    void rejectsMissingPricedDefaultWithoutInvokingOrPersistingAnything() {
        assertThatThrownBy(() -> inputs.compile(context, snapshot(), "更简洁"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.MODEL_PRICE_UNAVAILABLE.getCode()));
        verify(textModels, never()).quote(any(), any());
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
