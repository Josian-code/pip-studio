package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.module.content.model.dto.CreativeArticleOutputDTO;
import com.pip.studio.module.content.model.dto.CreativeFactReferenceDTO;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArticleEvidenceReviewTest {
    @Test
    void locatedExcerptDoesNotProveUniversalClaim() {
        var input = new CreativeArticleOutputDTO(1, CreationContentTypeEnum.ARTICLE, "时间变动",
                "全市每天开放到21:00", List.of(), List.of("作者待核对"),
                List.of(new CreativeFactReferenceDTO(0, 0, 4, "总馆周五", "全市每天开放到21:00")));
        var output = ArticleEvidenceReview.review(input, List.of("分馆时间不变"), List.of());
        assertEquals(input.markdown(), output.markdown());
        assertEquals(input.factReferences(), output.factReferences());
        assertEquals(3, output.verificationNotes().size());
        assertTrue(output.verificationNotes().get(1).contains("全市"));
        assertTrue(output.verificationNotes().get(2).contains("分馆时间不变"));
    }

    @Test
    void highlightsLostCertaintyAndAccountWordingWithoutChangingTheDraft() {
        var source = "仅周五预计延长至21:00";
        var claim = "周五延长至1:00";
        var input = new CreativeArticleOutputDTO(1, CreationContentTypeEnum.ARTICLE, "全网第一",
                claim, List.of(), List.of(), List.of(new CreativeFactReferenceDTO(0, 0, source.length(), source, claim)));
        var output = ArticleEvidenceReview.review(input, List.of(), List.of("全网第一"));
        assertEquals(3, output.verificationNotes().size());
        assertEquals(claim, output.markdown());
        assertTrue(output.verificationNotes().stream().anyMatch(note -> note.contains("标题")));
        var precise = new CreativeArticleOutputDTO(1, CreationContentTypeEnum.ARTICLE, "周五夜读",
                source, List.of(), List.of(), List.of(new CreativeFactReferenceDTO(0, 0, source.length(), source, source)));
        assertTrue(ArticleEvidenceReview.review(precise, List.of(source), List.of("全网第一")).verificationNotes().isEmpty());
    }

    @Test
    void compactPlanDoesNotMutateHistoricalArtifacts() throws Exception {
        var mapper = new ObjectMapper();
        var plan = mapper.readTree("""
                {"core_thesis":"总馆延长开放","reader_payoff":"能否赶上",
                 "sections":[{"heading":"时间","goal":"提醒入馆截止","plan_section_id":"section_01"}],
                 "component_plan":{"enabled":false,"count":0,"items":[]},
                 "visual_plan":{"enabled":false,"count":0,"images":[]},
                 "editor_brief":{"article_brief":{}},"article_brief":{"ending_move":"分馆不变"},"visual_contract":{},
                 "evidence_contract":{"do_not_infer":["分馆调整"]},"webSearch":{"completed":false}}
                """);
        var before = plan.deepCopy();
        var compact = mapper.readTree(ArticleContentPlanService.composeUserPrompt(mapper, "{}", plan, true)).path("contentPlan");
        assertFalse(compact.has("editor_brief"));
        assertFalse(compact.has("article_brief"));
        assertEquals("分馆不变", compact.path("ending_move").asText());
        assertEquals(plan.get("sections"), compact.get("sections"));
        assertEquals(plan.get("evidence_contract"), compact.get("evidence_contract"));
        assertEquals(plan.get("webSearch"), compact.get("webSearch"));
        assertEquals(before, mapper.readTree(ArticleContentPlanService.composeUserPrompt(mapper, "{}", plan)).get("contentPlan"));
    }
}
