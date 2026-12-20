package com.pip.studio.module.content.service.production;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.content.model.dto.CreativeFactDecisionDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceConflictDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.service.CreativeRequirementService;
import jakarta.validation.Validation;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EditorialPromptTest {
    @Test
    void presetKeepsItsReportingMethodAlongsideHistoricalOutline() {
        var task = mapper.createObjectNode();
        task.putObject("effectiveRequirements").put("writingStyle", "实用指南");
        task.putObject("accountMediaPreferences").putObject("text").put("structure", "先列例外，再说手续");
        ArticleWritingFactors.project(task);
        assertEquals("实用指南；先列例外，再说手续", task.at("/effectiveRequirements/writingStyle").asText());
        assertEquals(ArticleWritingFactors.approach("实用指南"), task.path("writingApproach").asText());
        assertFalse(task.has("accountMediaPreferences"));
    }

    @Test
    void candidateAndRetryUsePublicCopyOnly() throws Exception {
        var retry = new ImageProductionRetryService(null, null, null, null, null, null, null, mapper, null);
        var frozen = mapper.readTree("""
                {"schemaVersion":3,"input":{"intent":"帮我做图，内部先不要发","presentationSubtype":"imageGallery",
                    "requirements":{"galleryPlan":{"title":"下班去夜读","caption":"仅限总馆","pages":["首图"]}}}}
                """);
        var type = com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO.class;
        var candidate = retry.imageDocument(mapper.treeToValue(frozen, type), List.of());
        assertEquals("下班去夜读", candidate.title());
        assertEquals("仅限总馆", candidate.summary());
        ((com.fasterxml.jackson.databind.node.ObjectNode) frozen.at("/input/requirements")).remove("galleryPlan");
        var fallback = retry.imageDocument(mapper.treeToValue(frozen, type), List.of());
        assertEquals("图片作品", fallback.title());
        assertTrue(fallback.summary().isEmpty());
    }

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void sevenApproachesStayDistinctAndFreeformTextRemainsData() {
        var approaches = new HashSet<String>();
        for (var style : List.of("观点解读", "案例讲解", "实用指南", "故事叙述", "对比评测", "", "作者自拟大纲")) {
            var task = mapper.createObjectNode();
            task.putObject("effectiveRequirements").put("writingStyle", style)
                    .put("notes", "文末关注提示：关闭\n称呼读者为你");
            ArticleWritingFactors.project(task);
            assertTrue(approaches.add(task.required("writingApproach").asText()));
            assertFalse(task.path("writingApproach").asText().contains("作者自拟大纲"));
            assertEquals(style, task.at("/effectiveRequirements/writingStyle").asText(""));
            assertEquals("off", task.at("/tailInstructions/followMode").asText());
            assertEquals("称呼读者为你", task.at("/effectiveRequirements/notes").asText());
        }
    }

    @Test
    void onlyUnambiguousSourceChoicesCarryAnEvidenceValue() {
        var old = new CreativeSourceConflictDTO.Alternative(0, "18:00", 0, 5, "18:00 闭馆");
        var chosen = new CreativeSourceConflictDTO.Alternative(1, "21:00", 0, 5, "21:00 闭馆");
        var conflict = new CreativeSourceConflictDTO("hours", "time", "闭馆", List.of(old, chosen));
        var duplicate = new CreativeSourceConflictDTO("double", "time", "待确认", List.of(chosen, chosen));
        var snapshot = new CreativeSourceSnapshotDTO(1L, 2L, 3L, 4L, 5L, "", "", "", List.of(),
                List.of(), List.of(conflict, duplicate));
        var prompts = FactDecisionPrompt.resolve(List.of(
                new CreativeFactDecisionDTO("hours", 1, null, 1L, "", 4L),
                new CreativeFactDecisionDTO("hours", null, "暂不写时间", 1L, "", 4L),
                new CreativeFactDecisionDTO("double", 1, null, 1L, "", 4L)), snapshot);
        assertEquals("21:00", prompts.getFirst().selectedValue());
        assertEquals("21:00 闭馆", prompts.getFirst().evidenceText());
        assertNull(prompts.get(1).selectedValue());
        assertEquals("暂不写时间", prompts.get(1).resolutionNote());
        assertNull(prompts.get(2).selectedValue());
    }

    @Test
    void galleryKeepsEmptyAndDuplicatePositionsAcrossDraftRoundTrip() throws Exception {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new CreativeRequirementService(factory.getValidator());
            var input = mapper.readValue("""
                {"galleryPlan":{"title":" 周五晚 ","caption":"仅总馆","pages":["周五",""," 20:30 ","周五"]}}
                """, CreativeRequirementsDTO.class);
            var normalized = service.normalize(input);
            assertEquals(normalized, mapper.readValue(mapper.writeValueAsString(normalized), CreativeRequirementsDTO.class));
            var plan = normalized.galleryPlan();
            assertEquals(List.of("周五", "", "20:30", "周五"), plan.pages());
            var page = GalleryPage.forIndex(plan, 2, 4);
            assertEquals("20:30", page.copy());
            assertEquals("周五", page.next());
            assertNotEquals(GalleryPage.forIndex(plan, 0, 4).focus(), GalleryPage.forIndex(plan, 3, 4).focus());
            assertTrue(GalleryPage.forIndex(null, 0, 1).next().isEmpty());
            assertFalse(mapper.valueToTree(CreativeRequirementsDTO.empty()).has("galleryPlan"));
        }
    }
}
