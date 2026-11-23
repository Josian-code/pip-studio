package com.pip.studio.module.inspiration.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.form.CreativeBriefPreviewForm;
import com.pip.studio.module.content.service.CreativeBriefService;
import com.pip.studio.module.content.service.CreativeRequirementService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.inspiration.model.dto.InspirationCreationRefDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSourceContentDTO;
import com.pip.studio.module.inspiration.model.form.SubscriptionExpansionPrepareForm;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionExpansionCreationContextTest {
    private static final WorkspaceRequestContext CONTEXT = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(9L).build();
    @Mock private OriginalContentFetchService originalContent;
    @Mock private AccountProfileService profiles;
    @Mock private CreativeBriefService briefs;
    @Mock private ManagedModelPolicyService policies;
    @Mock private ManagedTextModelInvocationService textService;
    @Mock private CommandService commands;
    @Mock private WorkspaceService workspaces;
    @Spy private Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    @InjectMocks private SubscriptionExpansionService service;

    @Test
    void directionQuoteUsesServerEffectiveOverridesAndGoalWithoutStartingModelOrSavingProfile() throws Exception {
        var overrides = new ObjectMapper().readValue("""
                {"domain":"健康","audience":"新手","writingStyle":"","topics":["营养"]}
                """, CreativeRequirementsDTO.class);
        var input = input(7L, overrides);
        var form = request(input);
        var profile = new AccountProfileSnapshotDTO(11L, 7L, 2, 3, 1, "userConfirmed",
                new AccountProfileSpecDTO("长期定位", "教育", List.of("学习"), "学生", null, null,
                        "专业", null, null, null));
        var requirements = new CreativeRequirementService(validator);
        when(briefs.preview(eq(CONTEXT), any())).thenReturn(new CreativeBriefPreviewDTO(input, profile,
                requirements.merge(requirements.normalize(overrides), profile, CreationContentTypeEnum.ARTICLE),
                List.of(), true, false));
        when(originalContent.creationContent(CONTEXT, null, 21L)).thenReturn(new InspirationSourceContentDTO(
                new InspirationCreationRefDTO(null, 21L, "运动新闻", "article"), "https://example.com/item",
                CreativeSourceScopeEnum.SUMMARY, "已有来源摘要", false, false));
        var policy = new ManagedModelPolicySnapshotDTO(5L, "strategy", "方向策略", null, null, null,
                "a".repeat(64), "b".repeat(64), true, true, 1L);
        when(policies.selectedDefault(any())).thenReturn(policy);
        // 在报价边界中断，证明输入已构造；不进入事务、预算预占或真实模型调用。
        when(textService.quote(eq(CONTEXT), any())).thenThrow(new BusinessException(Code.QUOTA_POLICY_INVALID));

        assertThatThrownBy(() -> service.prepare(CONTEXT, form)).isInstanceOf(BusinessException.class);

        var captured = ArgumentCaptor.forClass(ManagedTextStepInputDTO.class);
        verify(textService).quote(eq(CONTEXT), captured.capture());
        var prompt = new ObjectMapper().readTree(captured.getValue().userPrompt());
        assertThat(prompt.path("creationIntent").asText()).isEqualTo("面向新手介绍跑步");
        assertThat(prompt.path("effectiveRequirements").path("domain").asText()).isEqualTo("健康");
        assertThat(prompt.path("effectiveRequirements").path("audience").asText()).isEqualTo("新手");
        assertThat(prompt.path("effectiveRequirements").path("writingStyle").asText()).isEmpty();
        assertThat(prompt.path("accountProfile").path("domain").asText()).isEqualTo("教育");
        verify(briefs).preview(CONTEXT, new CreativeBriefPreviewForm(11L, 2, 3, input));
        verifyNoInteractions(profiles);
    }

    @Test
    void mismatchBetweenCreationInputAndExplicitAccountStopsBeforeSourceOrModelReads() {
        assertThatThrownBy(() -> service.prepare(CONTEXT, request(input(8L, CreativeRequirementsDTO.empty()))))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(briefs, originalContent, policies, textService, profiles);
    }

    @Test
    void staleProfileFromTheVisibleFormIsRejectedBeforeReadingSource() {
        when(briefs.preview(eq(CONTEXT), any())).thenThrow(new BusinessException(Code.ACCOUNT_VERSION_CONFLICT));
        assertThatThrownBy(() -> service.prepare(CONTEXT, request(input(7L, CreativeRequirementsDTO.empty()))))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(originalContent, policies, textService, profiles);
    }

    @Test
    void oldRequestJsonKeepsItsPermanentIdempotencyShape() throws Exception {
        var old = new SubscriptionExpansionPrepareForm(11L, "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", 21L,
                CreationModeEnum.SOCIAL, 7L, 2, 3, CreationContentTypeEnum.ARTICLE, "本轮要求");
        var tree = new ObjectMapper().readTree(new ObjectMapper().writeValueAsString(old));
        assertThat(tree.has("creationInput")).isFalse();
        assertThat(tree.has("hotspotItemId")).isFalse();
    }

    private CreativeBriefInputDTO input(Long accountId, CreativeRequirementsDTO requirements) {
        return new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.SOCIAL,
                CreationMethodEnum.INSPIRATION, CreationContentTypeEnum.ARTICLE, null, accountId, null,
                "面向新手介绍跑步", requirements, List.of(), null, List.of());
    }

    private SubscriptionExpansionPrepareForm request(CreativeBriefInputDTO input) {
        return new SubscriptionExpansionPrepareForm(11L, "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", 21L,
                CreationModeEnum.SOCIAL, 7L, 2, 3, CreationContentTypeEnum.ARTICLE, "多给几个具体例子", null, input);
    }
}
