package com.pip.studio.module.content.service;

import com.pip.studio.module.content.model.dto.WebpageReferenceDTO;
import com.pip.studio.module.external.webpage.client.WebpageClient;
import com.pip.studio.module.external.webpage.model.dto.WebpageResponse;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Locale;

/**
 * 网页引用业务服务，负责从原始 HTML 中提取标题和可供内容生成使用的正文摘要。
 */
@Service
@RequiredArgsConstructor
public class WebpageReferenceService {

    private final WebpageClient webpageClient;

    /**
     * 抓取并提取网页引用摘要。
     *
     * @param sourceUrl 网页地址
     * @return 内容业务引用摘要
     */
    public WebpageReferenceDTO fetchReference(String sourceUrl) {
        WebpageResponse response = webpageClient.fetch(sourceUrl);
        if (response == null || text(response.html()).isBlank()) {
            return WebpageReferenceDTO.empty(response == null ? text(sourceUrl) : response.url());
        }
        return extractReference(response.url(), response.html());
    }

    WebpageReferenceDTO extractReference(String url, String html) {
        String safeUrl = text(url);
        Document document = Jsoup.parse(valueOrEmpty(html), safeUrl);
        return safeUrl.contains("mp.weixin.qq.com")
                ? extractWechatReference(safeUrl, document)
                : extractGenericReference(safeUrl, document);
    }

    private WebpageReferenceDTO extractWechatReference(String url, Document document) {
        String title = text(firstNotBlank(
                elementText(document.selectFirst("#activity-name")),
                elementText(document.selectFirst(".rich_media_title")),
                metaContent(document, "property", "og:title"),
                document.title()
        ));
        Element content = firstElement(document.selectFirst("#js_content"), document.selectFirst(".rich_media_content"));
        String markdown = htmlElementToMarkdown(content);
        if (!title.isBlank() && !markdown.startsWith("# " + title)) {
            markdown = "# " + title + "\n\n" + markdown;
        }
        if (markdown.isBlank()) {
            return WebpageReferenceDTO.empty(url);
        }
        return new WebpageReferenceDTO(url, title, markdown.strip());
    }

    private WebpageReferenceDTO extractGenericReference(String url, Document document) {
        String title = text(firstNotBlank(
                metaContent(document, "property", "og:title"),
                metaContent(document, "name", "twitter:title"),
                document.title()
        ));
        ArrayList<Element> candidates = new ArrayList<>();
        candidates.addAll(document.select("article, main, [role=main], .article, .content, #content"));
        Element container = document.body();
        int bestLength = 0;
        for (Element candidate : candidates) {
            int length = elementText(candidate).length();
            if (length > bestLength) {
                container = candidate;
                bestLength = length;
            }
        }
        String markdown = htmlElementToMarkdown(container);
        if (!title.isBlank() && !markdown.startsWith(title) && !markdown.startsWith("# " + title)) {
            markdown = "# " + title + "\n\n" + markdown;
        }
        if (markdown.strip().length() < 120) {
            return WebpageReferenceDTO.empty(url);
        }
        return new WebpageReferenceDTO(url, title, markdown.strip());
    }

    private String htmlElementToMarkdown(Element container) {
        if (container == null) {
            return "";
        }
        container.select("script, style, nav, footer, header, aside, noscript").remove();
        Elements nodes = container.select("h1, h2, h3, p, li, blockquote, figcaption");
        ArrayList<String> lines = new ArrayList<>();
        for (Element node : nodes) {
            String line = elementText(node).replaceAll("[ \\t]+", " ").strip();
            if (line.length() <= 12 && !node.tagName().matches("h[1-3]")) {
                continue;
            }
            String tag = node.tagName().toLowerCase(Locale.ROOT);
            if (tag.startsWith("h")) {
                int level = intValue(tag.substring(1), 2);
                lines.add("#".repeat(Math.max(1, Math.min(level, 3))) + " " + line);
            } else if ("li".equals(tag)) {
                lines.add("- " + line);
            } else if ("blockquote".equals(tag)) {
                lines.add("> " + line.replace("\n", "\n> "));
            } else if ("figcaption".equals(tag)) {
                lines.add("图注：" + line);
            } else {
                lines.add(line);
            }
        }
        if (lines.isEmpty()) {
            return elementText(container).replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").strip();
        }
        return String.join("\n\n", lines).replaceAll("\\n{3,}", "\n\n").strip();
    }

    private String elementText(Element element) {
        return element == null ? "" : element.text().strip();
    }

    private Element firstElement(Element... elements) {
        for (Element element : elements) {
            if (element != null) {
                return element;
            }
        }
        return null;
    }

    private String metaContent(Document document, String attrName, String attrValue) {
        Element meta = document == null ? null : document.selectFirst("meta[" + attrName + "=" + attrValue + "]");
        return meta == null ? "" : valueOrEmpty(meta.attr("content")).strip();
    }

    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    private String text(Object value) {
        return valueOrEmpty(value).trim();
    }

    private String valueOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private int intValue(Object value, int defaultValue) {
        try {
            String text = text(value);
            return text.isBlank() ? defaultValue : Integer.parseInt(text);
        } catch (Exception ignored) {
            return defaultValue;
        }
    }
}
