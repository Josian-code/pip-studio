package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelUsageEvidenceStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArticleContentPlanServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test void publishedPlanExamplePassesTheSameChecksAsARealModelResponse() {
        var plan = ArticleContentPlanService.read(mapper, invocation(ArticleContentPlanService.htmlSlotPlanOutputSchema(), "stop"));
        assertThat(plan.path("sections")).hasSize(1);
        assertThat(plan.path("visual_plan").path("images")).hasSize(1);
    }

    @Test void keepsObservedSearchSourcesThroughPlanningPersistenceAndComposition() throws Exception {
        var original = invocation(reply(), "stop");
        var search = new com.pip.studio.module.external.ai.model.dto.TextModelWebSearchDTO(true, List.of(
                new com.pip.studio.module.external.ai.model.dto.TextModelWebSearchDTO.Source("公开来源", "https://example.org/source")));
        var result = new TextModelInvocationDTO(original.protocol(), original.reply(), original.evidence(), search);
        var plan = ArticleContentPlanService.read(mapper, result);
        assertThat(plan.path("webSearch")).isEqualTo(mapper.valueToTree(search));
        var composed = mapper.readTree(ArticleContentPlanService.composeUserPrompt(mapper, "{\"sources\":[]}", plan));
        assertThat(composed.path("contentPlan").path("webSearch")).isEqualTo(mapper.valueToTree(search));
        assertThat(ArticleContentPlanService.read(mapper, original).has("webSearch")).isFalse();
    }

    @Test void preservesActualIndependentPlanningAndBindsOriginalWorkbenchSlots() {
        JsonNode plan = readPlan();
        assertThat(plan.path("core_thesis").asText()).isEqualTo("先比较适用边界，再讨论效率");
        assertThat(plan.path("sections").get(0).path("plan_section_id").asText()).isEqualTo("section_01");
        assertThat(plan.path("component_plan").path("items").get(0).path("plan_section_id").asText()).isEqualTo("section_01");
        assertThat(plan.path("visual_plan").path("images").get(0).path("prompt").asText()).isEqualTo("两种工作流程对照，不包含虚构数字");
        assertThat(plan.path("editor_brief").path("account_contract").path("audience_lens").asText()).isEqualTo("小团队负责人");
        String prompt = ArticleContentPlanService.systemPrompt();
        assertThat(prompt).contains(ArticleContentPlanService.htmlSlotPlannerSystemContract(),
                ArticleContentPlanService.htmlSlotPlanComponentRules(), ArticleContentPlanService.htmlSlotPlanOutputSchema());
        assertThat(prompt).contains("目标读者当前关心的问题", "有证据、有适用边界的中心判断",
                "不套固定模板", "evidence_contract.evidence_card", "不推断作者经历",
                "不列通用禁词清单", "不规划语气词配额");
    }

    @Test void secondStageReceivesPlanAlongsideUnchangedFrozenSourceAndRequirements() throws Exception {
        String original = "{\"sources\":[{\"ordinal\":0,\"locatedFragments\":[{\"text\":\"原来源\",\"start\":0,\"end\":3}]}],\"effectiveRequirements\":{\"targetWords\":800}}";
        var composed = mapper.readTree(ArticleContentPlanService.composeUserPrompt(mapper, original, readPlan()));
        var before = mapper.readTree(original);
        assertThat(composed.path("sources")).isEqualTo(before.path("sources"));
        assertThat(composed.path("effectiveRequirements")).isEqualTo(before.path("effectiveRequirements"));
        assertThat(composed.path("contentPlan").path("sections")).hasSize(1);
    }

    @Test void rejectsTruncatedMissingOrOutOfRangePlanWithoutInventingFallback() throws Exception {
        assertThatThrownBy(() -> ArticleContentPlanService.read(mapper, invocation("{}", "stop")))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ArticleContentPlanService.read(mapper, invocation(reply(), "length")))
                .isInstanceOf(BusinessException.class);
        var raw = mapper.readTree(reply());
        ((ObjectNode) raw.path("visual_contract").path("visual_plan").path("images").get(0))
                .put("insert_after_section_index", 2);
        assertThatThrownBy(() -> ArticleContentPlanService.read(mapper, invocation(raw.toString(), "stop")))
                .isInstanceOf(BusinessException.class);
    }

    @Test void documentRevisionRoundTripRetainsPlanAndDefensiveCopy() throws Exception {
        try (var fixtures = new ContentProductionFixtures()) {
            JsonNode plan = readPlan();
            var document = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, "richArticle",
                    "标题", "", "正文", List.of(), null, null, plan);
            String encoded = fixtures.documents.encode(fixtures.documents.validate(document, true));
            var restored = fixtures.documents.read(encoded, fixtures.documents.hash(encoded));
            assertThat(restored.contentPlan()).isEqualTo(plan);
            assertThat(com.pip.studio.module.content.model.vo.ContentDocumentVO.from(restored).contentPlan()).isEqualTo(plan);
            ((ObjectNode) plan).put("core_thesis", "外部修改");
            ((ObjectNode) restored.contentPlan()).put("core_thesis", "返回值修改");
            assertThat(document.contentPlan().path("core_thesis").asText()).isEqualTo("先比较适用边界，再讨论效率");
            assertThat(restored.contentPlan().path("core_thesis").asText()).isEqualTo("先比较适用边界，再讨论效率");
            var old = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, null, "标题", "", "正文", List.of());
            assertThat(fixtures.documents.encode(old)).doesNotContain("contentPlan");
        }
    }

    private JsonNode readPlan() { return ArticleContentPlanService.read(mapper, invocation(reply(), "stop")); }

    static TextModelInvocationDTO invocation(String reply, String finish) {
        return new TextModelInvocationDTO("text_openai", reply, new TextModelCallEvidenceDTO("openai-chat-v1",
                ModelCallObservationStatusEnum.RETURNED, ModelUsageEvidenceStatusEnum.MISSING,
                "response-1", "test-model", finish, true, true, Map.of()));
    }

    static String reply() {
        return """
                {"account_contract":{"audience_lens":"小团队负责人"},
                "article_brief":{"writer_role":"分析者","core_thesis":"先比较适用边界，再讨论效率",
                "reader_payoff":"判断自己的团队适合哪种流程","opening_move":"从已知使用场景切入",
                "source_use":"保留来源限定条件","content_tension":"效率与人工判断的边界",
                "avoid_pattern":"不虚构提升百分比","section_plan":[{"heading":"适用边界","goal":"比较两种流程条件",
                "evidence_anchor":"来源给出的适用条件","target_chars":500}]},
                "evidence_contract":{"do_not_infer":["没有提供实际效率数据"]},
                "visual_contract":{"component_principle":"仅把真正的对照放进表格","summary_points":[],
                "component_plan":{"enabled":true,"count":1,"items":[{"component_id":"cmp_1","component_type":"table",
                "content_goal":"对照适用条件","insert_after_section_index":1,"insert_after_paragraph_index":1}]},
                "visual_plan":{"enabled":true,"count":1,"images":[{"image_id":"img_1","caption":"流程对照示意",
                "prompt":"两种工作流程对照，不包含虚构数字","insert_after_section_index":1,"insert_after_paragraph_index":2}]}}}
                """;
    }
}
