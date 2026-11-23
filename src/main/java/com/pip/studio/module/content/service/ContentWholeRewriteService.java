package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 模型只可改全文文字；原组件、文字样式、图片证据与规划直接沿用原中立树。 */
@Service
@RequiredArgsConstructor
public class ContentWholeRewriteService {
    private static final String TEXT_ANCHOR = "data-pip-text-node";
    private static final int MAX_HTML_CHARS = 400_000;
    private final ContentRichTextService richText;
    private final ContentDocumentService documents;

    public String sourceHtml(ContentDocumentDTO document) {
        documents.validate(document, true);
        if (document.richText() == null) throw new BusinessException(Code.CONTENT_REVISION_INVALID, "请先把原稿转换为富文本后执行整稿修订");
        String html = richText.renderRewriteHtml(document.richText());
        if (html.length() > MAX_HTML_CHARS) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        return html;
    }

    public ContentDocumentDTO apply(ContentDocumentDTO original, String rewritten) {
        if (rewritten == null || rewritten.isBlank() || rewritten.length() > MAX_HTML_CHARS)
            throw new BusinessException(Code.AIGC_REWRITE_FAILED);
        Element before = Jsoup.parseBodyFragment(sourceHtml(original)).body();
        Element after = Jsoup.parseBodyFragment(rewritten).body();
        var originalNodes = before.select("span[" + TEXT_ANCHOR + "]");
        var outputNodes = after.select("span[" + TEXT_ANCHOR + "]");
        if (originalNodes.size() != outputNodes.size() || originalNodes.isEmpty()) invalid();
        var replacements = new ArrayList<String>();
        for (int index = 0; index < outputNodes.size(); index++) {
            Element output = outputNodes.get(index);
            if (!Integer.toString(index).equals(output.attr(TEXT_ANCHOR)) || !output.children().isEmpty()
                    || output.childNodes().stream().anyMatch(node -> !(node instanceof TextNode))) invalid();
            if (output.wholeText().isEmpty()) invalid();
            replacements.add(output.wholeText());
            originalNodes.get(index).text("TEXT");
            output.text("TEXT");
        }
        if (!signature(before).equals(signature(after))) invalid();
        JsonNode tree = original.richText();
        var textNodes = new ArrayList<ObjectNode>();
        collectText(tree, textNodes);
        if (textNodes.size() != replacements.size()) invalid();
        for (int index = 0; index < textNodes.size(); index++) textNodes.get(index).put("text", replacements.get(index));
        return documents.validate(new ContentDocumentDTO(original.schemaVersion(), original.contentType(),
                original.presentationSubtype(), original.title(), original.summary(), original.markdown(),
                original.media(), tree, original.mediaAssets(), original.contentPlan()), true);
    }

    private void collectText(JsonNode node, List<ObjectNode> result) {
        if ("text".equals(node.path("type").asText())) result.add((ObjectNode) node);
        for (JsonNode child : node.path("content")) collectText(child, result);
    }

    private String signature(Node node) {
        if (node instanceof TextNode text) return text.isBlank() ? "" : "T:" + text.getWholeText().length() + ":" + text.getWholeText();
        if (!(node instanceof Element element)) return node.outerHtml();
        String attrs = element.attributes().asList().stream().sorted(Comparator.comparing(org.jsoup.nodes.Attribute::getKey))
                .map(attribute -> attribute.getKey() + "=" + attribute.getValue().length() + ":" + attribute.getValue()).reduce("", (a, b) -> a + "|" + b);
        var result = new StringBuilder().append('<').append(element.tagName()).append(attrs).append('>');
        for (Node child : element.childNodes()) result.append(signature(child));
        return result.append("</").append(element.tagName()).append('>').toString();
    }

    private void invalid() { throw new BusinessException(Code.AIGC_REWRITE_FAILED, "修订结果改变了原组件或图片结构，原稿已保留"); }
}
