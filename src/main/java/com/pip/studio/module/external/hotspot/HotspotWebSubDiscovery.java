package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 从 Feed 原始文档和 RFC 8288 Link 响应头发现 WebSub hub/topic。
 */
public final class HotspotWebSubDiscovery {

    private static final int MAX_LINK_HEADER_CHARS = 32 * 1024;

    private HotspotWebSubDiscovery() {
    }

    /**
     * 发现一个响应声明的全部 hub 和首选 topic/self 地址。
     *
     * @param response          Feed HTTP 响应
     * @param effectiveFeedUrl 当前有效 Feed 地址
     * @return WebSub 发现结果
     */
    public static Discovery discover(
            HotspotConfiguredRequest.Response response,
            String effectiveFeedUrl
    ) {
        HotspotConfiguredRequest.Response safeResponse = response == null
                ? new HotspotConfiguredRequest.Response("", Map.of(), effectiveFeedUrl)
                : response;
        String baseUrl = firstNotBlank(safeResponse.finalUrl(), effectiveFeedUrl);
        LinkedHashSet<String> hubUrls = new LinkedHashSet<>();
        LinkedHashSet<String> topicUrls = new LinkedHashSet<>();
        collectHttpLinks(safeResponse.headerValues("Link"), baseUrl, hubUrls, topicUrls);
        boolean bodyInspected = !safeResponse.notModified() && safeResponse.payloadBytes() > 0L;
        if (bodyInspected && looksLikeXml(safeResponse)) {
            collectXmlLinks(safeResponse.body(), baseUrl, hubUrls, topicUrls);
        }
        String topicUrl = topicUrls.stream().findFirst().orElseGet(() -> normalizeUrl(baseUrl, baseUrl));
        return new Discovery(
                List.copyOf(hubUrls),
                topicUrl,
                bodyInspected,
                topicUrls.isEmpty() ? "effective_feed_url" : "self_link"
        );
    }

    private static void collectHttpLinks(
            List<String> headerValues,
            String baseUrl,
            Set<String> hubUrls,
            Set<String> topicUrls
    ) {
        if (headerValues == null || headerValues.isEmpty()) {
            return;
        }
        int consumedChars = 0;
        for (String headerValue : headerValues) {
            String value = clean(headerValue);
            consumedChars += value.length();
            if (value.isBlank() || consumedChars > MAX_LINK_HEADER_CHARS) {
                break;
            }
            for (String linkValue : splitLinkValues(value)) {
                ParsedLink parsed = parseLinkValue(linkValue);
                String url = normalizeUrl(parsed.target(), baseUrl);
                if (url.isBlank()) {
                    continue;
                }
                if (parsed.relations().contains("hub")) {
                    hubUrls.add(url);
                }
                if (parsed.relations().contains("self")) {
                    topicUrls.add(url);
                }
            }
        }
    }

    private static void collectXmlLinks(
            String payload,
            String baseUrl,
            Set<String> hubUrls,
            Set<String> topicUrls
    ) {
        Document document = Jsoup.parse(clean(payload), baseUrl, Parser.xmlParser());
        for (Element element : document.getAllElements()) {
            String tagName = clean(element.tagName()).toLowerCase(Locale.ROOT);
            if (!"link".equals(tagName) && !tagName.endsWith(":link")) {
                continue;
            }
            Set<String> relations = relationTokens(element.attr("rel"));
            if (!relations.contains("hub") && !relations.contains("self")) {
                continue;
            }
            String url = normalizeUrl(element.attr("href"), baseUrl);
            if (url.isBlank()) {
                continue;
            }
            if (relations.contains("hub")) {
                hubUrls.add(url);
            }
            if (relations.contains("self")) {
                topicUrls.add(url);
            }
        }
    }

    private static List<String> splitLinkValues(String value) {
        ArrayList<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        boolean escaped = false;
        int angleDepth = 0;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (escaped) {
                current.append(character);
                escaped = false;
                continue;
            }
            if (quoted && character == '\\') {
                current.append(character);
                escaped = true;
                continue;
            }
            if (character == '"') {
                quoted = !quoted;
            } else if (!quoted && character == '<') {
                angleDepth++;
            } else if (!quoted && character == '>' && angleDepth > 0) {
                angleDepth--;
            }
            if (character == ',' && !quoted && angleDepth == 0) {
                addLinkValue(result, current);
                continue;
            }
            current.append(character);
        }
        addLinkValue(result, current);
        return List.copyOf(result);
    }

    private static void addLinkValue(List<String> result, StringBuilder current) {
        String value = current.toString().strip();
        current.setLength(0);
        if (!value.isBlank()) {
            result.add(value);
        }
    }

    private static ParsedLink parseLinkValue(String linkValue) {
        String value = clean(linkValue);
        int start = value.indexOf('<');
        int end = start < 0 ? -1 : value.indexOf('>', start + 1);
        if (start < 0 || end <= start + 1) {
            return ParsedLink.empty();
        }
        String target = value.substring(start + 1, end).strip();
        LinkedHashMap<String, String> parameters = new LinkedHashMap<>();
        for (String rawParameter : value.substring(end + 1).split(";")) {
            String parameter = clean(rawParameter);
            int separator = parameter.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            String name = parameter.substring(0, separator).strip().toLowerCase(Locale.ROOT);
            String parameterValue = unquote(parameter.substring(separator + 1));
            if (!name.isBlank()) {
                parameters.putIfAbsent(name, parameterValue);
            }
        }
        return new ParsedLink(target, relationTokens(parameters.get("rel")));
    }

    private static Set<String> relationTokens(String value) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String token : clean(value).split("\\s+")) {
            String relation = token.strip().toLowerCase(Locale.ROOT);
            if (!relation.isBlank()) {
                result.add(relation);
            }
        }
        return Set.copyOf(result);
    }

    private static String normalizeUrl(String value, String baseUrl) {
        try {
            URI candidate = URI.create(clean(value));
            URI base = clean(baseUrl).isBlank() ? null : URI.create(clean(baseUrl));
            URI resolved = candidate.isAbsolute() ? candidate : (base == null ? candidate : base.resolve(candidate));
            String scheme = clean(resolved.getScheme()).toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return "";
            }
            String host = clean(resolved.getHost()).toLowerCase(Locale.ROOT);
            if (host.isBlank() || !clean(resolved.getUserInfo()).isBlank()) {
                return "";
            }
            URI normalized = new URI(
                    scheme,
                    null,
                    host,
                    resolved.getPort(),
                    resolved.getPath(),
                    resolved.getQuery(),
                    null
            ).normalize();
            return normalized.toASCIIString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static boolean looksLikeXml(HotspotConfiguredRequest.Response response) {
        String contentType = clean(response.firstHeaderValue("Content-Type")).toLowerCase(Locale.ROOT);
        if (contentType.contains("xml")
                || contentType.contains("rss")
                || contentType.contains("atom")) {
            return true;
        }
        String lead = clean(response.body()).stripLeading();
        return lead.startsWith("<");
    }

    private static String unquote(String value) {
        String text = clean(value);
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            return text.substring(1, text.length() - 1).replace("\\\"", "\"");
        }
        return text;
    }

    private static String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                String text = clean(value);
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        return "";
    }

    private static String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }

    /**
     * WebSub 发现结果。
     *
     * @param hubUrls           全部唯一 hub 地址
     * @param topicUrl          首选 topic/self 地址
     * @param discoveryComplete 是否检查了完整响应体
     * @param topicSource       topic 地址来源
     */
    public record Discovery(
            List<String> hubUrls,
            String topicUrl,
            boolean discoveryComplete,
            String topicSource
    ) {

        public Discovery {
            hubUrls = hubUrls == null ? List.of() : List.copyOf(hubUrls);
            topicUrl = clean(topicUrl);
            topicSource = clean(topicSource);
        }

        public boolean available() {
            return !hubUrls.isEmpty() && !topicUrl.isBlank();
        }

        public ObjectNode toJson() {
            ObjectNode result = JsonPayloads.objectNode();
            result.put("available", available());
            result.set("hubUrls", JsonPayloads.toJsonNode(hubUrls));
            result.put("topicUrl", topicUrl);
            result.put("topicSource", topicSource);
            result.put("discoveryComplete", discoveryComplete);
            return result;
        }
    }

    private record ParsedLink(String target, Set<String> relations) {

        private ParsedLink {
            target = clean(target);
            relations = relations == null ? Set.of() : Set.copyOf(relations);
        }

        private static ParsedLink empty() {
            return new ParsedLink("", Set.of());
        }
    }
}
