package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RSS / Atom Feed 解析器，统一配置化 Feed adapter 的字段归一规则。
 */
final class HotspotFeedParser {

    /**
     * Feed 摘要最大长度，避免 Atom content 整篇正文进入热点列表。
     */
    private static final int FEED_SUMMARY_MAX_LENGTH = 240;
    /**
     * Feed 媒体缩略图节点名称。
     */
    private static final String FEED_MEDIA_THUMBNAIL_NODE = "thumbnail";
    /**
     * Feed 媒体内容节点名称。
     */
    private static final String FEED_MEDIA_CONTENT_NODE = "content";
    /**
     * iTunes Podcast 单条节目封面节点名称。
     */
    private static final String FEED_MEDIA_IMAGE_NODE = "image";
    /**
     * Feed 可作为封面候选的媒体节点集合。
     */
    private static final Set<String> FEED_MEDIA_IMAGE_NODE_NAMES = Set.of(
            FEED_MEDIA_THUMBNAIL_NODE,
            FEED_MEDIA_CONTENT_NODE,
            FEED_MEDIA_IMAGE_NODE
    );
    /**
     * 嵌套绝对地址匹配规则，例如 https://site.example/https://cdn.example/a.png。
     */
    private static final Pattern NESTED_ABSOLUTE_URL_PATTERN = Pattern.compile("(?i)^https?://[^/]+/(https?://.+)$");
    /**
     * Nature RSS 正文摘要前置的出版日期和 DOI 元信息清理规则。
     */
    private static final Pattern NATURE_CONTENT_METADATA_PATTERN = Pattern.compile("(?i)^Nature,\\s*Published online:\\s*[^;]+;\\s*doi:\\S+\\s*");
    /**
     * DOM 兼容回退的静默错误处理器，避免上游畸形 XML 把解析器诊断写到标准错误流。
     */
    private static final ErrorHandler SILENT_FAIL_FAST_ERROR_HANDLER = new ErrorHandler() {
        @Override
        public void warning(SAXParseException exception) {
            // 警告不改变解析结果。
        }

        @Override
        public void error(SAXParseException exception) throws SAXException {
            throw exception;
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }
    };

    private HotspotFeedParser() {
    }

    /**
     * 解析 RSS 或 Atom Feed 响应。
     *
     * @param xml          Feed XML 文本
     * @param source       来源名称
     * @param limit        抓取数量
     * @return 热点候选列表
     */
    public static List<HotspotFetchedItem> parse(String xml, String source, int limit) {
        return parse(
                JsonPayloads.valueOrEmpty(xml).getBytes(StandardCharsets.UTF_8),
                "application/xml; charset=UTF-8",
                source,
                "",
                "",
                limit
        );
    }

    /**
     * 从原始响应字节解析 Feed，保留 XML 声明和 Content-Type 编码信息。
     *
     * @param payloadBytes 原始响应字节
     * @param contentType  HTTP Content-Type
     * @param source       来源名称
     * @param referer      来源页面
     * @param endpointUrl  当前 Feed endpoint
     * @param limit        抓取数量
     * @return 热点候选列表
     */
    public static List<HotspotFetchedItem> parse(
            byte[] payloadBytes,
            String contentType,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        return RomeHotspotFeedParser.parsePrimary(
                payloadBytes,
                contentType,
                source,
                referer,
                endpointUrl,
                limit
        );
    }

    /**
     * 解析 RSS 或 Atom Feed 响应，并按来源 endpoint / referer 归一相对链接。
     *
     * @param xml          Feed XML 文本
     * @param source       来源名称
     * @param referer      来源页面
     * @param endpointUrl  当前 Feed endpoint
     * @param limit        抓取数量
     * @return 热点候选列表
     */
    public static List<HotspotFetchedItem> parse(
            String xml,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        return parse(
                JsonPayloads.valueOrEmpty(xml).getBytes(StandardCharsets.UTF_8),
                "application/xml; charset=UTF-8",
                source,
                referer,
                endpointUrl,
                limit
        );
    }

    /**
     * 旧DOM扩展提取器。ROME负责主协议解析后，可用该实现补齐历史来源特例；
     * ROME失败时也只作为受控兼容回退，不再作为公开主入口。
     */
    static List<HotspotFetchedItem> parseLegacy(
            String xml,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        return parseLegacy(parseXml(xml), source, referer, endpointUrl, limit);
    }

    static List<HotspotFetchedItem> parseLegacy(Document document, String source, String referer, String endpointUrl, int limit) {
        NodeList nodes = document.getElementsByTagName("item");
        if (nodes.getLength() > 0) {
            return parseRssItems(nodes, source, referer, endpointUrl, limit);
        }
        return parseAtomEntries(document.getElementsByTagName("entry"), source, referer, endpointUrl, limit);
    }

    /** 复用兼容解析 DOM 提取元数据，保持原有后代元素选择和 URL 校验语义。 */
    static ObjectNode feedMetadata(Document document, String baseUrl) {
        ObjectNode result = JsonPayloads.objectNode();
        NodeList roots = document.getElementsByTagName("channel");
        if (roots.getLength() == 0) roots = document.getElementsByTagName("feed");
        if (roots.getLength() == 0) return result;
        Element root = (Element) roots.item(0);
        result.put("title", HotspotTextSanitizer.cleanHtmlText(descendantText(root, Set.of("title"))));
        result.put("description", HotspotTextSanitizer.summary(descendantText(root, Set.of("description", "subtitle")), 1000));
        String home = "";
        NodeList links = root.getElementsByTagName("link");
        for (int i = 0; i < links.getLength(); i++) {
            Element link = (Element) links.item(i);
            if (!link.hasAttribute("rel") || "alternate".equals(link.getAttribute("rel"))) {
                home = firstNotBlank(link.getAttribute("href"), link.getTextContent());
                break;
            }
        }
        result.put("homeUrl", metadataUrl(home, baseUrl));
        List<String> images = new ArrayList<>();
        NodeList imageNodes = root.getElementsByTagName("image");
        for (int i = 0; i < imageNodes.getLength(); i++) {
            String value = descendantText((Element) imageNodes.item(i), Set.of("url"));
            if (!value.isBlank()) images.add(value);
        }
        result.put("iconUrl", metadataUrl(firstNotBlank(String.join(" ", images),
                descendantText(root, Set.of("icon", "logo"))), baseUrl));
        return result;
    }

    private static String descendantText(Element root, Set<String> names) {
        List<String> values = new ArrayList<>();
        NodeList nodes = root.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (names.contains(element.getTagName())) values.add(element.getTextContent().trim());
        }
        return String.join(" ", values).replaceAll("\\s+", " ").trim();
    }

    private static String metadataUrl(String value, String baseUrl) {
        String url = HotspotUrlNormalizer.normalize(value, baseUrl, baseUrl);
        try {
            URI uri = URI.create(url);
            return HotspotUrlNormalizer.looksAbsoluteUrl(url) && uri.getHost() != null && uri.getUserInfo() == null ? url : "";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static List<HotspotFetchedItem> parseRssItems(
            NodeList nodes,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength() && (limit <= 0 || result.size() < limit); i++) {
            if (!(nodes.item(i) instanceof Element element)) {
                continue;
            }
            String publisher = firstNotBlank(childText(element, "source"), childText(element, "News:Source"));
            String title = trimTitle(childText(element, "title"), publisher);
            if (title.isBlank()) {
                continue;
            }
            String rawDescription = childRawText(element, "description");
            String rawContent = firstNotBlank(childRawText(element, "content:encoded"), childRawText(element, "encoded"));
            String description = cleanFeedContentSummary(rawDescription);
            String contentSummary = cleanFeedContentSummary(rawContent);
            HotspotFeedContentPolicy.Selection feedContent = HotspotFeedContentPolicy.selectRss(
                    title,
                    rawContent,
                    rawDescription
            );
            HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeFeedContent(
                    feedContent.body(),
                    "",
                    firstNotBlank(referer, endpointUrl)
            );
            String sourceUpdatedAt = HotspotPublishedAtParser.parsePublishedAt(firstNotBlank(
                    childText(element, "updated"),
                    childText(element, "dc:modified"),
                    childText(element, "modified")
            ));
            HotspotFetchedItem item = HotspotFetchedItem.sourceItem(
                    title,
                    source,
                    normalizeUrl(rssItemLink(element), referer, endpointUrl),
                    firstFeedImageUrl(
                            referer,
                            endpointUrl,
                            extractFirstImageCandidate(rawDescription),
                            extractFirstImageCandidate(rawContent),
                            feedMediaImageUrl(element),
                            imageEnclosureUrl(element),
                            childText(element, "News:Image")
                    ),
                    0D,
                    firstNotBlank(publisher, description, contentSummary, title),
                    HotspotPublishedAtParser.parsePublishedAt(firstNotBlank(
                            childText(element, "pubDate"),
                            childText(element, "published"),
                            childText(element, "updated"),
                            childText(element, "dc:date"),
                            childText(element, "date")
                    )),
                    firstNotBlank(childIdentifier(element, "guid"), childIdentifier(element, "id")),
                    0,
                    feedRawHeatText(element),
                    feedMetricJson(element),
                    feedAuthor(element),
                    "",
                    domPayloadDigest(element)
            ).withSourceMetadata(
                    List.of(),
                    HotspotFeedHtmlMediaExtractor.extract(
                            rawContent + "\n" + rawDescription,
                            referer,
                            endpointUrl
                    )
            ).withContent(content.format(), content.body(), sourceUpdatedAt)
                    .withContentSource(feedContent.source());
            result.add(item);
        }
        return result;
    }

    private static List<HotspotFetchedItem> parseAtomEntries(
            NodeList entries,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (int i = 0; i < entries.getLength() && (limit <= 0 || result.size() < limit); i++) {
            if (!(entries.item(i) instanceof Element element)) {
                continue;
            }
            String title = HotspotTextSanitizer.cleanFeedTitle(childRawText(element, "title"));
            if (title.isBlank()) {
                continue;
            }
            String rawSummary = firstNotBlank(childRawText(element, "summary"), childRawText(element, "content"));
            String rawContent = firstNotBlank(childRawText(element, "content"), rawSummary);
            HotspotFeedContentPolicy.Selection feedContent = HotspotFeedContentPolicy.selectAtom(
                    title,
                    childRawText(element, "content"),
                    childRawText(element, "summary")
            );
            HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeFeedContent(
                    feedContent.body(),
                    "",
                    firstNotBlank(referer, endpointUrl)
            );
            String sourceUpdatedAt = HotspotPublishedAtParser.parsePublishedAt(childText(element, "updated"));
            HotspotFetchedItem item = HotspotFetchedItem.sourceItem(
                    title,
                    source,
                    normalizeUrl(firstNotBlank(atomEntryLink(element), childIdentifier(element, "id")), referer, endpointUrl),
                    firstFeedImageUrl(referer, endpointUrl, extractFirstImageCandidate(rawContent), feedMediaImageUrl(element)),
                    0D,
                    firstNotBlank(cleanFeedContentSummary(rawSummary), childText(element, "name"), title),
                    HotspotPublishedAtParser.parsePublishedAt(firstNotBlank(childText(element, "published"), childText(element, "updated"))),
                    childIdentifier(element, "id"),
                    0,
                    feedRawHeatText(element),
                    feedMetricJson(element),
                    feedAuthor(element),
                    "",
                    domPayloadDigest(element)
            ).withSourceMetadata(
                    List.of(),
                    HotspotFeedHtmlMediaExtractor.extract(rawContent, referer, endpointUrl)
            ).withContent(content.format(), content.body(), sourceUpdatedAt)
                    .withContentSource(feedContent.source());
            result.add(item);
        }
        return result;
    }

    static Document parseXml(String xml) {
        try {
            String normalizedXml = HotspotFeedStructureHealer.heal(
                    JsonPayloads.valueOrEmpty(xml).replaceFirst("^\\uFEFF", "").stripLeading()
            );
            rejectUnsafeXmlEnvelope(normalizedXml);
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(SILENT_FAIL_FAST_ERROR_HANDLER);
            return builder.parse(new InputSource(new StringReader(normalizedXml)));
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, ex);
        }
    }

    private static void rejectUnsafeXmlEnvelope(String xml) {
        String lead = documentLead(xml).toLowerCase(Locale.ROOT);
        if (lead.startsWith("<!doctype") || lead.startsWith("<html")) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED);
        }
    }

    private static String documentLead(String xml) {
        String text = JsonPayloads.valueOrEmpty(xml).stripLeading();
        if (text.startsWith("<?xml")) {
            int declarationEnd = text.indexOf("?>");
            if (declarationEnd >= 0) {
                text = text.substring(declarationEnd + 2).stripLeading();
            }
        }
        while (text.startsWith("<!--")) {
            int commentEnd = text.indexOf("-->");
            if (commentEnd < 0) {
                return text;
            }
            text = text.substring(commentEnd + 3).stripLeading();
        }
        return text;
    }

    private static String feedAuthor(Element element) {
        return firstNotBlank(
                childText(element, "dc:creator"),
                childText(element, "creator"),
                childText(element, "author"),
                childText(element, "name")
        );
    }

    private static String feedRawHeatText(Element element) {
        String comments = firstNumericFeedText(element, "slash:comments", "thr:total");
        if (!comments.isBlank()) {
            return comments + " comments";
        }
        String views = firstFeedAttribute(element, "media:statistics", "views");
        if (!views.isBlank()) {
            return views + " views";
        }
        String favorites = firstFeedAttribute(element, "media:statistics", "favorites");
        if (!favorites.isBlank()) {
            return favorites + " favorites";
        }
        return "";
    }

    private static String feedMetricJson(Element element) {
        ObjectNode result = JsonPayloads.objectNode();
        putMetric(result, "comments", firstNumericFeedText(element, "slash:comments", "thr:total"));
        putMetric(result, "views", firstFeedAttribute(element, "media:statistics", "views"));
        putMetric(result, "favorites", firstFeedAttribute(element, "media:statistics", "favorites"));
        putMetric(result, "ratingAverage", firstFeedAttribute(element, "media:starRating", "average"));
        putMetric(result, "ratingCount", firstFeedAttribute(element, "media:starRating", "count"));
        putMetric(result, "ratingMin", firstFeedAttribute(element, "media:starRating", "min"));
        putMetric(result, "ratingMax", firstFeedAttribute(element, "media:starRating", "max"));
        return JsonPayloads.toJsonString(result);
    }

    private static void putMetric(ObjectNode result, String name, String value) {
        double number = HotspotMetricTextParser.firstNumber(value);
        if (number <= 0D) {
            return;
        }
        if (Math.rint(number) == number) {
            result.put(name, (long) number);
        } else {
            result.put(name, number);
        }
    }

    private static String firstNumericFeedText(Element element, String... names) {
        for (String name : names) {
            Element node = firstDescendantElement(element, name);
            if (node == null) {
                continue;
            }
            String text = childNodeText(node);
            if (HotspotMetricTextParser.isStrictNumberMetricText(text)) {
                return text;
            }
        }
        return "";
    }

    private static String firstFeedAttribute(Element element, String nodeName, String attributeName) {
        Element node = firstDescendantElement(element, nodeName);
        if (node == null) {
            return "";
        }
        return JsonPayloads.valueOrEmpty(node.getAttribute(attributeName)).strip();
    }

    private static Element firstDescendantElement(Element element, String expectedName) {
        if (element == null) {
            return null;
        }
        String cleanExpected = JsonPayloads.valueOrEmpty(expectedName).strip();
        if (cleanExpected.isBlank()) {
            return null;
        }
        String normalizedExpected = normalizedNodeName(cleanExpected);
        NodeList nodes = element.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element child)) {
                continue;
            }
            String nodeName = JsonPayloads.valueOrEmpty(child.getNodeName());
            String normalizedNodeName = normalizedNodeName(child);
            if (cleanExpected.equals(nodeName) || normalizedExpected.equals(normalizedNodeName)) {
                return child;
            }
        }
        return null;
    }

    private static String childText(Element element, String name) {
        return HotspotTextSanitizer.cleanHtmlText(childRawText(element, name));
    }

    private static String childIdentifier(Element element, String name) {
        return HotspotTextSanitizer.cleanText(childRawText(element, name));
    }

    private static String childRawText(Element element, String name) {
        Element node = firstDescendantElement(element, name);
        return node == null ? "" : JsonPayloads.valueOrEmpty(node.getTextContent());
    }

    private static String childNodeText(Node node) {
        return HotspotTextSanitizer.cleanHtmlText(node == null ? "" : node.getTextContent());
    }

    private static String cleanFeedContentSummary(String text) {
        String clean = HotspotTextSanitizer.cleanHtmlText(text);
        if (clean.isBlank()) {
            return "";
        }
        String withoutMetadata = NATURE_CONTENT_METADATA_PATTERN.matcher(clean).replaceFirst("").strip();
        if (withoutMetadata.length() <= FEED_SUMMARY_MAX_LENGTH) {
            return withoutMetadata;
        }
        return withoutMetadata.substring(0, FEED_SUMMARY_MAX_LENGTH).strip();
    }

    private static String extractFirstImageCandidate(String html) {
        return HotspotImageCandidateExtractor.firstImageCandidate(html);
    }

    private static String feedMediaImageUrl(Element element) {
        NodeList descendants = element.getElementsByTagName("*");
        for (int i = 0; i < descendants.getLength(); i++) {
            Node node = descendants.item(i);
            if (!(node instanceof Element child)) {
                continue;
            }
            String normalized = normalizedNodeName(child);
            if (!FEED_MEDIA_IMAGE_NODE_NAMES.contains(normalized)) {
                continue;
            }
            String url = firstNotBlank(
                    child.getAttribute("url"),
                    child.getAttribute("href")
            );
            if (url.isBlank()) {
                continue;
            }
            if (FEED_MEDIA_THUMBNAIL_NODE.equals(normalized)
                    || FEED_MEDIA_IMAGE_NODE.equals(normalized)
                    || mediaNodeLooksLikeImage(child, url)) {
                return url;
            }
        }
        return "";
    }

    private static boolean mediaNodeLooksLikeImage(Element child, String url) {
        String type = JsonPayloads.valueOrEmpty(child.getAttribute("type")).toLowerCase(Locale.ROOT);
        String medium = JsonPayloads.valueOrEmpty(child.getAttribute("medium")).toLowerCase(Locale.ROOT);
        if (type.startsWith("image/") || "image".equals(medium)) {
            return true;
        }
        if (type.startsWith("video/") || type.startsWith("audio/") || "video".equals(medium) || "audio".equals(medium)) {
            return false;
        }
        return looksLikeImageUrl(url);
    }

    private static String atomEntryLink(Element element) {
        NodeList links = element.getElementsByTagName("link");
        String fallback = "";
        for (int i = 0; i < links.getLength(); i++) {
            if (!(links.item(i) instanceof Element link)) {
                continue;
            }
            String href = JsonPayloads.valueOrEmpty(link.getAttribute("href")).strip();
            if (href.isBlank()) {
                continue;
            }
            String rel = JsonPayloads.valueOrEmpty(link.getAttribute("rel")).strip();
            String type = JsonPayloads.valueOrEmpty(link.getAttribute("type")).strip();
            if (rel.isBlank() && fallback.isBlank()) {
                fallback = href;
            }
            if ("alternate".equals(rel) && (type.isBlank() || type.contains("html"))) {
                return href;
            }
            if (fallback.isBlank()) {
                fallback = href;
            }
        }
        return fallback;
    }

    private static String rssItemLink(Element element) {
        String link = normalizeFeedLink(childText(element, "link"));
        if (!link.isBlank()) {
            return link;
        }
        NodeList nodes = element.getElementsByTagName("guid");
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element guid)) {
                continue;
            }
            String value = childIdentifier(element, "guid");
            String isPermaLink = JsonPayloads.valueOrEmpty(guid.getAttribute("isPermaLink")).toLowerCase(Locale.ROOT);
            if ((isPermaLink.isBlank() || "true".equals(isPermaLink)) && HotspotUrlNormalizer.looksAbsoluteUrl(value)) {
                return normalizeFeedLink(value);
            }
        }
        return "";
    }

    private static String imageEnclosureUrl(Element element) {
        NodeList nodes = element.getElementsByTagName("enclosure");
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element child)) {
                continue;
            }
            String url = JsonPayloads.valueOrEmpty(child.getAttribute("url")).strip();
            String type = JsonPayloads.valueOrEmpty(child.getAttribute("type")).toLowerCase(Locale.ROOT);
            if (!url.isBlank() && (type.startsWith("image/") || (type.isBlank() && looksLikeImageUrl(url)))) {
                return url;
            }
        }
        return "";
    }

    private static String firstFeedImageUrl(String referer, String endpointUrl, String... candidates) {
        for (String candidate : candidates) {
            String imageUrl = normalizeImageUrl(candidate);
            if (imageUrl.isBlank() || HotspotFeedHtmlMediaExtractor.isAudioOrVideoUrl(imageUrl)) {
                continue;
            }
            String normalized = HotspotUrlNormalizer.normalize(imageUrl, referer, endpointUrl);
            if (HotspotUrlNormalizer.looksAbsoluteUrl(normalized)) {
                return normalized;
            }
        }
        return "";
    }

    private static String normalizeImageUrl(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        Matcher nested = NESTED_ABSOLUTE_URL_PATTERN.matcher(text);
        if (nested.matches()) {
            return nested.group(1);
        }
        return text;
    }

    private static boolean looksLikeImageUrl(String value) {
        String text = JsonPayloads.valueOrEmpty(value).toLowerCase(Locale.ROOT);
        int queryIndex = text.indexOf('?');
        String path = queryIndex < 0 ? text : text.substring(0, queryIndex);
        return path.endsWith(".jpg")
                || path.endsWith(".jpeg")
                || path.endsWith(".png")
                || path.endsWith(".webp")
                || path.endsWith(".gif");
    }

    private static String trimTitle(String title, String publisher) {
        String clean = HotspotTextSanitizer.cleanFeedTitle(title);
        String suffix = " - " + JsonPayloads.valueOrEmpty(publisher);
        return !suffix.isBlank() && clean.endsWith(suffix) ? clean.substring(0, clean.length() - suffix.length()).strip() : clean;
    }

    private static String normalizeFeedLink(String link) {
        String text = JsonPayloads.valueOrEmpty(link).strip();
        if (text.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(text);
            String host = JsonPayloads.valueOrEmpty(uri.getHost()).toLowerCase(Locale.ROOT);
            String path = JsonPayloads.valueOrEmpty(uri.getPath()).toLowerCase(Locale.ROOT);
            if (host.endsWith("bing.com") && path.contains("/news/apiclick")) {
                String originalUrl = queryParam(uri.getRawQuery(), "url");
                if (!originalUrl.isBlank()) {
                    return originalUrl;
                }
            }
        } catch (Exception ignored) {
            return text;
        }
        return text;
    }

    private static String queryParam(String rawQuery, String name) {
        String cleanName = JsonPayloads.valueOrEmpty(name);
        if (JsonPayloads.valueOrEmpty(rawQuery).isBlank() || cleanName.isBlank()) {
            return "";
        }
        for (String part : rawQuery.split("&")) {
            int index = part.indexOf('=');
            String key = index < 0 ? part : part.substring(0, index);
            if (!cleanName.equals(URLDecoder.decode(key, StandardCharsets.UTF_8))) {
                continue;
            }
            String value = index < 0 ? "" : part.substring(index + 1);
            return URLDecoder.decode(value, StandardCharsets.UTF_8).strip();
        }
        return "";
    }

    private static String normalizeUrl(String value, String referer, String endpointUrl) {
        return HotspotUrlNormalizer.normalize(value, referer, endpointUrl);
    }

    private static String domPayloadDigest(Element element) {
        StringBuilder payload = new StringBuilder();
        appendDomNodePayload(element, payload);
        if (payload.isEmpty()) {
            return "";
        }
        return HotspotPayloadDigest.shortSha256(payload.toString());
    }

    private static void appendDomNodePayload(Node node, StringBuilder payload) {
        if (node == null || payload == null) {
            return;
        }
        short nodeType = node.getNodeType();
        if (nodeType == Node.TEXT_NODE || nodeType == Node.CDATA_SECTION_NODE) {
            String text = JsonPayloads.valueOrEmpty(node.getNodeValue()).strip();
            if (!text.isBlank()) {
                payload.append(text);
            }
            return;
        }
        payload.append('<').append(node.getNodeName());
        NamedNodeMap attributes = node.getAttributes();
        if (attributes != null && attributes.getLength() > 0) {
            TreeMap<String, String> sortedAttributes = new TreeMap<>();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attribute = attributes.item(i);
                if (attribute != null) {
                    sortedAttributes.put(attribute.getNodeName(), JsonPayloads.valueOrEmpty(attribute.getNodeValue()));
                }
            }
            sortedAttributes.forEach((name, value) -> payload.append(' ').append(name).append('=').append(value));
        }
        payload.append('>');
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            appendDomNodePayload(children.item(i), payload);
        }
        payload.append("</").append(node.getNodeName()).append('>');
    }

    private static String normalizedNodeName(Element element) {
        String nodeName = element == null ? "" : JsonPayloads.valueOrEmpty(element.getNodeName());
        return normalizedNodeName(nodeName);
    }

    private static String normalizedNodeName(String nodeName) {
        return nodeName.contains(":") ? nodeName.substring(nodeName.indexOf(':') + 1) : nodeName;
    }

    private static String firstNotBlank(String... values) {
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
