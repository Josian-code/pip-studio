package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentRichTextLayoutTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final ContentRichTextService service = new ContentRichTextService();

    @Test void retainsComponentStylesAndEscapesTextThroughRendering() throws Exception {
        var document = mapper.readTree("""
                {"type":"doc","content":[{"type":"templateSection","attrs":{"style":"padding:12px;border-left:4px solid #5e5ce6","data-template-asset-id":"common:quote"},"content":[
                {"type":"heading","attrs":{"level":2,"style":"font-size:30px"},"content":[{"type":"text","text":"<原正文>"}]},
                {"type":"blockquote","attrs":{"quoteBg":"#fff3bf","quoteAccent":"#5e5ce6"},"content":[{"type":"paragraph","content":[{"type":"text","text":"引用"}]}]}]}]}
                """);
        assertThat(service.validate(document)).isTrue();
        assertThat(service.renderTextHtml(document)).contains("padding:12px", "font-size:30px", "background-color:#fff3bf", "&lt;原正文&gt;");
        assertThat(service.visibleText(document, false)).contains("<原正文>", "引用");
    }

    @Test void preservesOriginalImageBlockMetadataAndSafeResizeStyle() throws Exception {
        var document = mapper.readTree("""
                {"type":"doc","content":[{"type":"templateImageBlock","attrs":{"data-template-block":"image",
                "data-image-id":"img_1","data-image-prompt":"配图提示","data-image-width":"65","data-plan-section-id":"sec_1"},"content":[
                {"type":"image","attrs":{"assetId":"101","alt":"原图","style":"width:65%;height:auto;max-width:100%"}},
                {"type":"templateImageCaption","attrs":{"data-pip-image-caption":"1","style":"display:block"},
                "content":[{"type":"text","text":"原图说明"}]}]}]}
                """);
        assertThat(service.inspect(document, true).imageIds()).containsExactly(101L);
        assertThat(service.renderImageHtml(document, id -> "image://" + id)).contains("width:65%", "原图说明");
        ((com.fasterxml.jackson.databind.node.ObjectNode) document.path("content").get(0).path("attrs"))
                .put("data-unknown-executable", "bad");
        assertThatThrownBy(() -> service.inspect(document, true)).isInstanceOf(BusinessException.class);
    }

    @Test void retainsInteractiveImagePlaceholderWithoutInventingMedia() throws Exception {
        var document = mapper.readTree("""
                {"type":"doc","content":[{"type":"templateImageBlock","attrs":{"data-pip-image-component":"1"},
                "content":[{"type":"templateImageCaption","attrs":{"data-pip-image-placeholder":"1","style":"display:flex;aspect-ratio:16/9"},
                "content":[{"type":"text","text":"+"}]}]}]}
                """);
        assertThat(service.inspect(document, true).imageIds()).isEmpty();
        assertThat(service.renderTextHtml(document)).contains("display:flex", "+");
    }

    @ParameterizedTest
    @ValueSource(strings = {"background:url(https://evil.test/a)", "position:fixed;inset:0", "color:expression(alert(1))", "color:var(--secret)", "color:red;@import 'evil'", "background:u\\72l(evil)", "color:red/*x*/"})
    void rejectsUnsafeStylesBeforePersistence(String style) {
        var paragraph = mapper.createObjectNode().put("type", "paragraph");
        paragraph.putObject("attrs").put("style", style);
        paragraph.putArray("content").addObject().put("type", "text").put("text", "原稿");
        var document = mapper.createObjectNode().put("type", "doc");
        document.putArray("content").add(paragraph);
        assertThatThrownBy(() -> service.validate(document)).isInstanceOf(BusinessException.class);
    }

    @Test void preservesInlineComponentLayoutAndEmptyEditorStyleValues() throws Exception {
        var document = mapper.readTree("""
                {"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"指标",
                "marks":[{"type":"bold","attrs":{"style":"display:block;margin-bottom:8px;color:#07c160"}},
                {"type":"textStyle","attrs":{"style":"letter-spacing:1px","fontSize":"","lineHeight":"","backgroundColor":""}}]}]}]}
                """);
        assertThat(service.validate(document)).isTrue();
        assertThat(service.renderTextHtml(document)).contains("display:block", "margin-bottom:8px", "letter-spacing:1px", "指标");
    }
}
