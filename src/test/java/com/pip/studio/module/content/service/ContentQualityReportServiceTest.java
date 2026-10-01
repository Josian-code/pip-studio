package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentRevisionStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 仅核对原工作稿版本与本地规则输出；没有数据库、模型或平台副作用。 */
@ExtendWith(MockitoExtension.class)
class ContentQualityReportServiceTest {
    @Mock private ContentRevisionService revisions;
    @Mock private ArticleQualityService quality;
    private final ContentRichTextService richText = new ContentRichTextService();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();
    private final String hash = "a".repeat(64);

    @Test
    void reportsOnlyBoundedCasebookHintsForCurrentSavedVersion() {
        var document = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, null,
                "标题", "", "", List.of(), new ObjectMapper().createObjectNode().put("type", "doc")
                        .set("content", new ObjectMapper().createArrayNode()
                                .add(new ObjectMapper().createObjectNode().put("type", "paragraph")
                                        .set("content", new ObjectMapper().createArrayNode()
                                                .add(new ObjectMapper().createObjectNode().put("type", "text")
                                                        .put("text", "内容"))))));
        when(revisions.workspace(context, 42L)).thenReturn(workspace(document));
        var local = new ObjectMapper().createObjectNode();
        local.put("composite_score", 99);
        local.putArray("casebook_actions").addObject().put("issue", "模板表达").put("action", "核对具体细节");
        when(quality.evaluateQuality("内容\n", "markdown")).thenReturn(local);

        var report = service().report(context, 42L, 43L, 7L, 2L, hash);

        assertThat(report.workspaceId()).isEqualTo(11L);
        assertThat(report.bodyHash()).isEqualTo(hash);
        assertThat(report.analyzedCharacters()).isEqualTo(3);
        assertThat(report.findings()).hasSize(1);
        assertThat(report.findings().getFirst().issue()).isEqualTo("模板表达");
    }

    @Test
    void refusesStaleHeadBeforeEvaluatingAnyText() {
        when(revisions.workspace(context, 42L)).thenReturn(workspace(new ContentDocumentDTO(
                1, CreationContentTypeEnum.ARTICLE, null, "标题", "", "正文", List.of())));

        assertThatThrownBy(() -> service().report(context, 42L, 43L, 6L, 2L, hash))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
        verify(quality, never()).evaluateQuality(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void extractsOnlyVisibleTextFromImageRichText() throws Exception {
        var tree = new ObjectMapper().readTree("""
                {"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"第一段"}]},
                  {"type":"image","attrs":{"assetId":"123","alt":"图注"}},
                  {"type":"paragraph","content":[{"type":"text","text":"第二段"}]}
                ]}
                """);

        assertThat(richText.visibleText(tree, true)).isEqualTo("第一段\n第二段\n");
    }

    private ContentQualityReportService service() {
        return new ContentQualityReportService(revisions, richText, quality);
    }

    private ContentRevisionWorkspaceDTO workspace(ContentDocumentDTO document) {
        var body = new ContentRevisionDTO(42L, 43L, 11L, null, null, 1, 2L,
                ContentRevisionStatusEnum.WORKING, hash, null, null, null, document, null);
        return new ContentRevisionWorkspaceDTO(42L, 11L, 7L, 10L,
                CreationContentTypeEnum.ARTICLE, null, 42L, body, null);
    }
}
