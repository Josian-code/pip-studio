package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 版本 2/3 正文的受限 Tiptap JSON 语法校验，不实现编辑器、Markdown 解析或 HTML 渲染。
 * 图片只有显式版本 3 可用，不接受 URL、字节或任意 HTML。
 */
@Service
public class ContentRichTextService {
    /** 单份正文总节点数上限，包含标记，防止大量空块。 */
    private static final int MAX_NODES = 10_000;
    /** 文档树的最大嵌套层数。 */
    private static final int MAX_DEPTH = 32;
    /** 文本总 UTF-16 字符上限，与 Markdown 正文一致。 */
    private static final int MAX_TEXT_CHARS = 200_000;
    /** 结构化正文编码长度，给标题、摘要及外层封装预留空间，单位字符。 */
    private static final int MAX_JSON_CHARS = 1_200_000;
    /** 单表最大行数、列数；暂不开放合并单元格。 */
    private static final int MAX_TABLE_ROWS = 200;
    private static final int MAX_TABLE_COLUMNS = 20;
    /** 链接最多 2048 字符，不允许凭据、空白、反斜线或非 HTTP(S) 协议。 */
    private static final int MAX_LINK_CHARS = 2048;
    /** 重复插图也消耗展示资源，限制总出现次数；资产清单另限 20 项。 */
    private static final int MAX_IMAGE_OCCURRENCES = 40;
    /** 以下是编辑器线协议的语法符号，不是业务状态枚举。 */
    private static final Set<String> BLOCKS = Set.of("paragraph", "heading", "blockquote", "bulletList",
            "orderedList", "codeBlock", "horizontalRule", "table", "templateArticle", "templateDiv", "templateSection", "templateImageBlock", "templateImageCaption");
    /** 可见文本提取时在这些块之后分隔，避免把段落连成一个词。 */
    private static final Set<String> TEXT_LINE_BLOCKS = Set.of("paragraph", "heading", "blockquote", "listItem",
            "codeBlock", "tableRow");
    /** 节点对象及标记对象允许的结构键，未知键一律拒绝。 */
    private static final Set<String> NODE_KEYS = Set.of("type", "attrs", "content", "marks", "text");
    private static final Set<String> MARK_KEYS = Set.of("type", "attrs");
    /** 原编辑器组件元数据仅持久化为有界字符串，不作为脚本或外部资源使用。 */
    private static final Set<String> TEMPLATE_ATTRS = Set.of("style", "class", "data-template-block", "data-ww-source",
            "data-template-asset-id", "data-template-component-origin", "data-template-component-root", "data-template-component-wrapper",
            "data-plan-section-id", "data-plan-anchor-id", "data-plan-anchor-role", "data-plan-component-id", "data-section-index",
            "data-image-id", "data-image-prompt", "data-image-alt", "data-image-caption", "data-image-status", "data-image-width",
            "data-ai-inline-image-slot", "data-generated-inline-image", "data-pip-image-component", "data-pip-image-placeholder",
            "data-pip-image-caption", "data-standard-tail", "data-ww-quote-id");
    /** 每类节点/标记属性白名单，排版 style 另经属性和值校验；仍不接受 src 或任意 HTML。 */
    private static final Map<String, Set<String>> ATTRS = Map.ofEntries(
            Map.entry("bold", Set.of("style")),
            Map.entry("italic", Set.of("style")),
            Map.entry("underline", Set.of("style")),
            Map.entry("strike", Set.of("style")),
            Map.entry("code", Set.of("style")),
            Map.entry("paragraph", Set.of("textAlign", "style")),
            Map.entry("heading", Set.of("level", "textAlign", "style")),
            Map.entry("orderedList", Set.of("start", "type", "style")),
            Map.entry("bulletList", Set.of("style")),
            Map.entry("listItem", Set.of("style")),
            Map.entry("table", Set.of("style")),
            Map.entry("tableRow", Set.of("style")),
            Map.entry("horizontalRule", Set.of("style")),
            Map.entry("blockquote", Set.of("style", "class", "quoteBg", "quoteAccent")),
            Map.entry("templateArticle", TEMPLATE_ATTRS),
            Map.entry("templateDiv", TEMPLATE_ATTRS),
            Map.entry("templateSection", TEMPLATE_ATTRS),
            Map.entry("templateImageBlock", TEMPLATE_ATTRS),
            Map.entry("templateImageCaption", TEMPLATE_ATTRS),
            Map.entry("codeBlock", Set.of("language")),
            Map.entry("tableCell", Set.of("colspan", "rowspan", "colwidth", "align", "style")),
            Map.entry("tableHeader", Set.of("colspan", "rowspan", "colwidth", "align", "style", "headerBg")),
            Map.entry("textStyle", Set.of("color", "fontSize", "lineHeight", "backgroundColor", "style")),
            Map.entry("highlight", Set.of("color")),
            Map.entry("image", Set.of("assetId", "alt")),
            Map.entry("link", Set.of("href", "target", "rel", "class", "title")));
    /** 标记必须与前端正式正文 Schema 同步；不支持原始 HTML 标记。 */
    private static final Set<String> MARKS = Set.of("bold", "italic", "underline", "strike", "code",
            "textStyle", "highlight", "link");
    /** 对齐值和字号与工作区工具一致，空属性表示默认。 */
    private static final Set<String> ALIGNMENTS = Set.of("left", "center", "right", "justify");
    private static final java.util.regex.Pattern STYLE_PROPERTY = java.util.regex.Pattern.compile(
            "(?:color|background(?:-color|-image)?|font-(?:size|weight|family|style)|line-height|letter-spacing|text-(?:align|decoration|indent|transform)|margin(?:-(?:top|right|bottom|left))?|padding(?:-(?:top|right|bottom|left))?|border(?:-(?:top|right|bottom|left))?(?:-(?:width|style|color|radius))?|border-collapse|border-spacing|width|min-width|max-width|height|min-height|max-height|display|align-items|justify-content|aspect-ratio|cursor|vertical-align|list-style-type|box-shadow|opacity|overflow|word-break|white-space|box-sizing)");
    /** CSS 函数只接受颜色和渐变，不接受 URL、变量或可执行表达式。 */
    private static final java.util.regex.Pattern STYLE_FUNCTION = java.util.regex.Pattern.compile("([a-z-]+)\\s*\\(", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * 校验完整正文树并判断是否有可见文字，不访问链接、不修改原值。
     *
     * @param root 版本 2 的唯一正文树；根必须是 doc
     * @return 是否含非空白文字，用于定稿前检查
     */
    public boolean validate(JsonNode root) {
        return inspect(root, false).hasBody();
    }

    /** 单次遍历返回正文可见性与按首次出现排序的图片 ID，不进行资源访问。 */
    public Inspection inspect(JsonNode root, boolean allowImages) {
        var budget = new Budget(allowImages);
        node(root, "root", 0, budget);
        if (root.toString().length() > MAX_JSON_CHARS) fail();
        return new Inspection(budget.hasText || !budget.imageIds.isEmpty(), List.copyOf(budget.imageIds));
    }

    /**
     * 从已校验的中立正文树提取可见文字，供只读文本检查使用；不包含图片地址或平台 HTML。
     *
     * @param root 版本 2/3 的正文树
     * @param allowImages 是否允许版本 3 的插图
     * @return 按块分隔的文字，不修改原正文
     */
    public String visibleText(JsonNode root, boolean allowImages) {
        inspect(root, allowImages);
        var text = new StringBuilder();
        appendVisibleText(root, text);
        return text.toString();
    }

    private void appendVisibleText(JsonNode node, StringBuilder text) {
        String type = node.path("type").asText();
        if ("text".equals(type)) {
            text.append(node.path("text").asText());
        } else if ("hardBreak".equals(type)) {
            text.append('\n');
        } else {
            for (JsonNode child : node.path("content")) appendVisibleText(child, text);
            if (TEXT_LINE_BLOCKS.contains(type)) {
                text.append('\n');
            }
        }
    }

    /**
     * 将已冻结的纯文字富文本投影为安全语义 HTML；只接受本服务验证过的节点和属性。
     *
     * @param root 版本 2 正文树，不包含图片或外部 HTML
     * @return 不带脚本、远程媒体或编辑器私有属性的 HTML 片段
     */
    public String renderTextHtml(JsonNode root) {
        return renderHtml(root, false, assetId -> {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        });
    }

    /**
     * 将已校验的图文树投影为安全 HTML，图片地址仅从服务端回调获取。
     *
     * @param root 版本 3 正文树
     * @param imageSource 对每次图片出现返回非空的受控交付标识，不读取客户端 src
     * @return HTML 片段；不包含原始 HTML 或客户端媒体 URL
     */
    public String renderImageHtml(JsonNode root, Function<Long, String> imageSource) {
        return renderHtml(root, true, imageSource);
    }

    /** 仅供整稿文字修订的稳定锚点投影；图片使用不可访问的素材标识，不能被模型替换。 */
    public String renderRewriteHtml(JsonNode root) {
        inspect(root, true);
        var html = new StringBuilder();
        appendHtml(root, html, id -> "asset:" + id, new int[]{0});
        return html.toString();
    }

    private String renderHtml(JsonNode root, boolean allowImages, Function<Long, String> imageSource) {
        inspect(root, allowImages);
        StringBuilder html = new StringBuilder();
        appendHtml(root, html, imageSource, null);
        return html.toString();
    }

    private void appendHtml(JsonNode node, StringBuilder html, Function<Long, String> imageSource, int[] textIndex) {
        String type = node.path("type").asText();
        JsonNode attrs = node.path("attrs");
        if ("doc".equals(type)) {
            appendChildren(node, html, imageSource, textIndex);
            return;
        }
        if ("text".equals(type)) {
            JsonNode marks = node.path("marks");
            for (JsonNode mark : marks) openMark(mark, html);
            if (textIndex != null) html.append("<span data-pip-text-node=\"").append(textIndex[0]++).append("\">");
            html.append(HtmlUtils.htmlEscape(node.path("text").asText()));
            if (textIndex != null) html.append("</span>");
            for (int i = marks.size() - 1; i >= 0; i--) closeMark(marks.get(i), html);
            return;
        }
        if ("hardBreak".equals(type)) {
            JsonNode marks = node.path("marks");
            for (JsonNode mark : marks) openMark(mark, html);
            html.append("<br>");
            for (int i = marks.size() - 1; i >= 0; i--) closeMark(marks.get(i), html);
            return;
        }
        if ("horizontalRule".equals(type)) {
            html.append("<hr");
            appendStyle(attrs, html);
            html.append('>');
            return;
        }
        if ("image".equals(type)) {
            String source = imageSource.apply(Long.valueOf(attrs.path("assetId").asText()));
            if (source == null || source.isBlank()) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            html.append("<img src=\"").append(HtmlUtils.htmlEscape(source)).append("\" alt=\"")
                    .append(HtmlUtils.htmlEscape(attrs.path("alt").asText())).append('"');
            appendStyle(attrs, html);
            html.append('>');
            return;
        }
        String tag = switch (type) {
            case "templateArticle" -> "article";
            case "templateDiv" -> "div";
            case "templateSection" -> "section";
            case "templateImageBlock" -> "p";
            case "templateImageCaption" -> "span";
            case "paragraph" -> "p";
            case "heading" -> "h" + attrs.path("level").intValue();
            case "blockquote" -> "blockquote";
            case "bulletList" -> "ul";
            case "orderedList" -> "ol";
            case "listItem" -> "li";
            case "codeBlock" -> "pre";
            case "table" -> "table";
            case "tableRow" -> "tr";
            case "tableCell" -> "td";
            case "tableHeader" -> "th";
            default -> throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        };
        html.append('<').append(tag);
        appendStyle(attrs, html);
        if (textIndex != null) {
            for (String attribute : List.of("data-template-block", "data-standard-tail")) {
                if (attrs.hasNonNull(attribute)) html.append(' ').append(attribute).append("=\"")
                        .append(HtmlUtils.htmlEscape(attrs.path(attribute).asText())).append('"');
            }
        }
        if ("orderedList".equals(type) && attrs.hasNonNull("start")) {
            html.append(" start=\"").append(attrs.path("start").intValue()).append('"');
        }
        html.append('>');
        if ("codeBlock".equals(type)) html.append("<code>");
        appendChildren(node, html, imageSource, textIndex);
        if ("codeBlock".equals(type)) html.append("</code>");
        html.append("</").append(tag).append('>');
    }

    private void appendChildren(JsonNode node, StringBuilder html, Function<Long, String> imageSource, int[] textIndex) {
        for (JsonNode child : node.path("content")) appendHtml(child, html, imageSource, textIndex);
    }

    private void openMark(JsonNode mark, StringBuilder html) {
        JsonNode attrs = mark.path("attrs");
        switch (mark.path("type").asText()) {
            case "bold", "italic", "underline", "strike", "code" -> {
                String tag = switch (mark.path("type").asText()) {
                    case "bold" -> "strong";
                    case "italic" -> "em";
                    case "underline" -> "u";
                    case "strike" -> "s";
                    default -> "code";
                };
                html.append('<').append(tag);
                appendStyle(attrs, html);
                html.append('>');
            }
            case "link" -> html.append("<a href=\"")
                    .append(HtmlUtils.htmlEscape(attrs.path("href").asText())).append("\">");
            case "textStyle" -> {
                html.append("<span style=\"");
                if (attrs.hasNonNull("style")) html.append(HtmlUtils.htmlEscape(attrs.path("style").asText())).append(';');
                if (attrs.hasNonNull("color")) html.append("color:").append(attrs.path("color").asText()).append(';');
                if (attrs.hasNonNull("fontSize")) html.append("font-size:").append(attrs.path("fontSize").asText()).append(';');
                if (attrs.hasNonNull("backgroundColor")) html.append("background-color:").append(attrs.path("backgroundColor").asText()).append(';');
                if (attrs.hasNonNull("lineHeight")) html.append("line-height:").append(attrs.path("lineHeight").asText()).append(';');
                html.append("\">");
            }
            case "highlight" -> {
                html.append("<span");
                if (attrs.hasNonNull("color")) {
                    html.append(" style=\"background-color:").append(attrs.path("color").asText()).append('"');
                }
                html.append('>');
            }
            default -> throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
    }

    private void closeMark(JsonNode mark, StringBuilder html) {
        String tag = switch (mark.path("type").asText()) {
            case "bold" -> "strong";
            case "italic" -> "em";
            case "underline" -> "u";
            case "strike" -> "s";
            case "code" -> "code";
            case "link" -> "a";
            case "textStyle", "highlight" -> "span";
            default -> throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        };
        html.append("</").append(tag).append('>');
    }

    private void node(JsonNode value, String parent, int depth, Budget budget) {
        if (depth > MAX_DEPTH || ++budget.nodes > MAX_NODES) fail();
        keys(value, NODE_KEYS);
        String type = requiredText(value.get("type"));
        if (!allowedChild(parent, type, budget.allowImages)) fail();
        attributes(type, value.get("attrs"));
        if ("image".equals(type)) {
            if (++budget.imageOccurrences > MAX_IMAGE_OCCURRENCES) fail();
            budget.imageIds.add(Long.valueOf(requiredText(attr(value.get("attrs"), "assetId"))));
        }
        JsonNode children = value.get("content");
        if (children != null && !children.isArray()) fail();
        int size = children == null ? 0 : children.size();
        boolean inline = "text".equals(type) || "hardBreak".equals(type);
        if ("text".equals(type)) {
            String text = requiredText(value.get("text"));
            if (text.isEmpty() || (budget.textChars += text.length()) > MAX_TEXT_CHARS) fail();
            budget.hasText |= !text.isBlank();
        } else if (value.has("text")) {
            fail();
        }
        if (inline || "horizontalRule".equals(type) || "image".equals(type)) {
            if (size != 0) fail();
        } else if (!Set.of("paragraph", "heading", "codeBlock", "templateArticle", "templateDiv", "templateSection", "templateImageBlock", "templateImageCaption").contains(type) && size == 0) {
            fail();
        }
        if ("listItem".equals(type) && !"paragraph".equals(children.get(0).path("type").asText())) fail();
        if ("table".equals(type)) {
            if (size > MAX_TABLE_ROWS) fail();
            int columns = children.get(0).path("content").size();
            for (JsonNode row : children) if (row.path("content").size() != columns) fail();
        }
        if ("tableRow".equals(type) && size > MAX_TABLE_COLUMNS) fail();
        JsonNode marks = value.get("marks");
        if (marks != null) {
            if (!marks.isArray() || !inline || "codeBlock".equals(parent) || marks.size() > MARKS.size()) fail();
            var seen = new HashSet<String>();
            for (JsonNode mark : marks) {
                if (++budget.nodes > MAX_NODES) fail();
                keys(mark, MARK_KEYS);
                String name = requiredText(mark.get("type"));
                if (!MARKS.contains(name) || !seen.add(name)) fail();
                attributes(name, mark.get("attrs"));
            }
            if (seen.contains("code") && seen.size() != 1) fail();
        }
        if (children != null) for (JsonNode child : children) node(child, type, depth + 1, budget);
    }

    private boolean allowedChild(String parent, String child, boolean allowImages) {
        return switch (parent) {
            case "root" -> "doc".equals(child);
            case "doc", "blockquote", "tableCell", "tableHeader", "listItem", "templateArticle", "templateDiv", "templateSection", "templateImageBlock" ->
                    BLOCKS.contains(child) || allowImages && "image".equals(child);
            case "paragraph", "heading", "templateImageCaption" -> "text".equals(child) || "hardBreak".equals(child);
            case "codeBlock" -> "text".equals(child);
            case "bulletList", "orderedList" -> "listItem".equals(child);
            case "table" -> "tableRow".equals(child);
            case "tableRow" -> "tableCell".equals(child) || "tableHeader".equals(child);
            default -> false;
        };
    }

    private void attributes(String type, JsonNode attrs) {
        if (attrs != null) {
            if (!attrs.isObject()) fail();
            attrs.fieldNames().forEachRemaining(key -> {
                if (!ATTRS.getOrDefault(type, Set.of()).contains(key)
                        && !((BLOCKS.contains(type) || Set.of("image", "textStyle").contains(type)) && TEMPLATE_ATTRS.contains(key))) fail();
            });
        }
        if (present(attr(attrs, "style"))) validateStyle(requiredText(attr(attrs, "style")));
        for (String name : List.of("quoteBg", "quoteAccent", "headerBg", "color", "backgroundColor")) {
            if (present(attr(attrs, name)) && !colorAllowed(requiredText(attr(attrs, name)))) fail();
        }
        if (present(attr(attrs, "class")) && !requiredText(attr(attrs, "class")).matches("[a-zA-Z0-9 _-]{0,1000}")) fail();
        for (String name : TEMPLATE_ATTRS) {
            if (name.startsWith("data-") && present(attr(attrs, name))) {
                String value = requiredText(attr(attrs, name));
                if (value.length() > ("data-image-prompt".equals(name) ? 8000 : 1000) || value.contains("<") || value.contains(">")) fail();
            }
        }
        switch (type) {
            case "image" -> {
                String id = requiredText(attr(attrs, "assetId"));
                if (!id.matches("[1-9][0-9]{0,18}")) fail();
                try {
                    Long.parseLong(id);
                } catch (NumberFormatException exception) {
                    fail();
                }
                if (requiredText(attr(attrs, "alt")).length() > 1000) fail();
            }
            case "paragraph", "heading" -> {
                optionalChoice(attrs, "textAlign", ALIGNMENTS);
                if ("heading".equals(type)) integer(attrs, "level", 1, 6, true);
            }
            case "orderedList" -> {
                integer(attrs, "start", 1, 1_000_000, false);
                onlyNull(attrs, "type");
            }
            case "codeBlock" -> {
                JsonNode language = attr(attrs, "language");
                if (present(language) && !requiredText(language).matches("[a-zA-Z0-9_+.#-]{1,64}")) fail();
            }
            case "tableCell", "tableHeader" -> {
                integer(attrs, "colspan", 1, 1, false);
                integer(attrs, "rowspan", 1, 1, false);
                onlyNull(attrs, "colwidth");
                optionalChoice(attrs, "align", ALIGNMENTS);
            }
            case "textStyle", "highlight" -> {
                if (present(attr(attrs, "fontSize")) && !requiredText(attr(attrs, "fontSize")).matches("(?:(?:[8-9]|[1-8][0-9]|9[0-6])px)?")) fail();
                if (present(attr(attrs, "lineHeight")) && !requiredText(attr(attrs, "lineHeight")).matches("(?:[1-3](?:\\.[0-9]{1,2})?|[1-9][0-9]?px)?")) fail();
            }
            case "link" -> {
                String href = requiredText(attr(attrs, "href"));
                if (href.length() > MAX_LINK_CHARS || href.chars().anyMatch(c -> c <= 32 || c == 127 || c == '\\')) fail();
                try {
                    URI uri = URI.create(href);
                    if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                            || uri.getRawUserInfo() != null) fail();
                } catch (IllegalArgumentException exception) {
                    fail();
                }
                optionalChoice(attrs, "target", Set.of("_blank"));
                optionalChoice(attrs, "rel", Set.of("noopener noreferrer nofollow"));
                onlyNull(attrs, "class");
                JsonNode title = attr(attrs, "title");
                if (present(title) && requiredText(title).length() > 1000) fail();
            }
            default -> { }
        }
    }

    private boolean colorAllowed(String value) {
        return value.matches("(?i)(?:#[a-f0-9]{3,8}|rgba?\\([0-9.,% ]+\\)|transparent)?");
    }

    private void validateStyle(String style) {
        if (style.length() > 6000 || style.matches("(?s).*[\\\\<>@{}].*") || style.contains("/*")) fail();
        for (String declaration : style.split(";")) {
            if (declaration.isBlank()) continue;
            int colon = declaration.indexOf(':');
            if (colon <= 0) fail();
            String property = declaration.substring(0, colon).trim();
            String value = declaration.substring(colon + 1).trim();
            if (!STYLE_PROPERTY.matcher(property).matches() || !value.matches("[a-zA-Z0-9#.,%()'\" /+_-]+")) fail();
            var functions = STYLE_FUNCTION.matcher(value);
            while (functions.find()) {
                if (!Set.of("rgb", "rgba", "hsl", "hsla", "linear-gradient", "repeating-linear-gradient")
                        .contains(functions.group(1).toLowerCase(java.util.Locale.ROOT))) fail();
            }
        }
    }

    private void appendStyle(JsonNode attrs, StringBuilder html) {
        StringBuilder style = new StringBuilder(attrs.path("style").asText(""));
        String align = attrs.path("textAlign").asText(attrs.path("align").asText());
        if (!align.isEmpty()) style.append(";text-align:").append(align);
        if (attrs.hasNonNull("quoteBg")) style.append(";background-color:").append(attrs.path("quoteBg").asText());
        if (attrs.hasNonNull("quoteAccent")) style.append(";border-left-color:").append(attrs.path("quoteAccent").asText());
        if (attrs.hasNonNull("headerBg")) style.append(";background-color:").append(attrs.path("headerBg").asText());
        if (!style.isEmpty()) html.append(" style=\"").append(HtmlUtils.htmlEscape(style.toString())).append('"');
    }

    private void keys(JsonNode value, Set<String> allowed) {
        if (value == null || !value.isObject()) fail();
        value.fieldNames().forEachRemaining(key -> { if (!allowed.contains(key)) fail(); });
    }

    private String requiredText(JsonNode value) {
        if (value == null || !value.isTextual()) fail();
        String text = value.textValue();
        if (text.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) fail();
        return text;
    }

    private JsonNode attr(JsonNode attrs, String name) {
        return attrs == null ? null : attrs.get(name);
    }

    private boolean present(JsonNode value) {
        return value != null && !value.isNull();
    }

    private void onlyNull(JsonNode attrs, String name) {
        if (present(attr(attrs, name))) fail();
    }

    private void optionalChoice(JsonNode attrs, String name, Set<String> options) {
        JsonNode value = attr(attrs, name);
        if (present(value) && !options.contains(requiredText(value))) fail();
    }

    private void integer(JsonNode attrs, String name, int min, int max, boolean required) {
        JsonNode value = attr(attrs, name);
        if (!present(value) && !required) return;
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()
                || value.intValue() < min || value.intValue() > max) fail();
    }

    private void fail() {
        throw new BusinessException(Code.CONTENT_REVISION_INVALID, "正文结构或格式超出当前支持范围，请保留原稿后调整");
    }

    private static final class Budget {
        private final boolean allowImages;
        private final Set<Long> imageIds = new LinkedHashSet<>();
        private int imageOccurrences;
        private int nodes;
        private int textChars;
        private boolean hasText;

        private Budget(boolean allowImages) {
            this.allowImages = allowImages;
        }
    }

    public record Inspection(boolean hasBody, List<Long> imageIds) { }
}
