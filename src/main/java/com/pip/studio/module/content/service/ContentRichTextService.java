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
            "orderedList", "codeBlock", "horizontalRule", "table");
    /** 可见文本提取时在这些块之后分隔，避免把段落连成一个词。 */
    private static final Set<String> TEXT_LINE_BLOCKS = Set.of("paragraph", "heading", "blockquote", "listItem",
            "codeBlock", "tableRow");
    /** 节点对象及标记对象允许的结构键，未知键一律拒绝。 */
    private static final Set<String> NODE_KEYS = Set.of("type", "attrs", "content", "marks", "text");
    private static final Set<String> MARK_KEYS = Set.of("type", "attrs");
    /** 每类节点/标记属性白名单，不允许 style、src、HTML、平台字段或任意扩展属性。 */
    private static final Map<String, Set<String>> ATTRS = Map.ofEntries(
            Map.entry("paragraph", Set.of("textAlign")),
            Map.entry("heading", Set.of("level", "textAlign")),
            Map.entry("orderedList", Set.of("start", "type")),
            Map.entry("codeBlock", Set.of("language")),
            Map.entry("tableCell", Set.of("colspan", "rowspan", "colwidth", "align")),
            Map.entry("tableHeader", Set.of("colspan", "rowspan", "colwidth", "align")),
            Map.entry("textStyle", Set.of("color", "fontSize")),
            Map.entry("highlight", Set.of("color")),
            Map.entry("image", Set.of("assetId", "alt")),
            Map.entry("link", Set.of("href", "target", "rel", "class", "title")));
    /** 标记必须与前端正式正文 Schema 同步；不支持原始 HTML 标记。 */
    private static final Set<String> MARKS = Set.of("bold", "italic", "underline", "strike", "code",
            "textStyle", "highlight", "link");
    /** 对齐值和字号与工作区工具一致，空属性表示默认。 */
    private static final Set<String> ALIGNMENTS = Set.of("left", "center", "right", "justify");
    private static final Set<String> FONT_SIZES = Set.of("12px", "14px", "16px", "18px", "20px",
            "22px", "24px", "28px", "32px");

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

    private String renderHtml(JsonNode root, boolean allowImages, Function<Long, String> imageSource) {
        inspect(root, allowImages);
        StringBuilder html = new StringBuilder();
        appendHtml(root, html, imageSource);
        return html.toString();
    }

    private void appendHtml(JsonNode node, StringBuilder html, Function<Long, String> imageSource) {
        String type = node.path("type").asText();
        JsonNode attrs = node.path("attrs");
        if ("doc".equals(type)) {
            appendChildren(node, html, imageSource);
            return;
        }
        if ("text".equals(type)) {
            JsonNode marks = node.path("marks");
            for (JsonNode mark : marks) openMark(mark, html);
            html.append(HtmlUtils.htmlEscape(node.path("text").asText()));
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
            html.append("<hr>");
            return;
        }
        if ("image".equals(type)) {
            String source = imageSource.apply(Long.valueOf(attrs.path("assetId").asText()));
            if (source == null || source.isBlank()) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            html.append("<img src=\"").append(HtmlUtils.htmlEscape(source)).append("\" alt=\"")
                    .append(HtmlUtils.htmlEscape(attrs.path("alt").asText())).append("\">");
            return;
        }
        String tag = switch (type) {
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
        String align = attrs.path("textAlign").asText(attrs.path("align").asText());
        if (!align.isEmpty()) html.append(" style=\"text-align:").append(align).append('"');
        if ("orderedList".equals(type) && attrs.hasNonNull("start")) {
            html.append(" start=\"").append(attrs.path("start").intValue()).append('"');
        }
        html.append('>');
        if ("codeBlock".equals(type)) html.append("<code>");
        appendChildren(node, html, imageSource);
        if ("codeBlock".equals(type)) html.append("</code>");
        html.append("</").append(tag).append('>');
    }

    private void appendChildren(JsonNode node, StringBuilder html, Function<Long, String> imageSource) {
        for (JsonNode child : node.path("content")) appendHtml(child, html, imageSource);
    }

    private void openMark(JsonNode mark, StringBuilder html) {
        JsonNode attrs = mark.path("attrs");
        switch (mark.path("type").asText()) {
            case "bold" -> html.append("<strong>");
            case "italic" -> html.append("<em>");
            case "underline" -> html.append("<u>");
            case "strike" -> html.append("<s>");
            case "code" -> html.append("<code>");
            case "link" -> html.append("<a href=\"")
                    .append(HtmlUtils.htmlEscape(attrs.path("href").asText())).append("\">");
            case "textStyle" -> {
                html.append("<span style=\"");
                if (attrs.hasNonNull("color")) html.append("color:").append(attrs.path("color").asText()).append(';');
                if (attrs.hasNonNull("fontSize")) html.append("font-size:").append(attrs.path("fontSize").asText()).append(';');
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
        } else if (!Set.of("paragraph", "heading", "codeBlock").contains(type) && size == 0) {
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
            case "doc", "blockquote", "tableCell", "tableHeader", "listItem" ->
                    BLOCKS.contains(child) || allowImages && "image".equals(child);
            case "paragraph", "heading" -> "text".equals(child) || "hardBreak".equals(child);
            case "codeBlock" -> "text".equals(child);
            case "bulletList", "orderedList" -> "listItem".equals(child);
            case "table" -> "tableRow".equals(child);
            case "tableRow" -> "tableCell".equals(child) || "tableHeader".equals(child);
            default -> false;
        };
    }

    private void attributes(String type, JsonNode attrs) {
        if (attrs != null) keys(attrs, ATTRS.getOrDefault(type, Set.of()));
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
                JsonNode color = attr(attrs, "color");
                if (present(color) && !requiredText(color).matches("#[0-9a-fA-F]{6}")) fail();
                if ("textStyle".equals(type)) optionalChoice(attrs, "fontSize", FONT_SIZES);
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
