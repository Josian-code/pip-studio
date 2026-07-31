package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.web.util.HtmlUtils;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 热点渠道文本清洗策略，统一处理 HTML、实体和空白。
 */
public final class HotspotTextSanitizer {

    /**
     * Feed 文本中的不可见控制字符和格式字符清理规则，避免零宽字符等噪声进入热点标题。
     */
    private static final Pattern INVISIBLE_TEXT_CONTROL_PATTERN = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\r\\n\\t]]+");
    /**
     * Feed 标题中的双尖括号文本；部分中文标题把它作为书名号或强调符号使用。
     */
    private static final Pattern DOUBLE_ANGLE_TEXT_PATTERN = Pattern.compile("<<([^<>\\r\\n]{1,500})>>");
    private static final Pattern HTML_ELEMENT_PATTERN = Pattern.compile("</?[a-z][^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern MEDIA_PLACEHOLDER_PATTERN = Pattern.compile(
            "(?i)^[\\[【(（]?\\s*\\d*\\s*(?:张|个)?\\s*(?:图片|视频|音频|images?|videos?|audio)\\s*[\\]】)）]?$"
    );
    private static final Set<String> NON_CONTENT_TEXT = Set.of(
            "rt", "n/a", "na", "none", "null", "unknown", "暂无", "无", "未记录"
    );
    private static final String SEMANTIC_ARTICLE_SELECTOR = String.join(",",
            "article.markdown-body", ".markdown-body", "[itemprop=articleBody]", ".article-body",
            ".article-content", ".post-content", ".entry-content", ".story-body", "article"
    );
    private static final String PAGE_CHROME_SELECTOR = String.join(",",
            "script", "style", "nav", "footer", "header", "aside", "form", "button", "noscript", "iframe",
            "[role=navigation]", "[class*=comment]", "[class*=related]", "[class*=recommend]",
            "[class*=sidebar]", "[class*=breadcrumb]", "[class*=advertisement]"
    );
    private static final String DOUBLE_ANGLE_OPEN_PLACEHOLDER = "\uE000";
    private static final String DOUBLE_ANGLE_CLOSE_PLACEHOLDER = "\uE001";
    // 订阅正文 HTML 使用 OWASP 白名单策略，避免依赖来源 HTML 的脚本、事件和危险协议。
    private static final PolicyFactory CONTENT_HTML_POLICY = new HtmlPolicyBuilder()
            .allowElements(
                    "a", "abbr", "acronym", "address", "article", "aside", "audio", "b", "bdi", "bdo", "blockquote", "br",
                    "caption", "cite", "code", "col", "colgroup", "dd", "del", "dfn", "div", "dl",
                    "dt", "em", "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr",
                    "i", "img", "ins", "kbd", "li", "main", "mark", "nav", "ol", "p", "picture", "pre", "q", "rp", "rt", "ruby",
                    "s", "samp", "section", "small", "source", "span", "strike", "strong", "sub", "summary", "sup", "table", "tbody",
                    "td", "tfoot", "th", "thead", "time", "track", "tr", "tt", "u", "ul", "var", "video"
            )
            .allowAttributes("aria-label", "class", "dir", "lang", "title").globally()
            .allowAttributes("href", "title").onElements("a")
            .allowAttributes("src", "alt", "width", "height", "loading", "decoding", "referrerpolicy").onElements("img")
            .allowAttributes("src", "controls", "loop", "muted", "playsinline", "preload").onElements("audio")
            .allowAttributes("src", "poster", "controls", "height", "loop", "muted", "playsinline", "preload", "width").onElements("video")
            .allowAttributes("src", "type", "media").onElements("source")
            .allowAttributes("src", "kind", "label", "srclang", "default").onElements("track")
            .allowAttributes("datetime").onElements("time")
            .allowAttributes("colspan", "rowspan").onElements("td", "th")
            .allowUrlProtocols("http", "https", "mailto")
            .requireRelNofollowOnLinks()
            .toFactory();

    private HotspotTextSanitizer() {
    }

    /**
     * 对普通文本做实体解码和空白归一。
     *
     * @param value 来源文本
     * @return 清洗后的普通文本
     */
    public static String cleanText(String value) {
        String text = htmlUnescape(value)
                .replace('\u00A0', ' ')
                .replace('\u3000', ' ');
        String visible = INVISIBLE_TEXT_CONTROL_PATTERN.matcher(text).replaceAll("");
        return visible.replaceAll("\\s+", " ").strip();
    }

    /**
     * 对 HTML 片段做去标签、实体解码和空白归一。
     *
     * @param value HTML 片段
     * @return 清洗后的普通文本
     */
    public static String cleanHtmlText(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        return cleanText(Jsoup.parse(text).text());
    }

    /**
     * 清洗 Feed 标题，并保留作为普通文本使用的双尖括号内容。
     *
     * @param value Feed 标题
     * @return 清洗后的标题
     */
    public static String cleanFeedTitle(String value) {
        String source = JsonPayloads.valueOrEmpty(value);
        Matcher matcher = DOUBLE_ANGLE_TEXT_PATTERN.matcher(source);
        StringBuffer protectedTitle = new StringBuffer(source.length());
        while (matcher.find()) {
            matcher.appendReplacement(
                    protectedTitle,
                    Matcher.quoteReplacement(
                            DOUBLE_ANGLE_OPEN_PLACEHOLDER
                                    + matcher.group(1)
                                    + DOUBLE_ANGLE_CLOSE_PLACEHOLDER
                    )
            );
        }
        matcher.appendTail(protectedTitle);
        return cleanHtmlText(protectedTitle.toString())
                .replace(DOUBLE_ANGLE_OPEN_PLACEHOLDER, "<<")
                .replace(DOUBLE_ANGLE_CLOSE_PLACEHOLDER, ">>");
    }

    /**
     * 对 HTML 摘要做清洗和长度控制，避免完整正文进入热点列表。
     *
     * @param value     HTML 或普通文本
     * @param maxLength 最大字符数；小于等于 0 时不截断
     * @return 清洗后的摘要
     */
    public static String summary(String value, int maxLength) {
        String text = cleanHtmlText(value);
        if (maxLength <= 0 || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength).strip();
    }

    /**
     * 判断正文或摘要是否包含用户可阅读的信息，而不是标题副本、热度数字或媒体占位文字。
     */
    public static boolean hasMeaningfulText(String value, String title) {
        String text = cleanHtmlText(value);
        if (text.isBlank()
                || text.equalsIgnoreCase(cleanHtmlText(title))
                || NON_CONTENT_TEXT.contains(text.toLowerCase())
                || HotspotMetricTextParser.isStrictNumberMetricText(text)) {
            return false;
        }
        return !MEDIA_PLACEHOLDER_PATTERN.matcher(text).matches();
    }

    /**
     * 只做 HTML 实体解码，不移除标签。
     *
     * @param value 来源文本
     * @return 实体解码后的文本
     */
    public static String htmlUnescape(String value) {
        return HtmlUtils.htmlUnescape(JsonPayloads.valueOrEmpty(value));
    }

    /**
     * 清洗 RSS、社交帖子和导入内容正文，并给出稳定正文格式。
     *
     * @param value          原始正文
     * @param declaredFormat 来源显式声明的格式
     * @param baseUri        相对链接归一化基准地址
     * @return 清洗后的正文；无有效正文时返回 none
     */
    public static SanitizedContent sanitizeContent(String value, String declaredFormat, String baseUri) {
        String source = unwrapCdata(JsonPayloads.valueOrEmpty(value));
        if (source.isBlank()) {
            return SanitizedContent.empty();
        }
        String format = normalizeContentFormat(declaredFormat, source);
        String body = "html".equals(format)
                ? cleanHtmlContent(source, baseUri)
                : cleanStructuredTextContent(source, "text".equals(format));
        if (body.isBlank()) {
            return SanitizedContent.empty();
        }
        return new SanitizedContent(format, body);
    }

    private static String normalizeContentFormat(String declaredFormat, String source) {
        String format = JsonPayloads.valueOrEmpty(declaredFormat).strip().toLowerCase();
        if ("html".equals(format) || "markdown".equals(format)) {
            return format;
        }
        return HTML_ELEMENT_PATTERN.matcher(JsonPayloads.valueOrEmpty(source)).find() ? "html" : "text";
    }

    private static String unwrapCdata(String value) {
        String source = JsonPayloads.valueOrEmpty(value).strip();
        return source.startsWith("<![CDATA[") && source.endsWith("]]>")
                ? source.substring(9, source.length() - 3).strip()
                : JsonPayloads.valueOrEmpty(value);
    }

    private static String cleanHtmlContent(String value, String baseUri) {
        Document fragment = Jsoup.parseBodyFragment(
                JsonPayloads.valueOrEmpty(value),
                JsonPayloads.valueOrEmpty(baseUri)
        );
        Element semanticArticle = fragment.selectFirst(SEMANTIC_ARTICLE_SELECTOR);
        if (semanticArticle != null && !semanticArticle.text().isBlank()) {
            fragment = Jsoup.parseBodyFragment(semanticArticle.html(), JsonPayloads.valueOrEmpty(baseUri));
        }
        fragment.select(PAGE_CHROME_SELECTOR).remove();
        for (Element link : fragment.select("a[href]")) {
            String absolute = link.absUrl("href");
            if (!absolute.isBlank()) {
                link.attr("href", absolute);
            }
        }
        for (Element media : fragment.select("img[src], video[src], audio[src], source[src], track[src]")) {
            String absolute = media.absUrl("src");
            if (!absolute.isBlank()) {
                media.attr("src", absolute);
            }
        }
        for (Element video : fragment.select("video[poster]")) {
            String absolute = video.absUrl("poster");
            if (!absolute.isBlank()) {
                video.attr("poster", absolute);
            }
        }
        return CONTENT_HTML_POLICY.sanitize(fragment.body().html()).strip();
    }

    private static String cleanStructuredTextContent(String value, boolean decodeEntities) {
        String normalized = (decodeEntities ? htmlUnescape(value) : JsonPayloads.valueOrEmpty(value))
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace('\u00A0', ' ')
                .replace('\u3000', ' ');
        return INVISIBLE_TEXT_CONTROL_PATTERN.matcher(normalized).replaceAll("");
    }

    /**
     * 清洗后的正文载荷。
     *
     * @param format 正文格式
     * @param body   正文内容
     */
    public record SanitizedContent(String format, String body) {

        private static SanitizedContent empty() {
            return new SanitizedContent("none", "");
        }
    }
}
