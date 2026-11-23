package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisInputDTO;
import com.pip.studio.module.content.entity.TbCreativeReplicaAnalysisInput;
import com.pip.studio.module.content.mapper.TbCreativeReplicaAnalysisInputMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 仅核对分析准备输入；不调用收费模型、预算或真实来源网络。 */
@ExtendWith(MockitoExtension.class)
class CreativeReplicaAnalysisInputServiceTest {
    @Mock private CreativeBriefService briefs;
    @Mock private CreativeSourceSnapshotService sources;
    @Mock private ManagedModelPolicyService policies;
    @Mock private ManagedTextModelInvocationService textModels;
    @Mock private TbCreativeReplicaAnalysisInputMapper inputMapper;
    @InjectMocks private CreativeReplicaAnalysisInputService service;

    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();

    @Test
    void actualExtractedTextIsQuotedAndChangingIntentChangesContext() {
        var reference = link();
        when(briefs.detail(context, 42L)).thenReturn(brief(reference, "讲给新手听"),
                brief(reference, "讲给专家听"));
        when(sources.detail(context, 71L)).thenReturn(snapshot(reference, CreativeSourceScopeEnum.EXTRACTED_TEXT,
                "实际读到的原文段落"));
        when(policies.selectedDefault(CreationModelRoleEnum.STRATEGY))
                .thenReturn(new ManagedModelPolicySnapshotDTO(23L, "test", "策略",
                        CreationModelRoleEnum.STRATEGY, null, null, null, "a".repeat(64), true, true, 1L));
        when(textModels.quote(any(), any())).thenReturn(new ManagedTextStepQuoteDTO("b".repeat(64), BigDecimal.TEN));

        var first = service.compile(context, 42L);
        var changed = service.compile(context, 42L);

        assertThat(first.sourceSnapshotId()).isEqualTo(71L);
        assertThat(first.maximumQuotaUnits()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(first.textInput().userPrompt()).contains("实际读到的原文段落", "讲给新手听");
        assertThat(first.textInput().userPrompt()).doesNotContain("伪造全文");
        assertThat(changed.contextHash()).isNotEqualTo(first.contextHash());
    }

    @Test
    void extractedArticleCanBeAnalyzedForImageCreation() {
        var reference = link();
        when(briefs.detail(context, 42L)).thenReturn(brief(reference, "做一张原创图片",
                CreationContentTypeEnum.IMAGE));
        when(sources.detail(context, 71L)).thenReturn(snapshot(reference, CreativeSourceScopeEnum.EXTRACTED_TEXT,
                "实际读到的原文段落"));
        when(policies.selectedDefault(CreationModelRoleEnum.STRATEGY))
                .thenReturn(new ManagedModelPolicySnapshotDTO(23L, "test", "策略",
                        CreationModelRoleEnum.STRATEGY, null, null, null, "a".repeat(64), true, true, 1L));
        when(textModels.quote(any(), any())).thenReturn(new ManagedTextStepQuoteDTO("b".repeat(64), BigDecimal.TEN));

        assertThat(service.compile(context, 42L).textInput().userPrompt())
                .contains("\"contentType\":\"image\"", "实际读到的原文段落");
    }

    @Test
    void temporaryTextPreferencesReachAnalysisWithInheritanceAndExplicitClearing() throws Exception {
        var reference = link();
        var firstInput = mediaInput(new CreativeRequirementsDTO.TextPreferences("本次结构", null, "  "),
                new CreativeRequirementsDTO.ImagePreferences("本次未采用的图片风格", null));
        var changedInput = mediaInput(new CreativeRequirementsDTO.TextPreferences("另一种结构", null, ""), null);
        when(briefs.detail(context, 42L)).thenReturn(mediaBrief(reference, CreationContentTypeEnum.ARTICLE, firstInput),
                mediaBrief(reference, CreationContentTypeEnum.ARTICLE, changedInput));
        prepareReadableSource(reference);

        var first = service.compile(context, 42L);
        var changed = service.compile(context, 42L);
        var prompt = new ObjectMapper().readTree(first.textInput().userPrompt());
        var text = prompt.path("mediaPreferences").path("text");

        assertThat(text.path("structure").asText()).isEqualTo("本次结构");
        assertThat(text.path("lengthPreference").asText()).isEqualTo("账号篇幅");
        assertThat(text.has("referenceStyle")).isTrue();
        assertThat(text.path("referenceStyle").asText()).isEmpty();
        assertThat(prompt.path("mediaPreferences").has("image")).isFalse();
        assertThat(prompt.path("accountProfile").path("profile").path("mediaPreferences")
                .path("text").path("structure").asText()).isEqualTo("账号结构");
        assertThat(first.textInput().systemPrompt()).contains("空字符串或空列表表示本次明确清空", "不从 accountProfile 恢复原值");
        assertThat(changed.textInputHash()).isNotEqualTo(first.textInputHash());
        assertThat(changed.contextHash()).isNotEqualTo(first.contextHash());
        verify(textModels, never()).invoke(any(), any(), any(), any(), any(), any());
    }

    @Test
    void temporaryImagePreferencesReachAnalysisWithoutRevivingClearedStyle() throws Exception {
        var reference = link();
        var requirements = mediaInput(new CreativeRequirementsDTO.TextPreferences("未采用的文字结构", null, null),
                new CreativeRequirementsDTO.ImagePreferences("", "本次留白构图"));
        when(briefs.detail(context, 42L)).thenReturn(mediaBrief(reference, CreationContentTypeEnum.IMAGE, requirements));
        prepareReadableSource(reference);

        var compiled = service.compile(context, 42L);
        var prompt = new ObjectMapper().readTree(compiled.textInput().userPrompt());

        assertThat(prompt.path("mediaPreferences").path("image").has("style")).isTrue();
        assertThat(prompt.path("mediaPreferences").path("image").path("style").asText()).isEmpty();
        assertThat(prompt.path("requirements").path("visualStyle").asText()).isEmpty();
        assertThat(prompt.path("mediaPreferences").path("image").path("composition").asText()).isEqualTo("本次留白构图");
        assertThat(prompt.path("mediaPreferences").has("text")).isFalse();
        assertThat(compiled.textInput().systemPrompt()).contains("不补回未采用的媒体偏好");
        verify(textModels, never()).invoke(any(), any(), any(), any(), any(), any());
    }

    @Test
    void titleOnlySourceCannotClaimToHaveAnalyzedOriginal() {
        var reference = link();
        when(briefs.detail(context, 42L)).thenReturn(brief(reference, "讲给新手听"));
        when(sources.detail(context, 71L)).thenReturn(snapshot(reference, CreativeSourceScopeEnum.TITLE, ""));

        assertThatThrownBy(() -> service.compile(context, 42L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(policies, textModels);
    }

    @Test
    void changedReferenceCannotReusePreviouslyAdoptedEvidence() {
        var reference = link();
        var another = new CreativeSourceInputDTO(CreationSourceKindEnum.LINK, null, null, null,
                "https://example.org/other", null, "另一篇", null, null, null);
        when(briefs.detail(context, 42L)).thenReturn(brief(another, "讲给新手听"));
        when(sources.detail(context, 71L)).thenReturn(snapshot(reference, CreativeSourceScopeEnum.EXTRACTED_TEXT,
                "实际读到的原文段落"));

        assertThatThrownBy(() -> service.compile(context, 42L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(policies, textModels);
    }

    @Test
    void unsupportedOutputCannotStartBillableAnalysis() {
        var reference = link();
        for (var type : List.of(CreationContentTypeEnum.VIDEO, CreationContentTypeEnum.AUDIO)) {
            when(briefs.detail(context, 42L)).thenReturn(brief(reference, "讲给新手听", type));
            assertThatThrownBy(() -> service.compile(context, 42L))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                            .isEqualTo(com.pip.studio.common.code.Code.CREATIVE_GENERATION_UNSUPPORTED.getCode()));
        }
        verifyNoInteractions(sources, policies, textModels);
    }

    @Test
    void originalRequestIdentityCanBeRecoveredWithoutRecompiling() throws Exception {
        var row = frozenRow();
        when(inputMapper.selectOne(any())).thenReturn(row);
        when(sources.detail(context, 71L)).thenReturn(new CreativeSourceSnapshotDTO(
                71L, 11L, 42L, 3L, null, "source-input", "b".repeat(64), "reader", List.of()));
        when(textModels.frozenInputHash(any())).thenReturn("d".repeat(64));

        var recovered = replayService().frozenByRequest(context, "analysis-123");

        assertThat(recovered.id()).isEqualTo(81L);
        assertThat(recovered.input().briefId()).isEqualTo(42L);
        assertThat(recovered.input().textInput().systemPrompt()).isEqualTo("system");
        assertThat(recovered.input().textInput().userPrompt()).isEqualTo("source");
        assertThat(recovered.input().contextHash()).isEqualTo("c".repeat(64));
        assertThat(recovered.input().textInputHash()).isEqualTo("d".repeat(64));
        assertThat(recovered.inputHash()).isEqualTo(row.getInputHash());
        verify(textModels, never()).quote(any(), any());
        verifyNoInteractions(briefs, policies);
    }

    @Test
    void mismatchedStoredRequestIdentityCannotBeReplayed() throws Exception {
        var row = frozenRow();
        row.setRequestHash("f".repeat(64));
        when(inputMapper.selectOne(any())).thenReturn(row);

        assertThatThrownBy(() -> replayService().frozenByRequest(context, "analysis-123"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CREATIVE_BRIEF_REQUEST_CONFLICT.getCode()));
        verifyNoInteractions(sources, textModels, briefs, policies);
    }

    @Test
    void sourceFromAnotherBriefCannotReplayTheFrozenAnalysisEvenWithTheSameHash() throws Exception {
        when(inputMapper.selectOne(any())).thenReturn(frozenRow());
        when(sources.detail(context, 71L)).thenReturn(new CreativeSourceSnapshotDTO(
                71L, 11L, 99L, 3L, null, "source-input", "b".repeat(64), "reader", List.of()));

        assertThatThrownBy(() -> replayService().frozenByRequest(context, "analysis-123"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CREATIVE_BRIEF_DATA_INVALID.getCode()));
        verifyNoInteractions(briefs, policies, textModels);
    }

    @Test
    void mismatchedSourceIdentityCannotReplayTheFrozenAnalysis() throws Exception {
        when(inputMapper.selectOne(any())).thenReturn(frozenRow());
        when(sources.detail(context, 71L)).thenReturn(new CreativeSourceSnapshotDTO(
                72L, 11L, 42L, 3L, null, "source-input", "b".repeat(64), "reader", List.of()));

        assertThatThrownBy(() -> replayService().frozenByRequest(context, "analysis-123"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CREATIVE_BRIEF_DATA_INVALID.getCode()));
        verifyNoInteractions(briefs, policies, textModels);
    }

    private CreativeReplicaAnalysisInputService replayService() {
        return new CreativeReplicaAnalysisInputService(briefs, sources, policies, textModels,
                inputMapper, new ObjectMapper());
    }

    private void prepareReadableSource(CreativeSourceInputDTO reference) {
        when(sources.detail(context, 71L)).thenReturn(snapshot(reference, CreativeSourceScopeEnum.EXTRACTED_TEXT,
                "实际读到的原文段落"));
        when(policies.selectedDefault(CreationModelRoleEnum.STRATEGY))
                .thenReturn(new ManagedModelPolicySnapshotDTO(23L, "test", "策略",
                        CreationModelRoleEnum.STRATEGY, null, null, null, "a".repeat(64), true, true, 1L));
        when(textModels.quote(any(), any())).thenAnswer(call -> new ManagedTextStepQuoteDTO(
                DigestUtil.sha256Hex(JsonPayloads.toJsonString(call.<ManagedTextStepInputDTO>getArgument(1))), BigDecimal.TEN));
    }

    private CreativeRequirementsDTO mediaInput(CreativeRequirementsDTO.TextPreferences text,
            CreativeRequirementsDTO.ImagePreferences image) {
        return new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                new CreativeRequirementsDTO.MediaPreferences(text, image));
    }

    private CreativeBriefSnapshotDTO mediaBrief(CreativeSourceInputDTO reference, CreationContentTypeEnum type,
            CreativeRequirementsDTO requirements) {
        var profile = new AccountProfileSnapshotDTO(11L, 21L, 1, 1, AccountProfileSpecDTO.SCHEMA_VERSION, "userConfirmed",
                new AccountProfileSpecDTO("账号定位", "教育", List.of(), "新手", "zh-CN", null, null, "账号通用视觉风格", null,
                        new AccountProfileSpecDTO.MediaPreferences(
                                new AccountProfileSpecDTO.TextPreferences("账号结构", "账号篇幅", "账号引用方式"),
                                new AccountProfileSpecDTO.ImagePreferences("账号图片风格", "账号构图", null, null), null, null, null)));
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var merger = new CreativeRequirementService(validation.getValidator());
            var normalized = merger.normalize(requirements);
            var input = new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.SOCIAL,
                    CreationMethodEnum.REPLICA, type, null, 21L, null, "自己的原创主题", normalized, List.of(reference), null);
            return new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.INCOMPLETE, 71L,
                    new CreativeBriefPreviewDTO(input, profile, merger.merge(normalized, profile, type), List.of(), true, false));
        }
    }

    private TbCreativeReplicaAnalysisInput frozenRow() throws Exception {
        var mapper = new ObjectMapper();
        var identity = mapper.createObjectNode().put("workspaceId", 11L).put("operatorId", 12L)
                .put("briefId", 42L).put("briefVersion", 3L);
        var input = new CreativeReplicaAnalysisInputDTO(42L, 3L, 71L, "b".repeat(64),
                "c".repeat(64), new ManagedTextStepInputDTO(1, 23L, "a".repeat(64),
                "system", "source", 0.3D), "d".repeat(64), BigDecimal.TEN);
        var json = mapper.writeValueAsString(input);
        var row = new TbCreativeReplicaAnalysisInput();
        row.setId(81L);
        row.setWorkspaceId(11L);
        row.setCreateUserId(12L);
        row.setRequestId("analysis-123");
        row.setRequestHash(DigestUtil.sha256Hex(identity.toString()));
        row.setBriefId(42L);
        row.setBriefHeadVersion(3L);
        row.setSourceSnapshotId(71L);
        row.setSourceSnapshotHash("b".repeat(64));
        row.setContextHash("c".repeat(64));
        row.setTextInputHash("d".repeat(64));
        row.setInputHash(DigestUtil.sha256Hex(json));
        row.setInputJson(json);
        return row;
    }

    private CreativeSourceInputDTO link() {
        return new CreativeSourceInputDTO(CreationSourceKindEnum.LINK, null, null, null,
                "https://example.org/article", null, "伪造全文", null, null, null);
    }

    private CreativeBriefSnapshotDTO brief(CreativeSourceInputDTO reference, String intent) {
        return brief(reference, intent, CreationContentTypeEnum.ARTICLE);
    }

    private CreativeBriefSnapshotDTO brief(CreativeSourceInputDTO reference, String intent,
            CreationContentTypeEnum contentType) {
        var input = new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.GENERAL,
                CreationMethodEnum.REPLICA, contentType, null, null, null, intent,
                CreativeRequirementsDTO.empty(), List.of(reference), null);
        var preview = new CreativeBriefPreviewDTO(input, null,
                new CreativeRequirementMergeDTO(CreativeRequirementsDTO.empty(), List.of(), List.of(), null),
                List.of(), true, false);
        return new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.INCOMPLETE, 71L, preview);
    }

    private CreativeSourceSnapshotDTO snapshot(CreativeSourceInputDTO reference, CreativeSourceScopeEnum scope,
            String text) {
        var fragments = text.isEmpty() ? List.<CreativeSourceEvidenceDTO.TextFragment>of()
                : List.of(new CreativeSourceEvidenceDTO.TextFragment(0, text.length(), text));
        var evidence = new CreativeSourceEvidenceDTO(0, reference, "实际标题", reference.url(), "article", scope,
                fragments, null, List.of(), "hash", "2026-09-26T00:00:00Z", null);
        return new CreativeSourceSnapshotDTO(71L, 11L, 42L, 2L, 91L, "input", "source", "reader", List.of(evidence));
    }
}
