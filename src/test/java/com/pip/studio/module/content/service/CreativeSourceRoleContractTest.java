package com.pip.studio.module.content.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedImageStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.model.vo.CreativeBriefPreviewVO;
import com.pip.studio.module.content.service.production.ArticleProductionStrategy;
import com.pip.studio.module.content.service.production.ImageProductionStrategy;
import com.pip.studio.module.content.service.production.ImageProductionRetryService;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.material.service.MaterialCreationReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 只检查用途契约、冻结提示与历史兼容，不访问数据库或收费模型。 */
class CreativeSourceRoleContractTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    private final CreativeSourceReferenceService references = new CreativeSourceReferenceService(
            fixtures.validation.getValidator(), mock(OriginalContentFetchService.class),
            mock(MaterialCreationReferenceService.class), mock(LegacyContentMigrationService.class));

    @AfterEach void close() { fixtures.close(); }

    @Test void absentRoleDoesNotChangeHistoricalSourceJson() throws Exception {
        String json = "{\"kind\":\"text\",\"hotspotItemId\":null,\"channelItemId\":null,"
                + "\"materialAssetId\":null,\"url\":null,\"text\":\"原资料\",\"label\":null,\"direction\":null}";
        var source = fixtures.mapper.readValue(json, CreativeSourceInputDTO.class);
        assertThat(source.role()).isNull();
        assertThat(fixtures.mapper.writeValueAsString(source)).isEqualTo(json);
        assertThat(fixtures.mapper.writeValueAsString(references.normalize(List.of(source)).getFirst())).isEqualTo(json);
    }

    @Test void everyRoleIsNormalizedAndEchoedWithoutLosingIt() throws Exception {
        for (var role : CreativeSourceRoleEnum.values()) {
            var source = text(role);
            var normalized = references.normalize(List.of(source)).getFirst();
            assertThat(normalized.role()).isEqualTo(role);
            var json = fixtures.mapper.writeValueAsString(normalized);
            assertThat(fixtures.mapper.readValue(json, CreativeSourceInputDTO.class)).isEqualTo(normalized);
            assertThat(CreativeBriefPreviewVO.SourceVO.from(normalized).role()).isEqualTo(role);
        }
    }

    @Test void invalidOrNumericRolesAreRejected() {
        for (String value : List.of("0", "\"unknown\"", "{}", "true")) {
            assertThatThrownBy(() -> fixtures.mapper.readValue(
                    "{\"kind\":\"text\",\"text\":\"资料\",\"role\":" + value + "}", CreativeSourceInputDTO.class))
                    .isInstanceOf(JsonProcessingException.class);
        }
    }

    @Test void rolesCannotBeSmuggledIntoInspirationOrLinkReferences() {
        var link = new CreativeSourceInputDTO(CreationSourceKindEnum.LINK, null, null, null,
                "https://example.com/article", null, null, null, null, null, null, CreativeSourceRoleEnum.REQUIRED_FACT);
        assertThatThrownBy(() -> references.normalize(List.of(link))).isInstanceOf(BusinessException.class);
    }

    @Test void hotspotOnlyInspirationReferenceIsAccepted() {
        var source = new CreativeSourceInputDTO(CreationSourceKindEnum.INSPIRATION, 101L, null, null,
                null, null, null, null, null, null, null, null);
        assertThat(references.normalize(List.of(source)).getFirst().hotspotItemId()).isEqualTo(101L);
    }

    @Test void inspirationReferenceWithoutHotspotOrChannelIsRejected() {
        var source = new CreativeSourceInputDTO(CreationSourceKindEnum.INSPIRATION, null, null, null,
                null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> references.normalize(List.of(source))).isInstanceOf(BusinessException.class);
    }

    @Test void rolesAreFrozenIntoBothProductionPromptsAndHaveNewVersions() throws Exception {
        var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
        var textQuotes = spy(fixtures.textHash);
        var imageQuotes = spy(fixtures.imageHash);
        var article = new ArticleProductionStrategy(textQuotes, mock(CreativeGenerationOutputService.class),
                fixtures.mapper, fixtures.validation.getValidator(), org.mockito.Mockito.mock(com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService.class));
        var image = new ImageProductionStrategy(imageQuotes, null, null, null, mock(ImageProductionRetryService.class),
                fixtures.documents, null, fixtures.mapper, fixtures.validation.getValidator());
        var source = text(CreativeSourceRoleEnum.REQUIRED_FACT);
        var evidence = new CreativeSourceEvidenceDTO(0, source, "原资料", "", "text/plain",
                CreativeSourceScopeEnum.USER_TEXT, List.of(new CreativeSourceEvidenceDTO.TextFragment(0, 3, "原资料")),
                null, List.of(), "a".repeat(64), "2026-09-30T00:00:00Z", null);
        var snapshot = new CreativeSourceSnapshotDTO(51L, 11L, 42L, 3L, 52L, "b".repeat(64),
                "c".repeat(64), CreativeSourceReaderService.READER_VERSION, List.of(evidence));
        for (String type : List.of("article", "image")) {
            var previous = fixtures.input(type);
            var old = previous.input();
            var input = new CreativeBriefInputDTO(old.entry(), old.creationMode(), old.creationMethod(), old.contentType(),
                    old.presentationSubtype(), old.accountId(), old.sceneKey(), old.intent(), old.requirements(),
                    List.of(source), old.replicaMethod());
            var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.INCOMPLETE, 51L,
                    new CreativeBriefPreviewDTO(input, null, previous.requirements(), List.of(), true, false));
            if (type.equals("article")) {
                doAnswer(call -> new ManagedTextStepQuoteDTO(textQuotes.frozenInputHash(call.getArgument(1)),
                        previous.maximumQuotaUnits())).when(textQuotes).quote(eq(context), any());
                var steps = article.prepareSteps(new ContentProductionInputContextDTO(context, brief, snapshot, null,
                        previous.textSteps().getFirst().policy()));
                var step = steps.textSteps().getFirst();
                assertThat(step.promptVersion()).isEqualTo(ArticleProductionStrategy.EDITORIAL_ARTICLE_PROMPT_VERSION);
                assertThat(step.invocation().systemPrompt()).contains("sources.role", "visualReference", "verificationNotes");
                assertThat(step.invocation().userPrompt()).contains("\"role\":\"requiredFact\"");
            } else {
                doAnswer(call -> new ManagedImageStepQuoteDTO(imageQuotes.frozenInputHash(call.getArgument(1)),
                        previous.maximumQuotaUnits())).when(imageQuotes).quote(eq(context), any());
                var steps = image.prepareSteps(new ContentProductionInputContextDTO(context, brief, snapshot, null,
                        previous.imageSteps().getFirst().policy()));
                var step = steps.imageSteps().getFirst();
                assertThat(step.promptVersion()).isEqualTo(ImageProductionStrategy.ROLE_IMAGE_PROMPT_VERSION);
                assertThat(step.invocation().prompt()).contains("\"role\":\"requiredFact\"", "sources.role", "不混合冲突数字");
            }
        }
    }

    private CreativeSourceInputDTO text(CreativeSourceRoleEnum role) {
        return new CreativeSourceInputDTO(CreationSourceKindEnum.TEXT, null, null, null, null,
                "原资料", null, null, null, null, null, role);
    }
}
