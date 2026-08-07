package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.web.util.HtmlUtils;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
    private static final Pattern URL_ONLY_PATTERN = Pattern.compile("(?i)^https?://\\S+$");
    private static final Pattern COMPARISON_NOISE_PATTERN = Pattern.compile("[\\p{P}\\p{S}\\s]+");
    private static final Set<String> TRAILING_CONTENT_ACTION_KEYS = Set.of(
            "查看更多", "查看全文", "查看原文", "查看详情", "阅读更多", "阅读全文", "展开全文", "继续阅读",
            "更多内容", "更多详情", "readmore", "viewmore", "showmore", "continuereading", "learnmore"
    );
    private static final Pattern ERROR_OR_LOADING_SHELL_PATTERN = Pattern.compile(
            "(?i)(?:uh oh[!.]?\\s*there was an error while loading|there was an error while loading|"
                    + "please reload (?:this )?page|application error|internal server error|service unavailable|"
                    + "access denied|just a moment|checking your browser|enable javascript|javascript is disabled|"
                    + "页面(?:加载)?失败|页面不存在|访问(?:异常|受限|被拒绝)|内容加载失败|系统繁忙|请求失败|"
                    + "环境异常|完成验证后即可继续访问|请.{0,12}完成(?:安全|访问)?验证|"
                    + "页面无法正常显示.{0,80}(?:更新|升级).{0,30}浏览器|"
                    + "请.{0,20}(?:使用|用).{0,30}(?:app|客户端).{0,40}(?:扫码|扫描二维码)|"
                    + "请点击下方按钮.{0,40}(?:继续浏览|登录)|"
                    + "无法找到内容|找不到内容|内容(?:已)?删除|内容正在审核|正在审核.{0,20}(?:稍候|稍后)|"
                    + "powered by\\s+[a-z0-9._-]+)"
    );
    private static final List<String> PLAYER_SHELL_MARKERS = List.of(
            "弹幕列表", "分段列表", "当前正在播放", "播放列表", "自动播放", "倍速播放",
            "清晰度", "网页全屏", "退出全屏", "选集", "共p"
    );
    private static final List<String> PAGE_SHELL_MARKERS = List.of(
            "登录", "注册", "下载客户端", "关于我们", "联系我们", "隐私政策", "用户协议", "版权声明",
            "网站地图", "返回首页", "icp备", "互联网新闻信息服务许可证", "网络文化经营许可证",
            "违法和不良信息举报", "copyright", "privacy policy", "terms of service", "all rights reserved"
    );
    private static final Set<String> NON_CONTENT_TEXT = Set.of(
            "rt", "n/a", "na", "none", "null", "unknown", "暂无", "无", "未记录",
            "loading", "loading...", "加载中", "正在加载", "暂无正文", "无法获取原文"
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
        String text = stripTrailingContentActionText(cleanHtmlText(value));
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
        if (!hasMeaningfulPayloadText(text)
                || text.equalsIgnoreCase(cleanHtmlText(title))) {
            return false;
        }
        return true;
    }

    /**
     * 判断正文是否独立于标题、摘要和作者元数据，避免把页面卡片字段或纯链接冒充正文。
     *
     * @param value                  待判断正文
     * @param title                  标题
     * @param summary                摘要或副标题
     * @param author                 作者或账号名
     * @param allowSummaryEquivalent 已由可信正文抽取器确认时，是否允许短快讯正文与摘要一致
     * @return 是否为可阅读正文
     */
    public static boolean hasMeaningfulBody(
            String value,
            String title,
            String summary,
            String author,
            boolean allowSummaryEquivalent
    ) {
        return hasMeaningfulBody(value, title, summary, author, allowSummaryEquivalent, false);
    }

    /**
     * 判断正文是否独立于卡片元数据。只有渠道配置明确声明时，才允许完整短讯正文与标题相同。
     */
    public static boolean hasMeaningfulBody(
            String value,
            String title,
            String summary,
            String author,
            boolean allowSummaryEquivalent,
            boolean allowTitleEquivalent
    ) {
        String text = cleanHtmlText(value);
        if (!hasMeaningfulPayloadText(text)
                || URL_ONLY_PATTERN.matcher(text).matches()
                || looksLikeNonContentShell(text)) {
            return false;
        }
        String bodyKey = comparisonKey(text);
        String titleKey = comparisonKey(title);
        String summaryKey = comparisonKey(summary);
        String authorKey = comparisonKey(author);
        boolean titleEquivalent = sameNonBlank(bodyKey, titleKey);
        if (!allowTitleEquivalent && titleEquivalent || sameNonBlank(bodyKey, authorKey)) {
            return false;
        }
        if (!allowSummaryEquivalent && sameNonBlank(bodyKey, summaryKey)) {
            return false;
        }
        if (!titleEquivalent && matchesMetadataComposition(bodyKey, titleKey, summaryKey, authorKey)) {
            return false;
        }
        return true;
    }

    /**
     * 判断文本是否是错误页、加载占位或仅由登录、版权和站点导航组成的页面壳。
     */
    public static boolean looksLikeNonContentShell(String value) {
        String text = cleanHtmlText(value);
        if (text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (NON_CONTENT_TEXT.contains(lower)) {
            return true;
        }
        if (text.length() <= 1200 && ERROR_OR_LOADING_SHELL_PATTERN.matcher(text).find()) {
            return true;
        }
        if (text.length() > 1600) {
            return false;
        }
        int playerMarkers = PLAYER_SHELL_MARKERS.stream()
                .mapToInt(marker -> lower.contains(marker) ? 1 : 0)
                .sum();
        if (playerMarkers >= 3 && text.length() <= 1200) {
            return true;
        }
        int shellMarkers = PAGE_SHELL_MARKERS.stream()
                .mapToInt(marker -> lower.contains(marker) ? 1 : 0)
                .sum();
        return shellMarkers >= 4 || shellMarkers >= 3 && text.length() <= 600;
    }

    /**
     * 清洗用于热点原文阅读的正文，并去掉顶部已经展示过的标题、摘要、作者和重复封面。
     */
    public static SanitizedContent sanitizeOriginalBody(
            String value,
            String declaredFormat,
            String baseUri,
            String title,
            String summary,
            String author,
            String coverUrl
    ) {
        return sanitizeBody(
                sanitizeContent(value, declaredFormat, baseUri),
                baseUri,
                title,
                summary,
                author,
                coverUrl
        );
    }

    /**
     * 清洗已经完成正文抽取并保存的内容。读取阶段不能再次选择正文容器，否则 README 等多段正文可能被误选成单个媒体块。
     */
    public static SanitizedContent sanitizeStoredOriginalBody(
            String value,
            String declaredFormat,
            String baseUri,
            String title,
            String summary,
            String author,
            String coverUrl
    ) {
        SanitizedContent sanitized = sanitizeContent(value, declaredFormat, baseUri, false);
        if (sanitized.body().isBlank()
                || HotspotArticleBodySelector.looksLikeCollection(
                Jsoup.parseBodyFragment(sanitized.body(), JsonPayloads.valueOrEmpty(baseUri)))) {
            return SanitizedContent.empty();
        }
        return sanitizeBody(
                sanitized,
                baseUri,
                title,
                summary,
                author,
                coverUrl
        );
    }

    private static SanitizedContent sanitizeBody(
            SanitizedContent sanitized,
            String baseUri,
            String title,
            String summary,
            String author,
            String coverUrl
    ) {
        if (sanitized.body().isBlank()) {
            return SanitizedContent.empty();
        }
        if (!"html".equals(sanitized.format())) {
            String body = stripTrailingContentActionText(
                    stripLeadingMetadataLines(sanitized.body(), title, summary, author)
            );
            return body.isBlank() ? SanitizedContent.empty() : new SanitizedContent(sanitized.format(), body);
        }
        Document fragment = Jsoup.parseBodyFragment(sanitized.body(), JsonPayloads.valueOrEmpty(baseUri));
        unwrapSingleBodyContainer(fragment);
        removeDuplicateCover(fragment, coverUrl);
        removeTrailingContentActions(fragment.body());
        stripLeadingMetadataNodes(fragment, title, summary, author);
        removeEmptyContentElements(fragment);
        String body = fragment.body().html().strip();
        return body.isBlank() ? SanitizedContent.empty() : new SanitizedContent("html", body);
    }

    /**
     * 清洗 JSON、HTML 和 adapter 显式提供的正文值。只有清洗后仍独立于标题、作者和页面壳的内容才可入库。
     */
    public static SanitizedContent sanitizeConfiguredBody(
            String value,
            String declaredFormat,
            String baseUri,
            String title,
            String summary,
            String author,
            String coverUrl
    ) {
        return sanitizeConfiguredBody(
                value,
                declaredFormat,
                baseUri,
                title,
                summary,
                author,
                coverUrl,
                false
        );
    }

    /**
     * 清洗显式配置正文；标题等价仅适用于上游没有独立标题字段的完整短讯。
     */
    public static SanitizedContent sanitizeConfiguredBody(
            String value,
            String declaredFormat,
            String baseUri,
            String title,
            String summary,
            String author,
            String coverUrl,
            boolean allowTitleEquivalent
    ) {
        boolean exactTitleBody = allowTitleEquivalent
                && sameNonBlank(comparisonKey(value), comparisonKey(title));
        SanitizedContent sanitized = exactTitleBody
                ? sanitizeContent(value, declaredFormat, baseUri)
                : sanitizeOriginalBody(
                        value,
                        declaredFormat,
                        baseUri,
                        title,
                        summary,
                        author,
                        coverUrl
                );
        return hasMeaningfulBody(
                sanitized.body(),
                title,
                summary,
                author,
                true,
                allowTitleEquivalent
        )
                ? sanitized
                : SanitizedContent.empty();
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
        return sanitizeContent(value, declaredFormat, baseUri, true);
    }

    /**
     * 清洗 Feed 已提供的正文片段。Feed 内容不是完整网页，不再执行网页正文选择。
     *
     * @param value          Feed 正文片段
     * @param declaredFormat 来源显式声明的格式
     * @param baseUri        相对链接归一化基准地址
     * @return 清洗后的正文；无有效正文时返回 none
     */
    public static SanitizedContent sanitizeFeedContent(String value, String declaredFormat, String baseUri) {
        return sanitizeContent(value, declaredFormat, baseUri, false);
    }

    private static SanitizedContent sanitizeContent(
            String value,
            String declaredFormat,
            String baseUri,
            boolean selectArticleBody
    ) {
        String source = unwrapCdata(JsonPayloads.valueOrEmpty(value));
        if (source.isBlank()) {
            return SanitizedContent.empty();
        }
        String format = normalizeContentFormat(declaredFormat, source);
        String body = "html".equals(format)
                ? cleanHtmlContent(source, baseUri, selectArticleBody)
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

    private static String cleanHtmlContent(String value, String baseUri, boolean selectArticleBody) {
        Document fragment = Jsoup.parseBodyFragment(
                JsonPayloads.valueOrEmpty(value),
                JsonPayloads.valueOrEmpty(baseUri)
        );
        if (selectArticleBody) {
            HotspotArticleBodySelector.Selection selection = HotspotArticleBodySelector.select(fragment);
            if (selection.rejectedAsCollection()) {
                return "";
            }
            if (selection.found()) {
                fragment = Jsoup.parseBodyFragment(selection.html(), JsonPayloads.valueOrEmpty(baseUri));
            }
        }
        HotspotArticleBodySelector.removePageChrome(fragment);
        for (Element image : fragment.select("img")) {
            String source = firstNotBlank(
                    image.attr("data-original"),
                    image.attr("data-src"),
                    image.attr("data-lazy-src"),
                    image.attr("data-url"),
                    image.attr("src")
            );
            if (!source.isBlank()) {
                image.attr("src", source);
            }
        }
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

    private static void unwrapSingleBodyContainer(Document fragment) {
        if (fragment == null
                || fragment.body() == null
                || fragment.body().childNodeSize() != 1
                || fragment.body().children().size() != 1) {
            return;
        }
        Element container = fragment.body().child(0);
        if (container != null && container.is(
                "article,main,[role=article],[itemprop=articleBody],.markdown-body,.article-body,.article-content,.post-content,.entry-content"
        )) {
            fragment.body().html(container.html());
        }
    }

    private static String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (!JsonPayloads.valueOrEmpty(value).isBlank()) {
                    return JsonPayloads.valueOrEmpty(value).strip();
                }
            }
        }
        return "";
    }

    private static String comparisonKey(String value) {
        return COMPARISON_NOISE_PATTERN.matcher(cleanHtmlText(value).toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private static boolean hasMeaningfulPayloadText(String text) {
        return !text.isBlank()
                && !NON_CONTENT_TEXT.contains(text.toLowerCase(Locale.ROOT))
                && !HotspotMetricTextParser.isStrictNumberMetricText(text)
                && !MEDIA_PLACEHOLDER_PATTERN.matcher(text).matches();
    }

    private static boolean sameNonBlank(String left, String right) {
        return !left.isBlank() && !right.isBlank() && left.equals(right);
    }

    private static boolean matchesMetadataComposition(
            String body,
            String title,
            String summary,
            String author
    ) {
        if (body.isBlank()) {
            return false;
        }
        List<String> values = Arrays.stream(new String[]{title, summary, author})
                .map(HotspotTextSanitizer::comparisonKey)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
        if (values.size() < 2) {
            return false;
        }
        for (int left = 0; left < values.size(); left++) {
            for (int right = 0; right < values.size(); right++) {
                if (left != right && body.equals(values.get(left) + values.get(right))) {
                    return true;
                }
            }
        }
        return values.size() == 3 && (body.equals(values.get(0) + values.get(1) + values.get(2))
                || body.equals(values.get(0) + values.get(2) + values.get(1)));
    }

    private static String stripLeadingMetadataLines(
            String body,
            String title,
            String summary,
            String author
    ) {
        String content = stripLeadingTitlePrefix(body, title);
        String titleKey = comparisonKey(title);
        Set<String> hardMetadata = metadataKeys(author);
        Set<String> summaryMetadata = metadataKeys(summary);
        List<String> lines = content.lines().toList();
        int start = 0;
        while (start < lines.size()) {
            String line = lines.get(start).strip();
            String key = comparisonKey(line);
            boolean trailingContent = lines.subList(start + 1, lines.size()).stream()
                    .anyMatch(value -> !cleanText(value).isBlank());
            if (line.isBlank()
                    || matchesLeadingTitle(key, titleKey)
                    || hardMetadata.contains(key)
                    || summaryMetadata.contains(key) && trailingContent) {
                start++;
                continue;
            }
            break;
        }
        return String.join("\n", lines.subList(start, lines.size())).strip();
    }

    private static String stripLeadingTitlePrefix(String value, String title) {
        String body = JsonPayloads.valueOrEmpty(value);
        String titleKey = comparisonKey(title);
        if (body.isBlank() || titleKey.length() < 8) {
            return body;
        }
        int maxPrefixLength = Math.min(body.length(), Math.max(96, title.length() * 2 + 24));
        int matchEnd = -1;
        for (int end = 1; end <= maxPrefixLength; end++) {
            String prefixKey = comparisonKey(body.substring(0, end));
            if (prefixKey.equals(titleKey)) {
                matchEnd = end;
                continue;
            }
            if (matchEnd >= 0 && prefixKey.length() > titleKey.length()) {
                break;
            }
        }
        if (matchEnd < 0) {
            return body;
        }
        int bodyStart = matchEnd;
        while (bodyStart < body.length() && isTitleDelimiter(body.charAt(bodyStart))) {
            bodyStart++;
        }
        return body.substring(bodyStart).stripLeading();
    }

    private static boolean isTitleDelimiter(char value) {
        if (Character.isWhitespace(value)) {
            return true;
        }
        int type = Character.getType(value);
        return type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION
                || type == Character.MATH_SYMBOL
                || type == Character.OTHER_SYMBOL;
    }

    private static void stripLeadingMetadataNodes(
            Document fragment,
            String title,
            String summary,
            String author
    ) {
        String titleKey = comparisonKey(title);
        Set<String> hardMetadata = metadataKeys(author);
        Set<String> summaryMetadata = metadataKeys(summary);
        while (fragment.body().childNodeSize() > 0) {
            Node first = fragment.body().childNode(0);
            if (first instanceof TextNode textNode) {
                String key = comparisonKey(textNode.getWholeText());
                if (key.isBlank()
                        || matchesLeadingTitle(key, titleKey)
                        || hardMetadata.contains(key)
                        || summaryMetadata.contains(key) && hasTrailingContent(fragment.body())) {
                    first.remove();
                    continue;
                }
                break;
            }
            if (!(first instanceof Element element)) {
                first.remove();
                continue;
            }
            String key = comparisonKey(element.text());
            boolean separator = element.is("br,hr");
            boolean emptyWithoutMedia = key.isBlank()
                    && element.select("img,video,audio,picture,source").isEmpty();
            boolean removableMetadata = isLeadingTitleElement(element)
                    || matchesLeadingTitle(key, titleKey)
                    || hardMetadata.contains(key)
                    || summaryMetadata.contains(key) && hasTrailingContent(fragment.body());
            if (!separator && !emptyWithoutMedia && !removableMetadata) {
                break;
            }
            element.remove();
        }
    }

    private static boolean isLeadingTitleElement(Element element) {
        if (element == null) {
            return false;
        }
        if (element.is("h1")) {
            return true;
        }
        List<Element> directHeadings = element.children().stream()
                .filter(child -> child.is("h1"))
                .toList();
        if (directHeadings.size() != 1) {
            return false;
        }
        Element remainder = element.clone();
        remainder.select("h1,a,svg").remove();
        return cleanText(remainder.text()).isBlank()
                && remainder.select("img,video,audio,picture,source,table,pre,blockquote").isEmpty();
    }

    private static boolean matchesLeadingTitle(String candidateKey, String titleKey) {
        if (sameNonBlank(candidateKey, titleKey)) {
            return true;
        }
        if (candidateKey.length() < 8 || titleKey.length() < 8) {
            return false;
        }
        String shorter = candidateKey.length() <= titleKey.length() ? candidateKey : titleKey;
        String longer = candidateKey.length() <= titleKey.length() ? titleKey : candidateKey;
        return longer.contains(shorter) && shorter.length() * 100 >= longer.length() * 55;
    }

    private static boolean hasTrailingContent(Element body) {
        for (int index = 1; index < body.childNodeSize(); index++) {
            Node node = body.childNode(index);
            if (node instanceof TextNode textNode && !cleanText(textNode.getWholeText()).isBlank()) {
                return true;
            }
            if (node instanceof Element element
                    && (!element.text().isBlank()
                    || !element.select("img,video,audio,picture,source,table,pre,blockquote").isEmpty())) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> metadataKeys(String... values) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String value : values) {
            String key = comparisonKey(value);
            if (!key.isBlank()) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static void removeDuplicateCover(Document fragment, String coverUrl) {
        String expected = normalizedUrl(coverUrl);
        if (expected.isBlank()) {
            return;
        }
        for (Element image : fragment.select("img[src]")) {
            String actual = normalizedUrl(firstNotBlank(image.absUrl("src"), image.attr("src")));
            if (!expected.equals(actual)) {
                continue;
            }
            Element target = image;
            Element parent = image.parent();
            if (parent != null && Set.of("picture", "figure").contains(parent.tagName())) {
                target = parent;
            }
            target.remove();
        }
    }

    private static String normalizedUrl(String value) {
        return JsonPayloads.valueOrEmpty(value).strip().replaceAll("[#?].*$", "");
    }

    private static void removeEmptyContentElements(Document fragment) {
        boolean changed;
        do {
            changed = false;
            for (Element element : fragment.select("p,div,section,article,figure,picture")) {
                if (element.text().isBlank()
                        && element.select("img,video,audio,source,table,pre,blockquote").isEmpty()) {
                    element.remove();
                    changed = true;
                }
            }
        } while (changed);
    }

    private static String stripTrailingContentActionText(String value) {
        String text = JsonPayloads.valueOrEmpty(value).stripTrailing();
        if (text.isBlank()) {
            return "";
        }
        List<String> lines = text.lines().toList();
        int end = lines.size();
        while (end > 0) {
            String line = lines.get(end - 1).strip();
            if (line.isBlank() || isTrailingContentActionText(line)) {
                end--;
                continue;
            }
            break;
        }
        String cleaned = String.join("\n", lines.subList(0, end)).stripTrailing();
        if (!cleaned.equals(text)) {
            return cleaned;
        }
        String comparison = comparisonKey(text);
        for (String actionKey : TRAILING_CONTENT_ACTION_KEYS) {
            if (comparison.endsWith(actionKey) && comparison.length() > actionKey.length()) {
                int actionStart = trailingActionStart(text, actionKey);
                if (actionStart >= 0) {
                    return text.substring(0, actionStart).stripTrailing();
                }
            }
        }
        return text;
    }

    private static int trailingActionStart(String value, String actionKey) {
        int minimumStart = Math.max(0, value.length() - Math.max(64, actionKey.length() * 4));
        for (int start = value.length() - 1; start >= minimumStart; start--) {
            if (comparisonKey(value.substring(start)).equals(actionKey)) {
                return start;
            }
        }
        return -1;
    }

    private static void removeTrailingContentActions(Element root) {
        while (root != null) {
            Element action = trailingContentAction(root);
            if (action == null) {
                return;
            }
            Element parent = action.parent();
            action.remove();
            while (parent != null
                    && parent != root
                    && parent.text().isBlank()
                    && parent.select("img,video,audio,source,table,pre,blockquote").isEmpty()) {
                Element next = parent.parent();
                parent.remove();
                parent = next;
            }
        }
    }

    private static Element trailingContentAction(Element container) {
        List<Node> nodes = container.childNodes();
        for (int index = nodes.size() - 1; index >= 0; index--) {
            Node node = nodes.get(index);
            if (node instanceof TextNode textNode) {
                if (cleanText(textNode.getWholeText()).isBlank()) {
                    continue;
                }
                return null;
            }
            if (!(node instanceof Element element)) {
                continue;
            }
            Element nested = trailingContentAction(element);
            if (nested != null) {
                return nested;
            }
            if (element.is("a[href],button,[role=button]") && isTrailingContentActionText(element.text())) {
                return element;
            }
            if (element.text().isBlank()
                    && element.select("img,video,audio,source,table,pre,blockquote").isEmpty()) {
                continue;
            }
            return null;
        }
        return null;
    }

    private static boolean isTrailingContentActionText(String value) {
        return TRAILING_CONTENT_ACTION_KEYS.contains(comparisonKey(value));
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
