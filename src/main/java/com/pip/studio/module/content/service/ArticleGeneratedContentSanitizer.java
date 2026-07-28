package com.pip.studio.module.content.service;

import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.pip.studio.common.util.TextValues.nullToEmpty;

/**
 * 文章生成正文清洗服务，负责把模型返回内容收敛为可保存正文片段。
 */
@Service
public class ArticleGeneratedContentSanitizer {

    /**
     * 不允许保存的 HTML 块匹配规则。
     */
    private static final Pattern UNSAFE_HTML_BLOCK_PATTERN = Pattern.compile("(?is)<(script|style|iframe)[^>]*>.*?</\\1>");
    /**
     * 不允许保存的空 HTML 标签匹配规则。
     */
    private static final Pattern UNSAFE_HTML_EMPTY_TAG_PATTERN = Pattern.compile("(?is)<(?:meta|link)\\b[^>]*>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * Markdown/HTML 代码块起始标记清理规则。
     */
    private static final Pattern MARKDOWN_FENCE_START_PATTERN = Pattern.compile("^```(?:markdown|html)?\\s*");
    /**
     * Markdown/HTML 代码块结束标记清理规则。
     */
    private static final Pattern MARKDOWN_FENCE_END_PATTERN = Pattern.compile("\\s*```$");
    /**
     * Markdown 模板容器块匹配规则。
     */
    private static final Pattern TEMPLATE_CONTAINER_BLOCK_PATTERN = Pattern.compile("(?ims)^\\s*:::\\s*(lead|summary|quote|compare|cards|cta|dialogue|timeline|callout)([^\\n]*)\\n(.*?)^\\s*:::\\s*$");
    /**
     * Markdown 模板容器起始行匹配规则。
     */
    private static final Pattern TEMPLATE_CONTAINER_OPEN_PATTERN = Pattern.compile("(?im)^\\s*:::\\s*(lead|summary|quote|compare|cards|cta|dialogue|timeline|callout)([^\\n]*)$");
    /**
     * 空 HTML 段落匹配规则。
     */
    private static final Pattern EMPTY_HTML_PARAGRAPH_PATTERN = Pattern.compile("(?is)<p(?:\\s[^>]*)?>\\s*(?:&nbsp;|\\u00a0|<br\\s*/?>|\\s)*</p>");
    /**
     * HTML 块级内容起始匹配规则。
     */
    private static final Pattern HTML_BLOCK_START_PATTERN = Pattern.compile("(?is)^\\s*<(p|section|article|div|h[1-6]|blockquote|table|ul|ol|li|figure|img)\\b");
    /**
     * HTML 正文标题匹配规则。
     */
    private static final Pattern HTML_BODY_HEADING_PATTERN = Pattern.compile("(?is)<(h[23])(\\b[^>]*)>(.*?)</\\1>");
    /**
     * HTML 二级标题匹配规则。
     */
    private static final Pattern HTML_H2_PATTERN = Pattern.compile("(?is)<h2(\\b[^>]*)>(.*?)</h2>");
    /**
     * HTML style 属性匹配规则。
     */
    private static final Pattern HTML_STYLE_ATTRIBUTE_PATTERN = Pattern.compile("(?is)(\\sstyle\\s*=\\s*)([\"'])(.*?)\\2");

    /**
     * 清理模型返回正文。
     *
     * @param generated     模型原始返回
     * @param contentFormat 正文格式
     * @return 清理后的正文
     */
    public String cleanGeneratedBody(String generated, String contentFormat) {
        String cleaned = nullToEmpty(generated).strip();
        cleaned = MARKDOWN_FENCE_START_PATTERN.matcher(cleaned).replaceFirst("");
        cleaned = MARKDOWN_FENCE_END_PATTERN.matcher(cleaned).replaceFirst("");
        if ("html".equals(contentFormat)) {
            cleaned = cleaned.replaceAll("(?is)^\\s*<!doctype[^>]*>", "");
            cleaned = cleaned.replaceAll("(?is)</?html[^>]*>", "");
            cleaned = cleaned.replaceAll("(?is)<head[^>]*>.*?</head>", "");
            cleaned = cleaned.replaceAll("(?is)</?body[^>]*>", "");
            if (containsTemplateContainerSyntax(cleaned)) {
                cleaned = templateContainersToSemanticHtml(cleaned);
            }
            cleaned = cleanModelGeneratedMedia(cleaned);
            cleaned = wrapTopLevelHtmlTextNodesAsParagraphs(cleaned);
            cleaned = repairMarkdownMarkersInsideHtml(cleaned);
            cleaned = repairPipeTablesInsideHtml(cleaned);
            cleaned = repairEmptyTableHeaders(cleaned);
            cleaned = repairHeadingBodyBoundariesHtml(cleaned);
            cleaned = demoteGeneratedBodyH2Headings(cleaned);
            cleaned = ensureOpeningParagraphBeforeFirstHeading(cleaned);
            cleaned = unwrapOpeningFullBoldHtml(cleaned);
            cleaned = removeBlankLineArtifactsHtml(cleaned);
            cleaned = stripTrailingHtmlRules(cleaned);
            cleaned = sanitizeHtmlSpacing(cleaned);
        } else {
            cleaned = stripTrailingMarkdownRules(cleaned);
            cleaned = stripOpeningFullBoldMarkdown(cleaned);
            cleaned = dedupeRepeatedMarkdownParagraphs(cleaned);
        }
        return cleaned.strip();
    }

    /**
     * 判断文本中是否包含模板容器语法。
     *
     * @param text 待检查文本
     * @return 包含模板容器时返回 true
     */
    private boolean containsTemplateContainerSyntax(String text) {
        return TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(nullToEmpty(text)).find();
    }

    /**
     * 将模板容器语法转换为语义 HTML。
     *
     * @param markdownText 模型返回文本
     * @return 语义 HTML 片段
     */
    private String templateContainersToSemanticHtml(String markdownText) {
        String source = normalizeTemplateContainerMarkers(markdownText);
        if (!containsTemplateContainerSyntax(source)) {
            return nullToEmpty(markdownText).strip();
        }
        String converted = TEMPLATE_CONTAINER_BLOCK_PATTERN.matcher(source).replaceAll(matchResult -> {
            String html = semanticContainerHtml(matchResult.group(1), matchResult.group(2), matchResult.group(3));
            return html.isBlank() ? "\n\n" : "\n\n" + html + "\n\n";
        });
        converted = converted.replaceAll("(?m)^\\s*:::\\s*(?:[a-zA-Z][\\w-]*)?[^\\n]*$", "");
        return markdownLikeToHtml(converted);
    }

    /**
     * 归一化模板容器起止标记。
     *
     * @param text 原始文本
     * @return 归一化后的文本
     */
    private String normalizeTemplateContainerMarkers(String text) {
        String value = nullToEmpty(text);
        value = TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(value).replaceAll(matchResult -> ":::" + matchResult.group(1).toLowerCase() + (matchResult.group(2) == null ? "" : matchResult.group(2)));
        return value.replaceAll("(?m)^\\s*:::\\s*$", ":::");
    }

    /**
     * 渲染单个模板容器块。
     *
     * @param kind    容器类型
     * @param suffix  容器后缀
     * @param content 容器内容
     * @return 语义 HTML
     */
    private String semanticContainerHtml(String kind, String suffix, String content) {
        String block = nullToEmpty(kind).strip().toLowerCase();
        String body = nullToEmpty(content).strip();
        if (body.isBlank()) {
            return "";
        }
        if ("lead".equals(block)) {
            return "<section data-template-block=\"lead\">" + containerParagraphHtml(body) + "</section>";
        }
        if ("summary".equals(block)) {
            List<String> items = containerListLines(body);
            return items.isEmpty() ? "" : "<section data-template-block=\"summary\"><ul>" + listItemsHtml(items) + "</ul></section>";
        }
        if ("quote".equals(block)) {
            return "<blockquote data-template-block=\"quote\">" + containerParagraphHtml(body) + "</blockquote>";
        }
        if ("cards".equals(block)) {
            List<String> cards = new ArrayList<>();
            for (String line : containerListLines(body)) {
                String title = line;
                String cardBody = line;
                if (line.contains("::")) {
                    String[] parts = line.split("::", 2);
                    title = parts[0].strip();
                    cardBody = parts[1].strip();
                }
                String titleHtml = title.isBlank() ? "" : "<h3>" + inlineMarkdownToHtml(title) + "</h3>";
                String bodyHtml = cardBody.isBlank() ? "" : "<p>" + inlineMarkdownToHtml(cardBody) + "</p>";
                if (!titleHtml.isBlank() || !bodyHtml.isBlank()) {
                    cards.add("<article>" + titleHtml + bodyHtml + "</article>");
                }
            }
            return cards.isEmpty() ? "" : "<section data-template-block=\"cards\">" + String.join("", cards) + "</section>";
        }
        if ("compare".equals(block)) {
            String table = compareContainerHtml(suffix, body);
            return table.isBlank() ? "<section data-template-block=\"compare\">" + containerParagraphHtml(body) + "</section>" : table;
        }
        if ("cta".equals(block)) {
            return "<section data-template-block=\"cta\">" + containerParagraphHtml(body) + "</section>";
        }
        return "<section data-template-block=\"" + htmlEscape(block) + "\">" + containerParagraphHtml(body) + "</section>";
    }

    /**
     * 将 Markdown 风格段落渲染成基础 HTML。
     *
     * @param value Markdown 风格文本
     * @return HTML 片段
     */
    private String markdownLikeToHtml(String value) {
        String text = nullToEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        StringBuilder html = new StringBuilder();
        for (String block : text.split("\\n\\s*\\n+")) {
            appendMarkdownLikeBlock(html, block);
        }
        return html.toString().strip();
    }

    /**
     * 追加一个 Markdown 风格块。
     *
     * @param html  HTML 输出
     * @param block Markdown 风格块
     */
    private void appendMarkdownLikeBlock(StringBuilder html, String block) {
        String value = nullToEmpty(block).strip();
        if (value.isBlank()) {
            return;
        }
        if (HTML_BLOCK_START_PATTERN.matcher(value).find()) {
            html.append(value);
            return;
        }
        Matcher heading = Pattern.compile("(?s)^(#{1,6})\\s+(.+)$").matcher(value);
        if (heading.find()) {
            int level = Math.min(6, heading.group(1).length());
            html.append("<h").append(level).append(">").append(inlineMarkdownToHtml(heading.group(2).strip())).append("</h").append(level).append(">");
            return;
        }
        if (isMarkdownListBlock(value)) {
            html.append("<ul>").append(listItemsHtml(containerListLines(value))).append("</ul>");
            return;
        }
        if (value.lines().allMatch(line -> line.strip().startsWith(">"))) {
            String quote = value.replaceAll("(?m)^\\s*>\\s?", "").strip();
            html.append("<blockquote>").append(containerParagraphHtml(quote)).append("</blockquote>");
            return;
        }
        html.append("<p>").append(inlineMarkdownToHtml(value).replace("\n", "<br/>")).append("</p>");
    }

    /**
     * 将容器正文切成段落 HTML。
     *
     * @param content 容器正文
     * @return 段落 HTML
     */
    private String containerParagraphHtml(String content) {
        List<String> paragraphs = new ArrayList<>();
        for (String paragraph : nullToEmpty(content).strip().split("\\n\\s*\\n+")) {
            String value = paragraph.strip();
            if (!value.isBlank()) {
                paragraphs.add("<p>" + inlineMarkdownToHtml(value).replace("\n", "<br/>") + "</p>");
            }
        }
        return String.join("", paragraphs);
    }

    /**
     * 提取容器列表行。
     *
     * @param content 容器正文
     * @return 列表行
     */
    private List<String> containerListLines(String content) {
        List<String> lines = new ArrayList<>();
        for (String rawLine : nullToEmpty(content).split("\\R")) {
            String line = rawLine.strip().replaceFirst("^(?:[-*+]\\s+|\\d+[.)]\\s+)", "").strip();
            if (!line.isBlank()) {
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * 渲染列表项 HTML。
     *
     * @param items 列表项文本
     * @return 列表项 HTML
     */
    private String listItemsHtml(List<String> items) {
        List<String> rows = new ArrayList<>();
        for (String item : items) {
            if (!item.isBlank()) {
                rows.add("<li>" + inlineMarkdownToHtml(item) + "</li>");
            }
        }
        return String.join("", rows);
    }

    /**
     * 将对比容器转换为 HTML 表格。
     *
     * @param suffix 容器后缀
     * @param body   容器正文
     * @return HTML 表格
     */
    private String compareContainerHtml(String suffix, String body) {
        List<String> rawLines = new ArrayList<>();
        for (String line : nullToEmpty(body).split("\\R")) {
            if (!line.strip().isBlank()) {
                rawLines.add(line.strip());
            }
        }
        String header = nullToEmpty(suffix).strip();
        if (header.isBlank() && !rawLines.isEmpty() && rawLines.getFirst().contains("|")) {
            header = rawLines.removeFirst();
        }
        String leftLabel = "左侧";
        String rightLabel = "右侧";
        if (header.contains("|")) {
            String[] parts = header.split("\\|", 2);
            leftLabel = parts[0].strip().isBlank() ? leftLabel : parts[0].strip();
            rightLabel = parts[1].strip().isBlank() ? rightLabel : parts[1].strip();
        }
        List<String> rows = new ArrayList<>();
        for (String line : rawLines) {
            if (line.contains("|")) {
                String[] parts = line.split("\\|", 2);
                rows.add("<tr><td>" + inlineMarkdownToHtml(parts[0].strip()) + "</td><td>" + inlineMarkdownToHtml(parts[1].strip()) + "</td></tr>");
            }
        }
        if (rows.isEmpty()) {
            return "";
        }
        return "<table data-template-block=\"compare\"><thead><tr><th>" + inlineMarkdownToHtml(leftLabel) + "</th><th>" + inlineMarkdownToHtml(rightLabel) + "</th></tr></thead><tbody>" + String.join("", rows) + "</tbody></table>";
    }

    /**
     * 渲染 Markdown 行内强调标记。
     *
     * @param text 行内文本
     * @return HTML 文本
     */
    private String inlineMarkdownToHtml(String text) {
        String escaped = htmlEscape(text);
        escaped = Pattern.compile("\\*\\*([^*]+)\\*\\*").matcher(escaped).replaceAll(matchResult -> "<strong>" + matchResult.group(1).strip() + "</strong>");
        escaped = Pattern.compile("`([^`]+)`").matcher(escaped).replaceAll(matchResult -> "<code>" + matchResult.group(1).strip() + "</code>");
        return escaped;
    }

    /**
     * 清理模型直接生成的图片标签，避免保存空图或外部图。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String cleanModelGeneratedMedia(String html) {
        String cleaned = removeUnsupportedHtmlTags(nullToEmpty(html));
        cleaned = removeShortGeneratedMediaWrappers(cleaned);
        cleaned = Pattern.compile("(?is)<figure\\b(?![^>]*data-ai-inline-image-slot)[^>]*>.*?</figure>").matcher(cleaned).replaceAll("");
        cleaned = Pattern.compile("(?is)<img\\b(?![^>]*data-ai-inline-image-slot)[^>]*>").matcher(cleaned).replaceAll("");
        return cleaned;
    }

    /**
     * 把 HTML 片段顶层裸文本转换为段落或标题节点。
     *
     * @param html HTML 片段
     * @return 转换后的 HTML 片段
     */
    private String wrapTopLevelHtmlTextNodesAsParagraphs(String html) {
        String source = nullToEmpty(html);
        if (source.isBlank()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        Matcher matcher = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        int cursor = 0;
        while (matcher.find(cursor)) {
            result.append(topLevelTextSegmentToHtml(source.substring(cursor, matcher.start())));
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>")
                    || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            result.append(source, matcher.start(), end);
            cursor = Math.max(matcher.end(), end);
        }
        result.append(topLevelTextSegmentToHtml(source.substring(cursor)));
        return result.toString().strip();
    }

    /**
     * 把顶层文本片段转换为 HTML 节点。
     *
     * @param rawText 顶层文本
     * @return HTML 节点文本
     */
    private String topLevelTextSegmentToHtml(String rawText) {
        String raw = nullToEmpty(rawText);
        if (raw.isBlank()) {
            return "";
        }
        List<String> blocks = new ArrayList<>();
        for (String block : raw.split("\\n\\s*\\n+")) {
            String normalized = block.replaceAll("\\s*\\n\\s*", " ").strip();
            if (normalized.isBlank()) {
                continue;
            }
            Matcher heading = Pattern.compile("^(#{2,6})\\s+(.+)$").matcher(normalized);
            if (heading.find()) {
                int level = Math.min(6, heading.group(1).length());
                blocks.add("<h" + level + ">" + htmlEscape(heading.group(2).strip()) + "</h" + level + ">");
            } else {
                blocks.add("<p>" + htmlEscape(normalized) + "</p>");
            }
        }
        return blocks.isEmpty() ? "" : String.join("\n", blocks) + "\n";
    }

    /**
     * 确保首个正文标题前有真实开场段。
     *
     * @param html HTML 片段
     * @return 修复后的 HTML 片段
     */
    private String ensureOpeningParagraphBeforeFirstHeading(String html) {
        String current = wrapTopLevelHtmlTextNodesAsParagraphs(html);
        List<HtmlTopLevelNode> nodes = topLevelHtmlContentNodes(current);
        if (nodes.isEmpty() || !List.of("h2", "h3").contains(nodes.getFirst().tagName())) {
            return current.strip();
        }
        HtmlTopLevelNode firstHeading = nodes.getFirst();
        HtmlTopLevelNode leadNode = null;
        for (int i = 1; i < nodes.size(); i++) {
            HtmlTopLevelNode node = nodes.get(i);
            if (List.of("h2", "h3").contains(node.tagName())) {
                break;
            }
            boolean paragraphLead = "p".equals(node.tagName()) && !htmlText(node.html()).isBlank();
            boolean sectionLead = "section".equals(node.tagName())
                    && "lead".equals(nullToEmpty(htmlAttribute(node.openingTag(), "data-template-block")).toLowerCase())
                    && !htmlText(node.html()).isBlank();
            if (paragraphLead || sectionLead) {
                leadNode = node;
                break;
            }
        }
        if (leadNode == null) {
            return current.strip();
        }
        StringBuilder result = new StringBuilder(current);
        result.delete(leadNode.start(), leadNode.end());
        result.insert(firstHeading.start(), leadNode.html().strip() + "\n");
        return result.toString().strip();
    }

    /**
     * 解析 HTML 片段顶层内容节点。
     *
     * @param html HTML 片段
     * @return 顶层内容节点列表
     */
    private List<HtmlTopLevelNode> topLevelHtmlContentNodes(String html) {
        String source = nullToEmpty(html);
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        int cursor = 0;
        while (matcher.find(cursor)) {
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>")
                    || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String nodeHtml = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), nodeHtml.length()));
            String htmlNode = source.substring(matcher.start(), end);
            if (hasVisibleTopLevelContent(htmlNode)) {
                nodes.add(new HtmlTopLevelNode(tagName, matcher.start(), matcher.end(), end, openingTag, htmlNode));
            }
            cursor = Math.max(matcher.end(), end);
        }
        return nodes;
    }

    /**
     * 判断顶层节点是否有正文可见内容或需要保留的结构内容。
     *
     * @param html 顶层节点 HTML
     * @return 有效内容返回 true
     */
    private boolean hasVisibleTopLevelContent(String html) {
        String value = nullToEmpty(html);
        return !htmlText(value).isBlank()
                || Pattern.compile("(?is)<(?:img|table|pre|blockquote|ul|ol|section)\\b").matcher(value).find();
    }

    /**
     * 根据起始标签位置提取完整元素 HTML。
     *
     * @param html       HTML 文本
     * @param startIndex 起始标签位置
     * @param tagName    标签名
     * @return 元素 HTML
     */
    private String extractElementHtml(String html, int startIndex, String tagName) {
        String source = nullToEmpty(html);
        if (startIndex < 0 || startIndex >= source.length()) {
            return "";
        }
        String tag = nullToEmpty(tagName);
        Matcher matcher = Pattern.compile("(?is)</?" + Pattern.quote(tag) + "\\b[^>]*>").matcher(source);
        matcher.region(startIndex, source.length());
        int depth = 0;
        while (matcher.find()) {
            String token = matcher.group();
            boolean closing = token.startsWith("</");
            boolean selfClosing = token.endsWith("/>");
            if (closing) {
                depth--;
                if (depth <= 0) {
                    return source.substring(startIndex, matcher.end());
                }
            } else if (!selfClosing) {
                depth++;
            }
        }
        return source.substring(startIndex);
    }

    /**
     * 读取 HTML 开始标签上的属性。
     *
     * @param openingTag HTML 开始标签
     * @param attrName   属性名
     * @return 属性值，不存在时返回空字符串
     */
    private String htmlAttribute(String openingTag, String attrName) {
        String tag = nullToEmpty(openingTag);
        String name = Pattern.quote(nullToEmpty(attrName));
        Matcher quoted = Pattern.compile("(?is)\\b" + name + "\\s*=\\s*([\"'])(.*?)\\1").matcher(tag);
        if (quoted.find()) {
            return quoted.group(2);
        }
        Matcher unquoted = Pattern.compile("(?is)\\b" + name + "\\s*=\\s*([^\\s>]+)").matcher(tag);
        return unquoted.find() ? unquoted.group(1) : "";
    }

    /**
     * 移除正文模型不应输出的脚本、嵌入和页面元信息标签。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String removeUnsupportedHtmlTags(String html) {
        String cleaned = UNSAFE_HTML_BLOCK_PATTERN.matcher(nullToEmpty(html)).replaceAll("");
        return UNSAFE_HTML_EMPTY_TAG_PATTERN.matcher(cleaned).replaceAll("");
    }

    /**
     * 移除模型图片及其短图注父容器，避免删图后留下孤立图注。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String removeShortGeneratedMediaWrappers(String html) {
        return Pattern.compile("(?is)<(p|div|section)(\\b[^>]*)>(.*?)</\\1>")
                .matcher(nullToEmpty(html))
                .replaceAll(matchResult -> shouldRemoveShortGeneratedMediaWrapper(matchResult.group(2), matchResult.group(3)) ? "" : matchResult.group());
    }

    /**
     * 判断容器是否主要由模型自行生成的图片和短图注组成。
     *
     * @param attrs     容器属性
     * @param innerHtml 容器内部 HTML
     * @return 应整体移除时返回 true
     */
    private boolean shouldRemoveShortGeneratedMediaWrapper(String attrs, String innerHtml) {
        String attrText = nullToEmpty(attrs);
        String inner = nullToEmpty(innerHtml);
        if (Pattern.compile("(?is)data-ai-inline-image-slot").matcher(attrText + " " + inner).find()) {
            return false;
        }
        boolean hasGeneratedImage = Pattern.compile("(?is)<img\\b(?![^>]*data-ai-inline-image-slot)[^>]*>").matcher(inner).find();
        boolean hasSvg = Pattern.compile("(?is)<svg\\b").matcher(inner).find();
        if (!hasGeneratedImage && !hasSvg) {
            return false;
        }
        String text = htmlText(inner).replaceAll("\\s+", "");
        return text.length() <= 80;
    }

    /**
     * 修复 HTML 中误混的 Markdown 标题和分隔线。
     *
     * @param html HTML 片段
     * @return 修复后的 HTML
     */
    private String repairMarkdownMarkersInsideHtml(String html) {
        String repaired = nullToEmpty(html);
        repaired = Pattern.compile("(?is)<(p|div|section)(\\b[^>]*)>\\s*(#{1,6})\\s+(.+?)\\s*</\\1>").matcher(repaired).replaceAll(matchResult -> {
            if (containsHtmlElement(matchResult.group(4))) {
                return matchResult.group();
            }
            int level = Math.min(6, matchResult.group(3).length());
            String heading = htmlText(matchResult.group(4)).strip();
            return heading.isBlank() ? "" : "<h" + level + ">" + htmlEscape(heading) + "</h" + level + ">";
        });
        repaired = Pattern.compile("(?is)<(p|div|section)(\\b[^>]*)>\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*</\\1>").matcher(repaired).replaceAll("");
        return repaired;
    }

    /**
     * 判断 HTML 片段内是否已有元素标签。
     *
     * @param html HTML 片段
     * @return 有元素标签时返回 true
     */
    private boolean containsHtmlElement(String html) {
        return TAG_PATTERN.matcher(nullToEmpty(html)).find();
    }

    /**
     * 修复 HTML 段落中残留的 Markdown 管道表格。
     *
     * @param html HTML 片段
     * @return 修复后的 HTML
     */
    private String repairPipeTablesInsideHtml(String html) {
        return Pattern.compile("(?is)<(p|div|section)(\\b[^>]*)>(.*?)</\\1>").matcher(nullToEmpty(html)).replaceAll(matchResult -> {
            String innerHtml = matchResult.group(3);
            String withoutBreaks = Pattern.compile("(?is)<br\\s*/?>").matcher(innerHtml).replaceAll("");
            if (TAG_PATTERN.matcher(withoutBreaks).find()) {
                return matchResult.group();
            }
            String tableHtml = parsePipeTableText(htmlText(innerHtml));
            return tableHtml.isBlank() ? matchResult.group() : tableHtml;
        });
    }

    /**
     * 把 Markdown 管道表格文本解析为 HTML 表格。
     *
     * @param text 表格文本
     * @return 表格 HTML，无法解析时返回空字符串
     */
    private String parsePipeTableText(String text) {
        List<String> lines = new ArrayList<>();
        for (String rawLine : nullToEmpty(text).split("\\R")) {
            String line = rawLine.strip();
            if (!line.isBlank()) {
                lines.add(line);
            }
        }
        if (lines.size() < 2 || lines.stream().anyMatch(line -> !line.contains("|"))) {
            return "";
        }
        List<List<String>> rows = new ArrayList<>();
        for (String line : lines) {
            List<String> cells = splitPipeTableRow(line);
            if (cells.size() >= 2 && cells.stream().anyMatch(cell -> !cell.isBlank())) {
                rows.add(cells);
            }
        }
        if (rows.size() < 2) {
            return "";
        }
        List<String> header = rows.getFirst();
        List<List<String>> bodyRows = new ArrayList<>();
        int bodyStart = isPipeTableSeparatorRow(rows.get(1)) ? 2 : 1;
        for (int i = bodyStart; i < rows.size(); i++) {
            bodyRows.add(rows.get(i));
        }
        if (bodyRows.isEmpty()) {
            return "";
        }
        int columnCount = header.size();
        for (List<String> row : bodyRows) {
            columnCount = Math.max(columnCount, row.size());
        }
        if (columnCount <= 1) {
            return "";
        }
        List<String> normalizedHeader = normalizePipeTableRow(header, columnCount);
        if (normalizedHeader.stream().allMatch(String::isBlank)) {
            normalizedHeader = fallbackTableHeaders(columnCount);
        }
        List<String> headCells = new ArrayList<>();
        for (String cell : normalizedHeader) {
            headCells.add("<th>" + htmlEscape(cell) + "</th>");
        }
        List<String> bodyHtml = new ArrayList<>();
        for (List<String> row : bodyRows) {
            List<String> cells = new ArrayList<>();
            for (String cell : normalizePipeTableRow(row, columnCount)) {
                cells.add("<td>" + htmlEscape(cell) + "</td>");
            }
            bodyHtml.add("<tr>" + String.join("", cells) + "</tr>");
        }
        return "<table data-template-block=\"table\"><thead><tr>" + String.join("", headCells) + "</tr></thead><tbody>" + String.join("", bodyHtml) + "</tbody></table>";
    }

    /**
     * 拆分管道表格行。
     *
     * @param line 原始行
     * @return 单元格列表
     */
    private List<String> splitPipeTableRow(String line) {
        String value = nullToEmpty(line).strip();
        if (value.startsWith("|")) {
            value = value.substring(1);
        }
        if (value.endsWith("|")) {
            value = value.substring(0, value.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        for (String cell : value.split("\\|", -1)) {
            cells.add(cell.strip());
        }
        return cells;
    }

    /**
     * 判断是否为 Markdown 管道表格分隔行。
     *
     * @param row 单元格列表
     * @return 是分隔行时返回 true
     */
    private boolean isPipeTableSeparatorRow(List<String> row) {
        return !row.isEmpty() && row.stream().allMatch(cell -> cell.matches("^\\s*:?-{2,}:?\\s*$"));
    }

    /**
     * 把表格行补齐到指定列数。
     *
     * @param row         原始行
     * @param columnCount 列数
     * @return 补齐后的行
     */
    private List<String> normalizePipeTableRow(List<String> row, int columnCount) {
        List<String> normalized = new ArrayList<>();
        for (int i = 0; i < columnCount; i++) {
            normalized.add(i < row.size() ? row.get(i) : "");
        }
        return normalized;
    }

    /**
     * 构造缺失表头时的兜底表头。
     *
     * @param columnCount 列数
     * @return 表头列表
     */
    private List<String> fallbackTableHeaders(int columnCount) {
        if (columnCount == 1) {
            return List.of("维度");
        }
        if (columnCount == 2) {
            return List.of("维度", "说明");
        }
        if (columnCount == 3) {
            return List.of("产业链环节", "现有状态", "变化");
        }
        if (columnCount == 4) {
            return List.of("维度", "现有状态", "变化", "影响");
        }
        List<String> headers = new ArrayList<>();
        for (int i = 1; i <= Math.max(1, columnCount); i++) {
            headers.add("列 " + i);
        }
        return headers;
    }

    /**
     * 修复模型返回表格里的空表头。
     *
     * @param html HTML 片段
     * @return 修复后的 HTML
     */
    private String repairEmptyTableHeaders(String html) {
        return Pattern.compile("(?is)<table\\b[^>]*>.*?</table>").matcher(nullToEmpty(html)).replaceAll(matchResult -> repairEmptyTableHeadersInTable(matchResult.group()));
    }

    /**
     * 修复单个表格里的空表头。
     *
     * @param tableHtml 表格 HTML
     * @return 修复后的表格 HTML
     */
    private String repairEmptyTableHeadersInTable(String tableHtml) {
        Matcher rowMatcher = Pattern.compile("(?is)<tr\\b[^>]*>.*?</tr>").matcher(tableHtml);
        if (!rowMatcher.find()) {
            return tableHtml;
        }
        String rowHtml = rowMatcher.group();
        List<HtmlDirectChildNode> headerCells = directChildNodes(rowHtml, "tr", "th");
        if (headerCells.isEmpty()) {
            return tableHtml;
        }
        for (HtmlDirectChildNode cell : headerCells) {
            if (!htmlText(cell.innerHtml()).isBlank()) {
                return tableHtml;
            }
        }
        List<String> headers = fallbackTableHeaders(headerCells.size());
        StringBuilder repairedRow = new StringBuilder(rowHtml);
        for (int i = headerCells.size() - 1; i >= 0; i--) {
            HtmlDirectChildNode cell = headerCells.get(i);
            String cellHtml = rowHtml.substring(cell.start(), cell.end());
            Matcher cellMatcher = Pattern.compile("(?is)(<th\\b[^>]*>).*?(</th>)").matcher(cellHtml);
            if (cellMatcher.find()) {
                String repairedCell = cellMatcher.group(1) + htmlEscape(headers.get(i)) + cellMatcher.group(2);
                repairedRow.replace(cell.start(), cell.end(), repairedCell);
            }
        }
        return tableHtml.substring(0, rowMatcher.start()) + repairedRow + tableHtml.substring(rowMatcher.end());
    }

    /**
     * 读取指定元素的直接子节点。
     *
     * @param elementHtml 元素 HTML
     * @param parentTag   父标签名
     * @param childTag    子标签名
     * @return 直接子节点列表
     */
    private List<HtmlDirectChildNode> directChildNodes(String elementHtml, String parentTag, String childTag) {
        String source = nullToEmpty(elementHtml);
        int openingEnd = source.indexOf('>');
        int closingStart = lastClosingTagStart(source, parentTag);
        if (openingEnd < 0 || closingStart <= openingEnd) {
            return List.of();
        }
        String parentInner = source.substring(openingEnd + 1, closingStart);
        List<HtmlDirectChildNode> children = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<(/?)([a-z][a-z0-9:-]*)(\\b[^>]*)>").matcher(parentInner);
        List<String> stack = new ArrayList<>();
        while (matcher.find()) {
            String tagName = matcher.group(2).toLowerCase();
            String token = matcher.group();
            boolean closing = "/".equals(matcher.group(1));
            boolean selfClosing = token.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            if (!closing && stack.isEmpty() && tagName.equals(childTag)) {
                String childHtml = extractElementHtml(parentInner, matcher.start(), tagName);
                if (!childHtml.isBlank()) {
                    int childEnd = matcher.start() + childHtml.length();
                    children.add(new HtmlDirectChildNode(openingEnd + 1 + matcher.start(), openingEnd + 1 + childEnd, htmlElementInnerHtml(childHtml, tagName)));
                }
            }
            if (closing) {
                popHtmlStackTag(stack, tagName);
            } else if (!selfClosing) {
                stack.add(tagName);
            }
        }
        return children;
    }

    /**
     * 查找最后一个指定关闭标签的开始位置。
     *
     * @param html    HTML 片段
     * @param tagName 标签名
     * @return 关闭标签开始位置
     */
    private int lastClosingTagStart(String html, String tagName) {
        Matcher closingMatcher = Pattern.compile("(?is)</" + Pattern.quote(tagName) + "\\s*>").matcher(nullToEmpty(html));
        int closingStart = -1;
        while (closingMatcher.find()) {
            closingStart = closingMatcher.start();
        }
        return closingStart;
    }

    /**
     * 清理 Markdown 正文尾部的纯分隔线。
     *
     * @param markdown Markdown 正文
     * @return 清理后的 Markdown 正文
     */
    private String stripTrailingMarkdownRules(String markdown) {
        return Pattern.compile("(?s)(?:\\n\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*)+$")
                .matcher(nullToEmpty(markdown).strip())
                .replaceFirst("")
                .strip();
    }

    /**
     * 拆掉 Markdown 开头整块粗体，避免模型把首段包装成强调段。
     *
     * @param markdown Markdown 正文
     * @return 清理后的 Markdown 正文
     */
    private String stripOpeningFullBoldMarkdown(String markdown) {
        String value = nullToEmpty(markdown).strip();
        if (value.isBlank()) {
            return "";
        }
        Matcher separator = Pattern.compile("\\R\\s*\\R").matcher(value);
        int firstBlockEnd = separator.find() ? separator.start() : value.length();
        String firstBlock = value.substring(0, firstBlockEnd).strip();
        String rest = value.substring(firstBlockEnd);
        String unwrapped = unwrapFullBoldMarkdownBlock(firstBlock);
        if (!unwrapped.equals(firstBlock) && !unwrapped.isBlank()) {
            return (unwrapped + rest).strip();
        }
        return value;
    }

    /**
     * 拆掉单个 Markdown 块外层完整粗体标记。
     *
     * @param block Markdown 块
     * @return 拆掉外层粗体后的块
     */
    private String unwrapFullBoldMarkdownBlock(String block) {
        String value = nullToEmpty(block).strip();
        Matcher star = Pattern.compile("(?s)^\\*\\*([^*\\n][\\s\\S]*?)\\*\\*$").matcher(value);
        if (star.find()) {
            return star.group(1).strip();
        }
        Matcher underscore = Pattern.compile("(?s)^__([^_\\n][\\s\\S]*?)__$").matcher(value);
        if (underscore.find()) {
            return underscore.group(1).strip();
        }
        return value;
    }

    /**
     * 去除 Markdown 正文中模型重复输出的长段落。
     *
     * @param markdown Markdown 正文
     * @return 去重后的 Markdown 正文
     */
    private String dedupeRepeatedMarkdownParagraphs(String markdown) {
        String value = nullToEmpty(markdown).strip();
        if (value.isBlank()) {
            return "";
        }
        List<String> seen = new ArrayList<>();
        List<String> blocks = new ArrayList<>();
        for (String block : value.split("\\n{2,}")) {
            String paragraph = block.strip();
            if (paragraph.isBlank()) {
                continue;
            }
            String key = repeatedParagraphKey(paragraph);
            if (key.length() >= 24) {
                if (seen.contains(key)) {
                    continue;
                }
                seen.add(key);
            }
            blocks.add(paragraph);
        }
        return String.join("\n\n", blocks).strip();
    }

    /**
     * 构造重复段落判断键。
     *
     * @param paragraph 段落文本
     * @return 归一化后的判断键
     */
    private String repeatedParagraphKey(String paragraph) {
        String value = nullToEmpty(paragraph).replaceAll("\\s+", "");
        return Pattern.compile("[#*_`>~\\-—。，、！？；：,.!?;:（）()「」《》\"“”'‘’]")
                .matcher(value)
                .replaceAll("");
    }

    /**
     * 清理正文尾部的分隔线和空块。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String stripTrailingHtmlRules(String html) {
        String current = nullToEmpty(html).strip();
        while (!current.isBlank()) {
            String before = current;
            current = Pattern.compile("(?is)\\s*<hr\\b[^>]*>\\s*$").matcher(current).replaceFirst("");
            current = stripTrailingEmptyHtmlBlock(current, "p");
            current = stripTrailingEmptyHtmlBlock(current, "div");
            current = stripTrailingEmptyHtmlBlock(current, "section");
            if (before.equals(current)) {
                break;
            }
            current = current.strip();
        }
        return current;
    }

    /**
     * 清理指定标签的尾部空块。
     *
     * @param html    HTML 片段
     * @param tagName 标签名
     * @return 清理后的 HTML
     */
    private String stripTrailingEmptyHtmlBlock(String html, String tagName) {
        String source = nullToEmpty(html);
        Matcher matcher = Pattern.compile("(?is)<" + Pattern.quote(tagName) + "\\b[^>]*>").matcher(source);
        int lastStart = -1;
        String lastElement = "";
        while (matcher.find()) {
            String element = extractElementHtml(source, matcher.start(), tagName);
            int end = matcher.start() + element.length();
            if (!element.isBlank() && source.substring(end).isBlank()) {
                lastStart = matcher.start();
                lastElement = element;
            }
        }
        if (lastStart < 0) {
            return html;
        }
        String innerHtml = htmlElementInnerHtml(lastElement, tagName);
        if (!htmlText(innerHtml).isBlank() || containsProtectedEmptyBlockContent(innerHtml)) {
            return html;
        }
        return source.substring(0, lastStart).stripTrailing();
    }

    /**
     * 提取单个元素的内部 HTML。
     *
     * @param elementHtml 完整元素 HTML
     * @param tagName     标签名
     * @return 元素内部 HTML
     */
    private String htmlElementInnerHtml(String elementHtml, String tagName) {
        String source = nullToEmpty(elementHtml);
        int openingEnd = source.indexOf('>');
        if (openingEnd < 0) {
            return "";
        }
        Matcher closingMatcher = Pattern.compile("(?is)</" + Pattern.quote(tagName) + "\\s*>").matcher(source);
        int closingStart = -1;
        while (closingMatcher.find()) {
            closingStart = closingMatcher.start();
        }
        if (closingStart < 0 || closingStart <= openingEnd) {
            return "";
        }
        return source.substring(openingEnd + 1, closingStart);
    }

    /**
     * 判断空块里是否有需要保留的结构内容。
     *
     * @param html HTML 片段
     * @return 有图片、表格、预格式化块或矢量内容时返回 true
     */
    private boolean containsProtectedEmptyBlockContent(String html) {
        return Pattern.compile("(?is)<(?:img|table|pre|svg)\\b").matcher(nullToEmpty(html)).find();
    }

    /**
     * 拆掉首个正文段落开头的整段粗体标签。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String unwrapOpeningFullBoldHtml(String html) {
        String source = nullToEmpty(html);
        Matcher paragraphMatcher = Pattern.compile("(?is)<p(\\b[^>]*)>(.*?)</p>").matcher(source);
        StringBuilder result = new StringBuilder();
        while (paragraphMatcher.find()) {
            String attrs = paragraphMatcher.group(1);
            String innerHtml = paragraphMatcher.group(2);
            if (attrs != null && attrs.toLowerCase().contains("data-standard-tail")) {
                continue;
            }
            if (htmlText(innerHtml).isBlank()) {
                continue;
            }
            String repairedInner = unwrapLeadingStrongTag(innerHtml);
            if (!repairedInner.equals(innerHtml)) {
                paragraphMatcher.appendReplacement(result, Matcher.quoteReplacement("<p" + attrs + ">" + repairedInner + "</p>"));
                paragraphMatcher.appendTail(result);
                return result.toString();
            }
            break;
        }
        return source;
    }

    /**
     * 拆掉片段开头的 strong 或 b 标签。
     *
     * @param innerHtml 段落内部 HTML
     * @return 拆掉粗体标签后的 HTML
     */
    private String unwrapLeadingStrongTag(String innerHtml) {
        return Pattern.compile("(?is)^(\\s*)<(strong|b)\\b[^>]*>(.*?)</\\2>")
                .matcher(nullToEmpty(innerHtml))
                .replaceFirst(matchResult -> matchResult.group(1) + matchResult.group(3));
    }

    /**
     * 清理段落内和顶层的空行 br 残留。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String removeBlankLineArtifactsHtml(String html) {
        String value = Pattern.compile("(?is)<p(\\b[^>]*)>(.*?)</p>")
                .matcher(nullToEmpty(html))
                .replaceAll(matchResult -> repairParagraphBlankLineArtifacts(matchResult.group(1), matchResult.group(2)));
        value = removeContainerLevelBreakTags(value);
        value = Pattern.compile("(?is)^\\s*(?:<br\\s*/?>\\s*)+").matcher(value).replaceFirst("");
        value = Pattern.compile("(?is)(?:\\s*<br\\s*/?>\\s*)+$").matcher(value).replaceFirst("");
        value = Pattern.compile("(?is)(</(?:p|h[1-6]|section|div|article|blockquote|table|ul|ol)>)(?:\\s*<br\\s*/?>\\s*)+(?=<(?:p|h[1-6]|section|div|article|blockquote|table|ul|ol)\\b)")
                .matcher(value)
                .replaceAll("$1\n");
        return value;
    }

    /**
     * 移除容器直系子级里的换行标签。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String removeContainerLevelBreakTags(String html) {
        String source = nullToEmpty(html);
        Matcher matcher = Pattern.compile("(?is)<(/?)([a-z][a-z0-9:-]*)(\\b[^>]*)>").matcher(source);
        StringBuilder result = new StringBuilder();
        List<String> stack = new ArrayList<>();
        int cursor = 0;
        while (matcher.find()) {
            result.append(source, cursor, matcher.start());
            String tagName = matcher.group(2).toLowerCase();
            String token = matcher.group();
            boolean closing = "/".equals(matcher.group(1));
            boolean selfClosing = token.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            if ("br".equals(tagName) && shouldRemoveBreakForParent(stack.isEmpty() ? "" : stack.getLast())) {
                cursor = matcher.end();
                continue;
            }
            result.append(token);
            if (closing) {
                popHtmlStackTag(stack, tagName);
            } else if (!selfClosing) {
                stack.add(tagName);
            }
            cursor = matcher.end();
        }
        result.append(source.substring(cursor));
        return result.toString();
    }

    /**
     * 判断当前父级下的换行标签是否应该移除。
     *
     * @param parentTag 父级标签名
     * @return 需要移除时返回 true
     */
    private boolean shouldRemoveBreakForParent(String parentTag) {
        return List.of("", "body", "div", "section", "article").contains(nullToEmpty(parentTag).toLowerCase());
    }

    /**
     * 从 HTML 栈中弹出指定标签。
     *
     * @param stack   标签栈
     * @param tagName 标签名
     */
    private void popHtmlStackTag(List<String> stack, String tagName) {
        for (int i = stack.size() - 1; i >= 0; i--) {
            if (stack.get(i).equals(tagName)) {
                stack.subList(i, stack.size()).clear();
                return;
            }
        }
    }

    /**
     * 清理单个段落内的首尾 br、重复 br 和纯空段落。
     *
     * @param attrs     段落属性
     * @param innerHtml 段落内部 HTML
     * @return 清理后的段落 HTML
     */
    private String repairParagraphBlankLineArtifacts(String attrs, String innerHtml) {
        String repaired = nullToEmpty(innerHtml);
        repaired = Pattern.compile("(?is)^\\s*(?:<br\\s*/?>\\s*)+").matcher(repaired).replaceFirst("");
        repaired = Pattern.compile("(?is)(?:\\s*<br\\s*/?>)+\\s*$").matcher(repaired).replaceFirst("");
        repaired = Pattern.compile("(?is)(?:<br\\s*/?>\\s*){2,}").matcher(repaired).replaceAll("<br/>");
        if (htmlText(repaired).isBlank() && !containsParagraphProtectedEmptyBlockContent(repaired)) {
            return "";
        }
        return "<p" + attrs + ">" + repaired + "</p>";
    }

    /**
     * 判断空段落里是否有需要保留的结构内容。
     *
     * @param html 段落内部 HTML
     * @return 有图片、表格、矢量、代码或预格式化块时返回 true
     */
    private boolean containsParagraphProtectedEmptyBlockContent(String html) {
        return Pattern.compile("(?is)<(?:img|table|svg|code|pre)\\b").matcher(nullToEmpty(html)).find();
    }

    /**
     * 修复模型把小节标题和正文写进同一个标题标签的情况。
     *
     * @param html HTML 片段
     * @return 拆分标题和正文后的 HTML
     */
    private String repairHeadingBodyBoundariesHtml(String html) {
        ProtectedHtml protectedHtml = protectHeadingBoundaryExcludedHeadings(nullToEmpty(html));
        String repaired = HTML_BODY_HEADING_PATTERN.matcher(protectedHtml.html()).replaceAll(matchResult -> {
            String tagName = matchResult.group(1).toLowerCase();
            String attrs = matchResult.group(2);
            String innerHtml = matchResult.group(3);
            String text = htmlText(innerHtml);
            HeadingBodySplit split = splitHeadingInlineBodyText(text);
            if (split == null) {
                return matchResult.group();
            }
            return "<" + tagName + attrs + ">" + htmlEscape(split.heading()) + "</" + tagName + ">\n<p>" + htmlEscape(split.body()) + "</p>";
        });
        return wrapTextSiblingsAfterHeadings(restoreProtectedHtml(repaired, protectedHtml.fragments()));
    }

    /**
     * 把标题后紧跟的裸文本兄弟节点包成段落。
     *
     * @param html HTML 片段
     * @return 修复后的 HTML
     */
    private String wrapTextSiblingsAfterHeadings(String html) {
        return Pattern.compile("(?is)(</h[23]>)([^<]+)(?=<|$)")
                .matcher(nullToEmpty(html))
                .replaceAll(matchResult -> {
                    String text = nullToEmpty(matchResult.group(2)).strip();
                    if (text.isBlank()) {
                        return matchResult.group();
                    }
                    return matchResult.group(1) + "\n<p>" + htmlEscape(text) + "</p>";
                });
    }

    /**
     * 保护不参与标题正文拆分的标题节点。
     *
     * @param html HTML 片段
     * @return 已替换保护标记的 HTML
     */
    private ProtectedHtml protectHeadingBoundaryExcludedHeadings(String html) {
        String source = nullToEmpty(html);
        List<String> fragments = new ArrayList<>();
        String protectedHtml = protectHeadingsInsideAttributeBlocks(
                source,
                "data-standard-tail",
                "1",
                Pattern.compile("(?is)<h[23]\\b[^>]*>.*?</h[23]>"),
                fragments
        );
        protectedHtml = protectHeadingsInsideAttributeBlocks(
                protectedHtml,
                "data-template-block",
                "cards",
                Pattern.compile("(?is)<h3\\b[^>]*>.*?</h3>"),
                fragments
        );
        return new ProtectedHtml(protectedHtml, fragments);
    }

    /**
     * 保护指定属性块内部的标题节点。
     *
     * @param html            HTML 片段
     * @param attributeName   属性名
     * @param attributeValue  属性值
     * @param headingPattern  需要保护的标题标签模式
     * @param fragments       保护片段列表
     * @return 替换保护标记后的 HTML
     */
    private String protectHeadingsInsideAttributeBlocks(String html,
                                                        String attributeName,
                                                        String attributeValue,
                                                        Pattern headingPattern,
                                                        List<String> fragments) {
        String source = nullToEmpty(html);
        Matcher matcher = attributeBlockPattern(attributeName, attributeValue).matcher(source);
        StringBuilder result = new StringBuilder(source);
        List<int[]> ranges = new ArrayList<>();
        while (matcher.find()) {
            String tagName = matcher.group(1).toLowerCase();
            String blockHtml = extractElementHtml(source, matcher.start(), tagName);
            if (!blockHtml.isBlank()) {
                ranges.add(new int[]{matcher.start(), matcher.start() + blockHtml.length()});
            }
        }
        for (int i = ranges.size() - 1; i >= 0; i--) {
            int[] range = ranges.get(i);
            String block = result.substring(range[0], range[1]);
            String protectedBlock = protectHeadingBlock(block, headingPattern, fragments);
            result.replace(range[0], range[1], protectedBlock);
        }
        return result.toString();
    }

    /**
     * 构造属性块匹配模式。
     *
     * @param attributeName  属性名
     * @param attributeValue 属性值
     * @return 属性块开始标签模式
     */
    private Pattern attributeBlockPattern(String attributeName, String attributeValue) {
        String name = Pattern.quote(nullToEmpty(attributeName));
        String value = Pattern.quote(nullToEmpty(attributeValue));
        String quotedAttr = "\\b" + name + "\\s*=\\s*([\"'])" + value + "\\2";
        String unquotedAttr = "\\b" + name + "\\s*=\\s*" + value + "(?=\\s|>)";
        return Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b(?=[^>]*(?:" + quotedAttr + "|" + unquotedAttr + "))[^>]*>");
    }

    /**
     * 保护单个 HTML 块内匹配的标题节点。
     *
     * @param block          HTML 块
     * @param headingPattern 需要保护的标题标签模式
     * @param fragments      保护片段列表
     * @return 替换保护标记后的 HTML 块
     */
    private String protectHeadingBlock(String block, Pattern headingPattern, List<String> fragments) {
        return headingPattern.matcher(nullToEmpty(block)).replaceAll(matchResult -> {
            int index = fragments.size();
            fragments.add(matchResult.group());
            return protectedHtmlToken(index);
        });
    }

    /**
     * 还原受保护的 HTML 片段。
     *
     * @param html      含保护标记的 HTML
     * @param fragments 保护片段列表
     * @return 还原后的 HTML
     */
    private String restoreProtectedHtml(String html, List<String> fragments) {
        String restored = nullToEmpty(html);
        for (int i = 0; i < fragments.size(); i++) {
            restored = restored.replace(protectedHtmlToken(i), fragments.get(i));
        }
        return restored;
    }

    /**
     * 构造 HTML 保护标记。
     *
     * @param index 保护片段序号
     * @return 保护标记
     */
    private String protectedHtmlToken(int index) {
        return "__PIP_STUDIO_HTML_PROTECTED_" + index + "__";
    }

    /**
     * 按中文正文特征拆分误写在标题里的正文。
     *
     * @param text 标题标签可见文本
     * @return 可拆分时返回标题和正文
     */
    private HeadingBodySplit splitHeadingInlineBodyText(String text) {
        String value = nullToEmpty(text).replaceAll("\\s+", " ").strip();
        if (value.length() < 24) {
            return null;
        }
        Matcher firstSpace = Pattern.compile("\\s+").matcher(value);
        if (firstSpace.find()) {
            String heading = value.substring(0, firstSpace.start()).strip();
            String body = value.substring(firstSpace.end()).strip();
            boolean headingHasLatinOrDigit = Pattern.compile("[A-Za-z0-9]").matcher(heading).find();
            boolean bodyLooksLikeSentence = Pattern.compile("(?:是|这|已经|现在|今年|去年|从|在|把|给|对|要|能|需要|可能|大概率|如果|但|不过|OpenAI|DeepSeek|OpenClaw|\\d)", Pattern.CASE_INSENSITIVE)
                    .matcher(body)
                    .find();
            if (heading.length() >= 4 && heading.length() <= 18 && body.length() >= 10 && !headingHasLatinOrDigit && bodyLooksLikeSentence) {
                return new HeadingBodySplit(heading.replaceAll("[：:]+$", ""), body);
            }
        }
        for (String punctuation : List.of("。", "！", "？")) {
            int index = value.indexOf(punctuation);
            if (index >= 8 && index <= 28 && value.substring(index + 1).strip().length() >= 10) {
                String heading = value.substring(0, index).strip();
                String body = value.substring(index + 1).strip();
                if (!heading.isBlank() && !body.isBlank()) {
                    return new HeadingBodySplit(heading, body);
                }
            }
        }
        return null;
    }

    /**
     * 把模型正文里的二级标题降为正文中标题，避免正文重复文章主标题层级。
     *
     * @param html HTML 片段
     * @return 降级后的 HTML
     */
    private String demoteGeneratedBodyH2Headings(String html) {
        ProtectedHtml protectedHtml = protectHeadingsInsideStandardTail(nullToEmpty(html), HTML_H2_PATTERN);
        String repaired = HTML_H2_PATTERN.matcher(protectedHtml.html()).replaceAll(matchResult -> {
            String attrs = demoteHeadingAttributes(matchResult.group(1));
            return "<h3" + attrs + ">" + matchResult.group(2) + "</h3>";
        });
        return restoreProtectedHtml(repaired, protectedHtml.fragments());
    }

    /**
     * 保护标准文末内部的指定标题节点。
     *
     * @param html           HTML 片段
     * @param headingPattern 需要保护的标题标签模式
     * @return 已替换保护标记的 HTML
     */
    private ProtectedHtml protectHeadingsInsideStandardTail(String html, Pattern headingPattern) {
        List<String> fragments = new ArrayList<>();
        String protectedHtml = protectHeadingsInsideAttributeBlocks(
                html,
                "data-standard-tail",
                "1",
                headingPattern,
                fragments
        );
        return new ProtectedHtml(protectedHtml, fragments);
    }

    /**
     * 调整二级标题降级后的行内样式。
     *
     * @param attrs 原始属性文本
     * @return 调整后的属性文本
     */
    private String demoteHeadingAttributes(String attrs) {
        String source = nullToEmpty(attrs);
        Matcher styleMatcher = HTML_STYLE_ATTRIBUTE_PATTERN.matcher(source);
        if (!styleMatcher.find()) {
            return source;
        }
        String style = styleMatcher.group(3);
        style = setInlineStyleProperty(style, "font-size", "26px");
        style = setInlineStyleProperty(style, "line-height", "1.35");
        style = setInlineStyleProperty(style, "font-weight", "750");
        style = setInlineStyleProperty(style, "margin", "26px 0 15px 0");
        style = setInlineStyleProperty(style, "padding-left", "12px");
        String replacement = styleMatcher.group(1) + styleMatcher.group(2) + style + styleMatcher.group(2);
        return styleMatcher.replaceFirst(Matcher.quoteReplacement(replacement));
    }

    /**
     * 设置或追加行内样式属性。
     *
     * @param style        原始样式
     * @param propertyName 样式名
     * @param value        样式值
     * @return 调整后的样式
     */
    private String setInlineStyleProperty(String style, String propertyName, String value) {
        String styleText = nullToEmpty(style).strip().replaceAll(";+$", "");
        Pattern propertyPattern = Pattern.compile("(?i)(^|;)\\s*" + Pattern.quote(propertyName) + "\\s*:\\s*[^;]*");
        Matcher matcher = propertyPattern.matcher(styleText);
        if (matcher.find()) {
            return matcher.replaceFirst(Matcher.quoteReplacement(matcher.group(1) + " " + propertyName + ": " + value)).strip().replaceAll(";+$", "");
        }
        if (styleText.isBlank()) {
            return propertyName + ": " + value;
        }
        return styleText + "; " + propertyName + ": " + value;
    }

    /**
     * 判断文本块是否为 Markdown 列表。
     *
     * @param value 文本块
     * @return 是列表时返回 true
     */
    private boolean isMarkdownListBlock(String value) {
        String text = nullToEmpty(value).strip();
        if (text.isBlank()) {
            return false;
        }
        int count = 0;
        for (String line : text.split("\\R")) {
            String stripped = line.strip();
            if (stripped.isBlank()) {
                continue;
            }
            if (!stripped.matches("^(?:[-*+]\\s+|\\d+[.)]\\s+).+")) {
                return false;
            }
            count++;
        }
        return count > 0;
    }

    /**
     * 压缩 HTML 空白和空段落。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String sanitizeHtmlSpacing(String html) {
        String value = EMPTY_HTML_PARAGRAPH_PATTERN.matcher(nullToEmpty(html)).replaceAll("");
        value = value.replaceAll("(?is)(?:<br\\s*/?>\\s*){2,}", "<br/>");
        String blockClose = "</(?:p|h[1-7]|section|div|blockquote|table|ul|ol)>";
        String blockOpen = "<(?:p|h[1-7]|section|div|blockquote|table|ul|ol)\\b";
        value = value.replaceAll("(?is)(" + blockClose + ")\\s*<br\\s*/?>\\s*(" + blockOpen + ")", "$1\n$2");
        value = value.replaceAll("(?is)(" + blockClose + ")\\s*(?:<br\\s*/?>\\s*)+$", "$1");
        value = value.replaceAll("(?is)^(?:\\s*<br\\s*/?>)+\\s*(" + blockOpen + ")", "$1");
        value = value.replaceAll(">\\s*\\n\\s*\\n+\\s*<", ">\n<");
        value = value.replaceAll("[ \\t]+\\n", "\n");
        return value.replaceAll("\\n{3,}", "\n").strip();
    }

    /**
     * 转义 HTML 文本。
     *
     * @param value 原始值
     * @return HTML 安全文本
     */
    private String htmlEscape(Object value) {
        return HtmlUtils.htmlEscape(value == null ? "" : String.valueOf(value));
    }

    /**
     * 提取 HTML 可见文本。
     *
     * @param html HTML 片段
     * @return 可见文本
     */
    private String htmlText(String html) {
        String withoutUnsupportedTags = removeUnsupportedHtmlTags(nullToEmpty(html));
        String withBreaks = withoutUnsupportedTags
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p\\s*>", "\n")
                .replaceAll("(?i)</h[1-6]\\s*>", "\n")
                .replaceAll("(?i)</li\\s*>", "\n");
        String stripped = TAG_PATTERN.matcher(withBreaks).replaceAll(" ");
        return stripped.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n\\s+", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 标题和正文拆分结果。
     *
     * @param heading 小节标题
     * @param body    正文段落
     */
    private record HeadingBodySplit(String heading, String body) {
    }

    /**
     * 受保护 HTML 片段。
     *
     * @param html      已替换保护标记的 HTML
     * @param fragments 保护片段列表
     */
    private record ProtectedHtml(String html, List<String> fragments) {
    }

    /**
     * HTML 顶层节点信息。
     *
     * @param tagName    标签名
     * @param start      节点开始位置
     * @param openingEnd 开始标签结束位置
     * @param end        节点结束位置
     * @param openingTag 开始标签
     * @param html       节点 HTML
     */
    private record HtmlTopLevelNode(String tagName, int start, int openingEnd, int end, String openingTag, String html) {
    }

    /**
     * HTML 直接子节点信息。
     *
     * @param start     节点开始位置
     * @param end       节点结束位置
     * @param innerHtml 节点内部 HTML
     */
    private record HtmlDirectChildNode(int start, int end, String innerHtml) {
    }
}
