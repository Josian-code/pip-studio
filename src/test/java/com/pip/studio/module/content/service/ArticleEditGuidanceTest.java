package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.*;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleEditGuidanceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final CreativeBriefVersionService versions = mock(CreativeBriefVersionService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(2L).build();

    private ContentEditSelectionSnapshotDTO snapshot(Long version, ContentEditSelectionDTO selection) throws Exception {
        var tree = mapper.readTree("""
                {"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"前段"}]},
                  {"type":"paragraph","content":[{"type":"text","text":"总馆仅周五"},
                    {"type":"text","marks":[{"type":"bold"}],"text":"预计"},
                    {"type":"text","text":"延长至21:00。"}]},
                  {"type":"paragraph","content":[{"type":"text","text":"分馆不变"}]}]}
                """);
        var document = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, "richArticle", "夜读", "", "",
                List.of(), tree, List.of(), mapper.readTree("{\"reader_payoff\":\"几点入馆\"}"));
        var base = new ContentRevisionDTO(3L, 4L, 1L, null, null, 1, 1L, null, "hash", version, null, null, document, null);
        return new ContentEditSelectionSnapshotDTO(1L, 1L, base, selection);
    }

    private JsonNode prompt(ContentEditSelectionSnapshotDTO snapshot, String operation) throws Exception {
        var choices = mock(CreationModelSelectionService.class);
        var role = CreationModelRoleEnum.EXECUTOR;
        var model = new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.WORKSPACE, 8L, 1L, "b".repeat(64),
                "demo", "demo", ModelConnectionProtocolEnum.TEXT_OPENAI, ModelSelectionReasonEnum.CONFIGURED, "", null, null);
        when(choices.selected(context, role)).thenReturn(model);
        var service = new ContentEditTextInputService(mock(WorkspaceTextModelInvocationService.class), choices, null, versions);
        return mapper.readTree(service.compile(context, snapshot, "语气自然些", operation).workspaceStep().userPrompt());
    }

    @Test void replacementKeepsNeighboringSentencesOriginalRequirementsAndPlan() throws Exception {
        var frozen = mapper.readValue("""
                {"schemaVersion":3,"requirements":{"effective":{"audience":"通勤读者","tone":"客观","writingPersona":"编辑",
                "notes":"称读者为同学\\n关注提示文案：订阅我\\n文末风险提示：开启","avoidTerms":["震撼"],
                "mustPreserve":["仅周五"],"visualStyle":"内部视觉要求","targetWords":1500}}}
                """, CreativeFrozenInputDTO.class);
        when(versions.detail(context, 9L)).thenReturn(new CreativeBriefVersionDTO(9L, 1L, 1L,
                new CreativeBriefPreparationDTO(frozen, "hash")));
        var selection = new ContentEditSelectionDTO(3L, 4L, 1L, 1L, "hash", null, null, null,
                "仅周五预计延长", 2, new ContentEditTextRangeDTO(List.of(1), 0, 2, 2, 2));
        var snapshot = snapshot(9L, selection);
        var data = prompt(snapshot, "replace");
        assertEquals("前段\n总馆", data.at("/insertionContext/beforeCursor").asText());
        assertEquals("至21:00。\n分馆不变", data.at("/insertionContext/afterCursor").asText());
        assertEquals("通勤读者", data.at("/originalRequirements/audience").asText());
        assertEquals("称读者为同学", data.at("/originalRequirements/wording").asText());
        assertEquals("仅周五", data.at("/originalRequirements/mustPreserve/0").asText());
        assertFalse(data.toString().contains("内部视觉要求"));
        verify(versions).detail(context, 9L);
        var documents = mock(ContentDocumentService.class);
        when(documents.validate(any(), eq(false))).thenAnswer(invocation -> invocation.getArgument(0));
        var original = snapshot.base().document();
        var patched = new ContentTextSelectionPatchService(documents).apply(original, selection, "仅周五预计开放", "replace");
        assertEquals("总馆仅周五预计开放至21:00。", String.join("", patched.richText().at("/content/1").findValuesAsText("text")));
        assertEquals(original.contentPlan(), patched.contentPlan());
        assertEquals("预计", original.richText().at("/content/1/content/1/text").asText());
    }

    @Test void manualDraftAndInsertionUseTheEndOfTheSelectionWithoutReadingAnAccount() throws Exception {
        var selection = new ContentEditSelectionDTO(3L, 4L, 1L, 1L, "hash", List.of(1, 0), 2, 5, "仅周五");
        var snapshot = snapshot(null, selection);
        var insert = prompt(snapshot, "insertAfter");
        assertEquals("前段\n总馆仅周五", insert.at("/insertionContext/beforeCursor").asText());
        assertEquals("预计延长至21:00。\n分馆不变", insert.at("/insertionContext/afterCursor").asText());
        assertFalse(insert.has("originalRequirements"));
        assertEquals("前段\n总馆", prompt(snapshot, "replace").at("/insertionContext/beforeCursor").asText());
        verifyNoInteractions(versions);
    }

    @Test void historicalReviewInputsKeepTheirHashAndNewGuidanceRoundTrips() throws Exception {
        var historical = new ContentWorkbenchReviewService.Frozen(2, null, null, null, null);
        var bytes = mapper.writeValueAsString(historical);
        assertFalse(bytes.contains("originalRequirements"));
        assertEquals(bytes, mapper.writeValueAsString(mapper.readValue(bytes, ContentWorkbenchReviewService.Frozen.class)));
        var guidance = new ArticleEditGuidance("学生", "", null, "平实", "", List.of(), List.of("仅周五"));
        var updated = new ContentWorkbenchReviewService.Frozen(2, null, null, null, null, null, null, guidance);
        var json = mapper.writeValueAsString(updated);
        var restored = mapper.readValue(json, ContentWorkbenchReviewService.Frozen.class);
        assertEquals(json, mapper.writeValueAsString(restored));
        assertEquals(List.of("仅周五"), restored.originalRequirements().mustPreserve());
    }
}
