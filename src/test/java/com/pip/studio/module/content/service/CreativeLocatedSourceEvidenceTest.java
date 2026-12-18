package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.billing.model.dto.QuotaStepSnapshotDTO;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.service.production.ArticleProductionStrategy;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 真实偏移与输出引文的纯静态契约；不启动数据库、供应商调用或计量。 */
class CreativeLocatedSourceEvidenceTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    private final CreativeSourceReaderService reader = new CreativeSourceReaderService(null, null, null, null);
    private final CreativeGenerationOutputService outputs = new CreativeGenerationOutputService(fixtures.mapper,
            fixtures.validation.getValidator(), fixtures.documents);

    @AfterEach void close() { fixtures.close(); }

    @Test void newReaderRetainsExactOffsetsAndOldReaderKeepsItsOneFragment() {
        String text = "第一段\r\n\r\n第二段\n第三段🙂";
        var source = source(text, null);
        var old = reader.read(context(), source, 0, CreativeSourceReaderService.READER_VERSION);
        var current = reader.read(context(), source, 0, CreativeSourceReaderService.LOCATED_READER_VERSION);
        assertThat(old.fragments()).containsExactly(new CreativeSourceEvidenceDTO.TextFragment(0, text.length(), text));
        assertThat(current.fragments()).hasSize(3);
        assertThat(current.contentHash()).isEqualTo(old.contentHash());
        for (var fragment : current.fragments()) {
            assertThat(text.substring(fragment.start(), fragment.end())).isEqualTo(fragment.text());
        }
    }

    @Test void fragmentBudgetRetainsTheRemainingTextInsteadOfSilentlyDroppingIt() {
        String text = String.join("\n", java.util.Collections.nCopies(210, "内容"));
        var evidence = reader.read(context(), source(text, null), 0, CreativeSourceReaderService.LOCATED_READER_VERSION);
        assertThat(evidence.fragments()).hasSize(200);
        var tail = evidence.fragments().getLast();
        assertThat(tail.text()).isEqualTo(text.substring(tail.start()));
        assertThat(tail.end()).isEqualTo(text.length());
    }

    @Test void locatedOutputAcceptsOnlyAnExactFrozenExcerptAndActualCandidateSentence() throws Exception {
        var input = input(CreativeSourceRoleEnum.REQUIRED_FACT);
        var ref = reference(4, 12, "收入100万元。", "收入为100万元。");
        var result = outputs.validate(input, result(List.of(ref)));
        assertThat(result.factReferences()).containsExactly(ref);
    }

    @Test void inventedExcerptWrongOffsetsMissingClaimAndVisualFactsAreRejected() throws Exception {
        var input = input(CreativeSourceRoleEnum.REQUIRED_FACT);
        for (var ref : List.of(
                reference(4, 12, "收入999万元。", "收入为100万元。"),
                reference(5, 13, "收入100万元。", "收入为100万元。"),
                reference(4, 12, "收入100万元。", "不存在的正文"),
                new CreativeFactReferenceDTO(1, 4, 12, "收入100万元。", "收入为100万元。"))) {
            assertThatThrownBy(() -> outputs.validate(input, result(List.of(ref)))).isInstanceOf(BusinessException.class);
        }
        var visual = input(CreativeSourceRoleEnum.VISUAL_REFERENCE);
        assertThatThrownBy(() -> outputs.validate(visual, result(List.of(
                reference(4, 12, "收入100万元。", "收入为100万元。"))))).isInstanceOf(BusinessException.class);
    }

    @Test void newProtocolRequiresAReferenceArrayButAllowsExplicitlyNoSupportedFacts() throws Exception {
        var input = input(null);
        String prompt = input.textSteps().getFirst().invocation().systemPrompt();
        String example = prompt.lines().filter(line -> line.startsWith("{\"schemaVersion\"") && line.contains("\"factReferences\""))
                .findFirst().orElseThrow();
        var sample = fixtures.mapper.readValue(example, CreativeArticleOutputDTO.class);
        assertThat(fixtures.validation.getValidator().validate(sample)).isEmpty();
        assertThat(sample.factReferences()).isEmpty();
        assertThat(outputs.validate(input, result(List.of())).factReferences()).isEmpty();
        assertThatThrownBy(() -> outputs.validate(input, result(null))).isInstanceOf(BusinessException.class);
    }

    @Test void mediaOverridePromptKeepsConfirmedReplicaOutputSemantics() throws Exception {
        var frozen = input(CreativeSourceRoleEnum.REQUIRED_FACT);
        var original = frozen.input();
        var requirements = new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                new CreativeRequirementsDTO.MediaPreferences(new CreativeRequirementsDTO.TextPreferences("先结论", null, null), null));
        var replica = new CreativeBriefInputDTO(original.entry(), original.creationMode(), CreationMethodEnum.REPLICA,
                original.contentType(), original.presentationSubtype(), null, null, original.intent(), requirements,
                original.sources(), new CreativeReplicaMethodDTO(ReplicaMethodModeEnum.SKIP, null,
                    frozen.source().snapshotId(), frozen.source().snapshotHash(), "a".repeat(64)));
        var step = frozen.textSteps().getFirst();
        var overrideStep = new CreativeFrozenInputDTO.TextStep(step.stepKey(), ArticleProductionStrategy.OVERRIDE_MEDIA_ARTICLE_PROMPT_VERSION,
                step.outputContract(), step.policy(), step.invocation(), step.quote());
        var output = outputs.validate(replaceTextStep(frozen, overrideStep, replica), result(List.of()));
        assertThat(output.sourceThinking()).isEmpty();
    }

    @Test void locatesOnlyUniqueExcerptsAndPreservesTheDraftWhenAnExcerptIsUnverified() throws Exception {
        var frozen = input(CreativeSourceRoleEnum.REQUIRED_FACT);
        var step = frozen.textSteps().getFirst();
        var current = replaceTextStep(frozen, new CreativeFrozenInputDTO.TextStep(step.stepKey(),
                ArticleProductionStrategy.WRITING_ARTICLE_PROMPT_VERSION, ArticleProductionStrategy.EXCERPT_OUTPUT_CONTRACT,
                step.policy(), step.invocation(), step.quote()));
        var invocation = ArticleContentPlanServiceTest.invocation("""
                {"schemaVersion":1,"contentType":"article","title":"作品","markdown":"收入为100万元。",
                 "sourceThinking":[],"verificationNotes":[],"factReferences":[
                 {"sourceOrdinal":0,"excerpt":"收入100万元。","claim":"收入为100万元。"},
                 {"sourceOrdinal":0,"excerpt":"收入999万元。","claim":"收入为100万元。"},
                 {"sourceOrdinal":0,"excerpt":"0","claim":"收入为100万元。"}]}
                """, "stop");
        var output = outputs.validateWorkspace(current, invocation);
        assertThat(output.factReferences()).containsExactly(reference(4, 12, "收入100万元。", "收入为100万元。"));
        assertThat(output.markdown()).isEqualTo("收入为100万元。");
        assertThat(output.verificationNotes()).singleElement().asString().contains("核实");
    }

    @Test void articlePromptAndOutputContractsCannotBeMixed() throws Exception {
        var valid = input(CreativeSourceRoleEnum.REQUIRED_FACT);
        var original = valid.textSteps().getFirst();

        var ordinaryOutputWithLocatedPrompt = new CreativeFrozenInputDTO.TextStep(
                original.stepKey(), original.promptVersion(), ArticleProductionStrategy.ARTICLE_OUTPUT_CONTRACT,
                original.policy(), original.invocation(), original.quote());
        assertThatThrownBy(() -> strategyFor(valid).validateFrozen(
                replaceTextStep(valid, ordinaryOutputWithLocatedPrompt))).isInstanceOf(BusinessException.class);

        var locatedOutputWithOrdinaryPrompt = new CreativeFrozenInputDTO.TextStep(
                original.stepKey(), ArticleProductionStrategy.ARTICLE_PROMPT_VERSION,
                ArticleProductionStrategy.LOCATED_ARTICLE_OUTPUT_CONTRACT, original.policy(),
                original.invocation(), original.quote());
        assertThatThrownBy(() -> strategyFor(valid).validateFrozen(
                replaceTextStep(valid, locatedOutputWithOrdinaryPrompt))).isInstanceOf(BusinessException.class);

        var factInput = new CreativeBriefInputDTO(
                valid.input().entry(), valid.input().creationMode(), valid.input().creationMethod(),
                valid.input().contentType(), valid.input().presentationSubtype(), valid.input().accountId(),
                valid.input().sceneKey(), valid.input().intent(), valid.input().requirements(), valid.input().sources(),
                valid.input().replicaMethod(),
                List.of(new CreativeFactDecisionDTO("revenue", 0, null, 51L, "c".repeat(64), 3L)));
        var factStep = new CreativeFrozenInputDTO.TextStep(
                original.stepKey(), ArticleProductionStrategy.FACT_ARTICLE_PROMPT_VERSION,
                ArticleProductionStrategy.LOCATED_ARTICLE_OUTPUT_CONTRACT, original.policy(),
                original.invocation(), original.quote());
        var factFrozen = replaceTextStep(valid, factStep, factInput);
        assertThatCode(() -> strategyFor(factFrozen).validateFrozen(factFrozen)).doesNotThrowAnyException();
    }

    private ArticleProductionStrategy strategyFor(CreativeFrozenInputDTO ignored) {
        return new ArticleProductionStrategy(fixtures.textHash, outputs, fixtures.mapper,
                fixtures.validation.getValidator(), org.mockito.Mockito.mock(com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService.class));
    }

    private CreativeFrozenInputDTO replaceTextStep(CreativeFrozenInputDTO value,
            CreativeFrozenInputDTO.TextStep step) {
        return replaceTextStep(value, step, value.input());
    }

    private CreativeFrozenInputDTO replaceTextStep(CreativeFrozenInputDTO value,
            CreativeFrozenInputDTO.TextStep step, CreativeBriefInputDTO input) {
        return new CreativeFrozenInputDTO(value.schemaVersion(), value.workspaceId(), value.briefId(),
                value.briefHeadVersion(), input, value.accountProfile(), value.requirements(), value.source(),
                value.platform(), List.of(step), value.imageSteps(), value.maximumQuotaUnits(), value.productionRef());
    }

    private CreativeSourceInputDTO source(String text, CreativeSourceRoleEnum role) {
        return new CreativeSourceInputDTO(CreationSourceKindEnum.TEXT, null, null, null, null,
                text, null, null, null, null, null, role);
    }

    private CreativeFrozenInputDTO input(CreativeSourceRoleEnum role) throws Exception {
        var old = fixtures.input("article");
        var original = old.input();
        var source = source("标题\n\n收入100万元。", role);
        var input = new CreativeBriefInputDTO(original.entry(), original.creationMode(), original.creationMethod(),
                original.contentType(), original.presentationSubtype(), null, null, original.intent(),
                original.requirements(), List.of(source), null);
        var evidence = reader.read(context(), source, 0, CreativeSourceReaderService.LOCATED_READER_VERSION);
        var snapshot = new CreativeSourceSnapshotDTO(51L, 11L, 42L, 3L, 52L, "b".repeat(64),
                "c".repeat(64), CreativeSourceReaderService.LOCATED_READER_VERSION, List.of(evidence));
        var quotes = spy(fixtures.textHash);
        var strategy = new ArticleProductionStrategy(quotes, outputs, fixtures.mapper, fixtures.validation.getValidator(), org.mockito.Mockito.mock(com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService.class));
        doAnswer(call -> new ManagedTextStepQuoteDTO(quotes.frozenInputHash(call.getArgument(1)),
                old.maximumQuotaUnits())).when(quotes).quote(any(), any());
        var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.INCOMPLETE, 51L,
                new CreativeBriefPreviewDTO(input, null, old.requirements(), List.of(), true, false));
        var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context(), brief, snapshot, null,
                old.textSteps().getFirst().policy()));
        assertThat(steps.textSteps().getFirst().outputContract()).isEqualTo(ArticleProductionStrategy.LOCATED_ARTICLE_OUTPUT_CONTRACT);
        assertThat(steps.textSteps().getFirst().invocation().systemPrompt()).contains("factReferences", "locatedFragments");
        var frozen = new CreativeFrozenInputDTO(2, 11L, 42L, 3L, input, null, old.requirements(),
                new CreativeFrozenInputDTO.SourceRef(51L, "c".repeat(64), "b".repeat(64),
                        snapshot.readerVersion(), List.of(new CreativeFrozenInputDTO.SourceScope(0, evidence.readableScope(), List.of()))),
                null, steps.textSteps(), List.of(), old.maximumQuotaUnits(), strategy.descriptor().ref());
        strategy.validateFrozen(frozen);
        return frozen;
    }

    private CreativeFactReferenceDTO reference(int start, int end, String excerpt, String claim) {
        return new CreativeFactReferenceDTO(0, start, end, excerpt, claim);
    }

    private ManagedTextStepResultDTO result(List<CreativeFactReferenceDTO> references) throws Exception {
        var output = new CreativeArticleOutputDTO(1, CreationContentTypeEnum.ARTICLE, "作品",
                "收入为100万元。", List.of(), List.of(), references);
        var evidence = new TextModelCallEvidenceDTO(
                "test",
                ModelCallObservationStatusEnum.RETURNED,
                ModelUsageEvidenceStatusEnum.REPORTED,
                null,
                "test-model",
                "stop",
                true,
                true,
                java.util.Map.of());
        return new ManagedTextStepResultDTO(new TextModelInvocationDTO("text_openai",
                fixtures.mapper.writeValueAsString(output), evidence), null,
                new ModelStepMeteringResultDTO(null, new QuotaStepSnapshotDTO(
                        null, null, null, "test", null, null, null)));
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    }
}
