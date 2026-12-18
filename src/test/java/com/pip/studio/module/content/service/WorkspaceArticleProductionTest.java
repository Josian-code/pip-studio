package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.*;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.service.*;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.model.vo.CreativeBriefPreparationVO;
import com.pip.studio.module.content.service.production.ArticleProductionStrategy;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkspaceArticleProductionTest {
    @Test void acceptsFrozenV12WithOriginalPlanVersionWithoutReprojectingItsPrompt() throws Exception {
        try (var f = new ContentProductionFixtures()) {
            var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
            var workspace = mock(WorkspaceTextModelInvocationService.class);
            when(workspace.defaultModel(context, CreationModelRoleEnum.STRATEGY)).thenReturn(model(CreationModelRoleEnum.STRATEGY, 22L));
            var strategy = new ArticleProductionStrategy(mock(ManagedTextModelInvocationService.class),
                    mock(CreativeGenerationOutputService.class), f.mapper, f.validation.getValidator(), workspace);
            var original = f.input("article");
            var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                    new CreativeBriefPreviewDTO(original.input(), null, original.requirements(), List.of(), true, false));
            var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, null, null, null,
                    model(CreationModelRoleEnum.EXECUTOR, 21L)));
            var frozen = new CreativeFrozenInputDTO(3, 11L, 42L, 3L, original.input(), null, original.requirements(),
                    null, null, steps.textSteps(), List.of(), null, strategy.descriptor().ref());
            var tree = f.mapper.valueToTree(frozen);
            String legacyPrompt = "{\"effectiveRequirements\":{\"writingStyle\":\"案例讲解\",\"paragraphCount\":6},"
                    + "\"accountMediaPreferences\":{\"text\":{\"structure\":\"结论先行\"}}}";
            for (int i = 0; i < 2; i++) {
                var step = (com.fasterxml.jackson.databind.node.ObjectNode) tree.path("textSteps").get(i);
                step.put("promptVersion", i == 0 ? ArticleProductionStrategy.RESEARCH_ARTICLE_PROMPT_VERSION
                        : ArticleProductionStrategy.ARTICLE_PLAN_PROMPT_VERSION);
                ((com.fasterxml.jackson.databind.node.ObjectNode) step.path("workspaceInvocation")).put("userPrompt", legacyPrompt);
            }
            var legacy = f.mapper.treeToValue(tree, CreativeFrozenInputDTO.class);
            strategy.validateFrozen(legacy);
            assertThat(legacy.textSteps().getFirst().userPrompt()).isEqualTo(legacyPrompt);
            assertThat(legacy.textSteps().get(1).promptVersion()).isEqualTo("article-content-plan-v1");
            strategy.validateFrozen(frozen);
            assertThat(steps.textSteps().getFirst().promptVersion()).isEqualTo("neutral-article-prompt-v15");
            assertThat(steps.textSteps().get(1).promptVersion()).isEqualTo("article-content-plan-v4");
            assertThat(steps.textSteps().getFirst().workspaceInvocation().systemPrompt())
                    .contains("读者读完能多理解", "假悬念", "成稿前静默检查",
                            "不按固定禁词表机械替换", "不编造亲历");
            assertThat(steps.textSteps().get(1).workspaceInvocation().systemPrompt())
                    .contains("目标读者当前关心的问题", "中心判断", "不为吸引注意力强造对立",
                            "不列通用禁词清单", "不规划语气词配额");
            ((com.fasterxml.jackson.databind.node.ObjectNode) tree.path("textSteps").get(0)).put("promptVersion", "neutral-article-prompt-v13");
            ((com.fasterxml.jackson.databind.node.ObjectNode) tree.path("textSteps").get(1)).put("promptVersion", "article-content-plan-v2");
            strategy.validateFrozen(f.mapper.treeToValue(tree, CreativeFrozenInputDTO.class));
            ((com.fasterxml.jackson.databind.node.ObjectNode) tree.path("textSteps").get(0)).put("promptVersion", "neutral-article-prompt-v14");
            ((com.fasterxml.jackson.databind.node.ObjectNode) tree.path("textSteps").get(1)).put("promptVersion", "article-content-plan-v3");
            strategy.validateFrozen(f.mapper.treeToValue(tree, CreativeFrozenInputDTO.class));
        }
    }

    @Test void partialOriginalRequestsResearchButExistingFullTextDoesNot() throws Exception {
        try (var f = new ContentProductionFixtures()) {
            var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
            var workspace = mock(WorkspaceTextModelInvocationService.class);
            when(workspace.defaultModel(context, CreationModelRoleEnum.STRATEGY)).thenReturn(model(CreationModelRoleEnum.STRATEGY, 22L));
            var strategy = new ArticleProductionStrategy(mock(ManagedTextModelInvocationService.class),
                    mock(CreativeGenerationOutputService.class), f.mapper, f.validation.getValidator(), workspace);
            var original = f.input("article");
            var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, 51L,
                    new CreativeBriefPreviewDTO(original.input(), null, original.requirements(), List.of(), true, false));
            var source = new CreativeSourceInputDTO(CreationSourceKindEnum.INSPIRATION, null, 31L, null,
                    null, null, null, null, null, null);
            for (var scope : List.of(CreativeSourceScopeEnum.SUMMARY, CreativeSourceScopeEnum.TITLE, CreativeSourceScopeEnum.EXTRACTED_TEXT)) {
                var evidence = new CreativeSourceEvidenceDTO(0, source, "已知主题", "https://example.org/original", "article", scope,
                        List.of(new CreativeSourceEvidenceDTO.TextFragment(0, 4, "已有内容")), null, List.of(), "a".repeat(64), "now", null);
                var snapshot = new CreativeSourceSnapshotDTO(51L, 11L, 42L, 3L, 52L, "b".repeat(64), "c".repeat(64),
                        CreativeSourceReaderService.LOCATED_READER_VERSION, List.of(evidence));
                var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, snapshot, null, null,
                        model(CreationModelRoleEnum.EXECUTOR, 21L)));
                var planner = steps.textSteps().get(1).workspaceInvocation();
                assertThat(Boolean.TRUE.equals(planner.webSearch())).isEqualTo(scope != CreativeSourceScopeEnum.EXTRACTED_TEXT);
                assertThat(planner.userPrompt()).contains("https://example.org/original", "已知主题", "已有内容");
                assertThat(steps.textSteps().getFirst().workspaceInvocation().webSearch()).isNull();
            }
        }
    }
    @Test void runsRealPlannerBeforeComposeAndReusesPersistedPlanAfterInterruption() throws Exception {
        try (var f = new ContentProductionFixtures()) {
            var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
            var workspace = mock(WorkspaceTextModelInvocationService.class);
            var composeModel = model(CreationModelRoleEnum.EXECUTOR, 21L);
            when(workspace.defaultModel(context, CreationModelRoleEnum.STRATEGY)).thenReturn(model(CreationModelRoleEnum.STRATEGY, 22L));
            var output = new CreativeGenerationOutputService(f.mapper, f.validation.getValidator(), f.documents);
            var strategy = new ArticleProductionStrategy(mock(ManagedTextModelInvocationService.class), output,
                    f.mapper, f.validation.getValidator(), workspace);
            var original = f.input("article");
            var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                    new CreativeBriefPreviewDTO(original.input(), null, original.requirements(), List.of(), true, false));
            var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, null, null, null, composeModel));
            var frozen = new CreativeFrozenInputDTO(3, 11L, 42L, 3L, original.input(), null, original.requirements(),
                    null, null, steps.textSteps(), List.of(), null, strategy.descriptor().ref());
            var version = new CreativeBriefVersionDTO(51L, 1L, 4L, new CreativeBriefPreparationDTO(frozen, "b".repeat(64)));
            var lease = new JobExecutionLeaseDTO(71L, 11L, 61L, 12L, null, "content.article.generate", "worker", "token", "trace");
            var execution = new ContentProductionExecutionContextDTO(context, lease, null, null, version, null);
            var planResult = ArticleContentPlanServiceTest.invocation(ArticleContentPlanServiceTest.reply(), "stop");
            var plan = ArticleContentPlanService.read(f.mapper, planResult);
            var plannerInput = steps.textSteps().get(1).workspaceInvocation();
            when(workspace.invoke(context, lease, "article.plan", plannerInput)).thenReturn(planResult);
            when(workspace.invoke(eq(context), eq(lease), eq("article.compose"), any())).thenReturn(
                    ArticleContentPlanServiceTest.invocation("""
                            {"schemaVersion":1,"contentType":"article","title":"适用边界","markdown":"需要根据团队的真实条件判断适用流程。",
                            "sourceThinking":[],"verificationNotes":[]}
                            """, "stop"));
            clearInvocations(workspace);
            var result = strategy.execute(execution);
            assertThat(result.document().contentPlan()).isEqualTo(plan);
            assertThat(result.meteringStatus()).isNull();
            var order = inOrder(workspace);
            order.verify(workspace).resultArtifact(lease, "article.plan", plannerInput);
            order.verify(workspace).invoke(context, lease, "article.plan", plannerInput);
            order.verify(workspace).storeResultArtifact(lease, "article.plan", plannerInput, plan);
            var actualCompose = org.mockito.ArgumentCaptor.forClass(WorkspaceTextStepInputDTO.class);
            order.verify(workspace).invoke(eq(context), eq(lease), eq("article.compose"), actualCompose.capture());
            assertThat(f.mapper.readTree(actualCompose.getValue().userPrompt()).get("contentPlan")).isEqualTo(plan);
            assertThat(actualCompose.getValue().model()).isEqualTo(composeModel);
            assertThat(f.mapper.readTree(steps.textSteps().getFirst().userPrompt()).has("contentPlan")).isFalse();
            when(workspace.resultArtifact(lease, "article.plan", plannerInput)).thenReturn(plan);
            clearInvocations(workspace);
            strategy.execute(execution);
            verify(workspace, never()).invoke(context, lease, "article.plan", plannerInput);
            verify(workspace, never()).storeResultArtifact(any(), any(), any(), any());
            verify(workspace).invoke(eq(context), eq(lease), eq("article.compose"), any());
        }
    }

    private ModelSelectionPreviewDTO model(CreationModelRoleEnum role, Long id) {
        return new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.WORKSPACE, id, 3L, "a".repeat(64),
                "用户模型", "model", ModelConnectionProtocolEnum.TEXT_OPENAI, ModelSelectionReasonEnum.CONFIGURED, "", null, null);
    }

    @Test void freezesOriginalConditionsWithoutInventingManagedPriceOrReplacingProfile() throws Exception {
        try (var fixtures = new ContentProductionFixtures()) {
            var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
            var selections = mock(CreationModelSelectionService.class);
            var managed = mock(ManagedTextModelInvocationService.class);
            var runtime = mock(TextModelRuntimeService.class);
            var workspace = new WorkspaceTextModelInvocationService(selections, runtime, mock(JobService.class),
                    fixtures.mapper, fixtures.validation.getValidator());
            var model = new ModelSelectionPreviewDTO(CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE,
                    21L, 3L, "a".repeat(64), "自己的模型", "model", ModelConnectionProtocolEnum.TEXT_OPENAI,
                    ModelSelectionReasonEnum.CONFIGURED, "", null, null);
            when(selections.preview(context, CreationModelRoleEnum.EXECUTOR, CreationModelSourceEnum.WORKSPACE, 21L)).thenReturn(model);
            var planner = new ModelSelectionPreviewDTO(CreationModelRoleEnum.STRATEGY, CreationModelSourceEnum.WORKSPACE,
                    22L, 4L, "c".repeat(64), "规划模型", "planner", ModelConnectionProtocolEnum.TEXT_OPENAI,
                    ModelSelectionReasonEnum.CONFIGURED, "", null, null);
            when(selections.workspaceDefault(context, CreationModelRoleEnum.STRATEGY)).thenReturn(planner);
            when(selections.preview(context, CreationModelRoleEnum.STRATEGY, CreationModelSourceEnum.WORKSPACE, 22L)).thenReturn(planner);
            var strategy = new ArticleProductionStrategy(managed, mock(CreativeGenerationOutputService.class),
                    fixtures.mapper, fixtures.validation.getValidator(), workspace);
            var original = fixtures.input("article");
            var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                    new CreativeBriefPreviewDTO(original.input(), null, original.requirements(), List.of(), true, false));
            var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, null, null, null, model));
            var frozen = new CreativeFrozenInputDTO(3, 11L, 42L, 3L, original.input(), null, original.requirements(),
                    null, null, steps.textSteps(), List.of(), null, strategy.descriptor().ref());
            strategy.validateFrozen(frozen);
            assertThat(frozen.usesWorkspaceModel()).isTrue();
            assertThat(frozen.textSteps()).hasSize(2);
            assertThat(frozen.textSteps().get(1).stepKey()).isEqualTo("article.plan");
            assertThat(frozen.textSteps().get(1).workspaceInvocation().model()).isEqualTo(planner);
            var step = frozen.textSteps().getFirst();
            assertThat(step.policy()).isNull();
            assertThat(step.quote()).isNull();
            assertThat(step.workspaceInvocation().model()).isEqualTo(model);
            assertThat(step.userPrompt()).contains(original.input().intent());
            var view = CreativeBriefPreparationVO.from(new CreativeBriefPreparationDTO(frozen, "b".repeat(64)));
            assertThat(view.maximumQuotaUnits()).isNull();
            assertThat(view.textSteps().getFirst().maximumQuotaUnits()).isNull();
            assertThat(view.textSteps().getFirst().model().source()).isEqualTo(CreationModelSourceEnum.WORKSPACE);
            assertThat(view.textSteps().getFirst().model().textPrice()).isNull();
            verifyNoInteractions(managed, runtime);
        }
    }
}
