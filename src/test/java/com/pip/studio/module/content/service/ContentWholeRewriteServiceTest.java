package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentWholeRewriteServiceTest {
    @Test void changesOnlyTextAndKeepsOriginalComponentsMediaEvidenceAndIndependentPlan() throws Exception {
        try (var fixture = new ContentProductionFixtures()) {
            var service = new ContentWholeRewriteService(new ContentRichTextService(), fixture.documents);
            var original = document(fixture);
            String saved = fixture.documents.encode(original);
            String html = service.sourceHtml(original);
            assertThat(html).contains("data-pip-text-node=\"0\"", "asset:101", "letter-spacing:1px");
            var result = service.apply(original, html.replace("原段落文字", "改写段落文字").replace("结尾文字", "修改结尾文字"));
            assertThat(result.richText().path("content").get(0).path("content").get(0).path("content").get(0).path("text").asText())
                    .isEqualTo("改写段落文字");
            assertThat(result.media()).isEqualTo(original.media());
            assertThat(result.contentPlan()).isEqualTo(original.contentPlan());
            assertThat(result.richText().path("content").get(0).path("attrs")).isEqualTo(original.richText().path("content").get(0).path("attrs"));
            assertThat(result.richText().path("content").get(1)).isEqualTo(original.richText().path("content").get(1));
            assertThat(result.title()).isEqualTo(original.title());
            assertThat(result.summary()).isEqualTo(original.summary());
            assertThat(fixture.documents.encode(original)).isEqualTo(saved);
            assertThat(fixture.documents.encode(result)).doesNotContain("data-pip-text-node", "asset:101");
        }
    }

    @Test void rejectsRemovedDuplicatedReorderedOrRetaggedTextAnchorsAndPreservesOriginal() throws Exception {
        rejects(root -> root.selectFirst("span[data-pip-text-node]").remove());
        rejects(root -> root.appendChild(root.selectFirst("span[data-pip-text-node]").clone()));
        rejects(root -> root.select("span[data-pip-text-node]").get(1).attr("data-pip-text-node", "0"));
        rejects(root -> root.selectFirst("span[data-pip-text-node]").tagName("p"));
        rejects(root -> root.selectFirst("span[data-pip-text-node]").html("<strong>新标记</strong>"));
        rejects(root -> root.selectFirst("span[data-pip-text-node]").empty());
    }

    @Test void rejectsImageLinkStyleComponentAndExecutableStructureChanges() throws Exception {
        rejects(root -> root.selectFirst("img").attr("src", "https://example.com/replacement.png"));
        rejects(root -> root.selectFirst("section").attr("data-template-asset-id", "different-component"));
        rejects(root -> root.selectFirst("section").attr("style", "padding:99px"));
        rejects(root -> root.selectFirst("span[data-pip-text-node]").attr("onclick", "alert(1)"));
        rejects(root -> root.append("<script>alert(1)</script>"));
        rejects(root -> root.append("<p>未绑定原段落的文字</p>"));
    }

    @Test void rewriteProjectionRetainsOriginalProtectionMarkersWithoutChangingNormalRendering() throws Exception {
        try (var fixture = new ContentProductionFixtures()) {
            var rich = new ContentRichTextService();
            var service = new ContentWholeRewriteService(rich, fixture.documents);
            var tree = fixture.mapper.readTree("""
                    {"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"正常叙述正文"}]},
                    {"type":"templateSection","attrs":{"data-template-block":"notice"},"content":[{"type":"paragraph","content":[{"type":"text","text":"组件内原有声明"}]}]},
                    {"type":"paragraph","attrs":{"data-standard-tail":"1"},"content":[{"type":"text","text":"固定文末提示"}]}]}
                    """);
            var original = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, "richArticle", "原题", "", "", List.of(), tree);
            String html = service.sourceHtml(original);
            assertThat(html).contains("data-template-block=\"notice\"", "data-standard-tail=\"1\"");
            assertThat(rich.renderTextHtml(tree)).doesNotContain("data-template-block", "data-standard-tail");
            var revised = service.apply(original, html.replace("正常叙述正文", "调整叙述顺序"));
            assertThat(revised.richText().path("content").get(1)).isEqualTo(original.richText().path("content").get(1));
            assertThat(revised.richText().path("content").get(2)).isEqualTo(original.richText().path("content").get(2));
        }
    }

    @Test void markdownNeedsExplicitConversionRatherThanSilentlyLosingOriginalFormatting() {
        try (var fixture = new ContentProductionFixtures()) {
            var service = new ContentWholeRewriteService(new ContentRichTextService(), fixture.documents);
            var markdown = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, null, "原稿", "", "正文", List.of());
            assertThatThrownBy(() -> service.sourceHtml(markdown)).isInstanceOf(BusinessException.class).hasMessageContaining("富文本");
        }
    }

    private void rejects(Consumer<org.jsoup.nodes.Element> mutation) throws Exception {
        try (var fixture = new ContentProductionFixtures()) {
            var service = new ContentWholeRewriteService(new ContentRichTextService(), fixture.documents);
            var original = document(fixture);
            String saved = fixture.documents.encode(original);
            var root = Jsoup.parseBodyFragment(service.sourceHtml(original)).body();
            mutation.accept(root);
            assertThatThrownBy(() -> service.apply(original, root.html())).isInstanceOf(BusinessException.class);
            assertThat(fixture.documents.encode(original)).isEqualTo(saved);
        }
    }

    static ContentDocumentDTO document(ContentProductionFixtures fixture) throws Exception {
        JsonNode tree = fixture.mapper.readTree("""
                {"type":"doc","content":[{"type":"templateSection","attrs":{"data-template-asset-id":"common:card","style":"padding:12px"},"content":[
                {"type":"paragraph","attrs":{"style":"letter-spacing:1px"},"content":[{"type":"text","text":"原段落文字","marks":[{"type":"bold"}]}]}]},
                {"type":"image","attrs":{"assetId":"101","alt":"原图说明"}},
                {"type":"paragraph","content":[{"type":"text","text":"结尾文字"}]}]}
                """);
        var evidence = new ContentDocumentDTO.ImageEvidence(1, "image/png", 20L, 800, 600, "a".repeat(64));
        var plan = ArticleContentPlanService.read(fixture.mapper,
                ArticleContentPlanServiceTest.invocation(ArticleContentPlanServiceTest.reply(), "stop"));
        return new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE, "richArticle", "原题", "原摘要", "",
                List.of(new ContentDocumentDTO.MediaRef(101L, ContentMediaRoleEnum.INLINE, evidence),
                        new ContentDocumentDTO.MediaRef(102L, ContentMediaRoleEnum.COVER, evidence)), tree, null, plan);
    }
}
