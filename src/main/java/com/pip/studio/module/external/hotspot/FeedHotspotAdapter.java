package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotChannelBlockedStageEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RSS / Atom 公开 Feed 热点 adapter。
 */
@Slf4j
class FeedHotspotAdapter {

    /**
     * Feed 解析结果兼容版本。解析规则变化时递增，避免旧 ETag/Last-Modified 让历史错误数据永久停留。
     */
    static final String FEED_PARSER_CHECKPOINT_REVISION = "feed-parser-compat-v5";
    /**
     * Feed 根文档前后允许丢弃的异常输出上限。只处理小段插件调试信息，避免从任意大页面中截取伪 Feed。
     */
    private static final int MAX_FEED_ENVELOPE_NOISE_CHARS = 64 * 1024;
    /**
     * RSS、Atom 和 RDF 根节点匹配规则，允许规范命名空间前缀。
     */
    private static final Pattern FEED_ROOT_PATTERN = Pattern.compile(
            "(?is)<((?:[A-Za-z_][\\w.-]*:)?(?:rss|feed|rdf))(?=[\\s>/])"
    );
    /**
     * Sitemap 根节点匹配规则。Sitemap 不是订阅 Feed，必须按来源失效诊断。
     */
    private static final Pattern SITEMAP_ROOT_PATTERN = Pattern.compile(
            "(?is)<((?:[A-Za-z_][\\w.-]*:)?(?:urlset|sitemapindex))(?=[\\s>/])"
    );
    /**
     * 普通 XML 元素匹配规则，用于拒绝从 HTML 或任意包装文档内部截取 Feed。
     */
    private static final Pattern XML_ELEMENT_PATTERN = Pattern.compile(
            "(?is)<([A-Za-z_][\\w.-]*(?::[A-Za-z_][\\w.-]*)?)(?=[\\s>/])"
    );
    private final Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader;

    private FeedHotspotAdapter(
            Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader
    ) {
        this.requestLoader = requestLoader;
    }

    /**
     * 创建自包含 Feed adapter，用于配置化 Feed 解析和测试。
     *
     * @param bodyLoader 响应体加载函数
     * @return Feed adapter
     */
    public static FeedHotspotAdapter withBodyLoader(BiFunction<String, String, String> bodyLoader) {
        return withRequestLoader(request -> new HotspotConfiguredRequest.Response(
                bodyLoader.apply(request.url(), request.referer()),
                java.util.Map.of(),
                request.url()
        ));
    }

    /**
     * 创建可保留最终请求地址的 Feed adapter。
     *
     * @param responseLoader 响应加载函数
     * @return Feed adapter
     */
    public static FeedHotspotAdapter withResponseLoader(
            BiFunction<String, String, HotspotConfiguredRequest.Response> responseLoader
    ) {
        return withRequestLoader(request -> responseLoader.apply(request.url(), request.referer()));
    }

    /**
     * 创建可接收条件请求头的 Feed adapter。
     *
     * @param requestLoader 完整请求加载函数
     * @return Feed adapter
     */
    public static FeedHotspotAdapter withRequestLoader(
            Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader
    ) {
        return new FeedHotspotAdapter(requestLoader);
    }

    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        JsonNode raw = JsonPayloads.parseJson(safeChannel.rawConfigJson());
        if (raw instanceof ObjectNode config && !JsonPayloads.text(safeChannel.trustedPrivateNetworkOrigin()).isEmpty()) {
            String route = config.path("route").asText("");
            XFeedRoute x = XFeedRoute.fromFx(config.path("fxTwitterFeed").asText(""), config.path("fxTwitterPrimaryUrl").asText(""));
            if (x == null) x = XFeedRoute.fromRssHub(route);
            if (x != null && x.rssHubRoute().equals(route)) return fetchX(safeChannel, config, x, limit);
        }
        return fetchFeed(safeChannel, limit);
    }

    /** 每次从 FxTwitter 开始，只有本次请求失败或为空才尝试一次受信 RSSHub。 */
    private HotspotFetchResult fetchX(HotspotFetchChannelDTO channel, ObjectNode config,
                                     XFeedRoute x, int limit) {
        ObjectNode common = config.deepCopy().retain("sourceName", "sourceTimezone", "maxResponseBytes");
        ObjectNode fx = common.deepCopy().put("feedUrl", x.fxUrl()).put("referer", x.fxUrl());
        fx.put("fxTwitterFeed", x.rssHubRoute().startsWith("/twitter/trends") ? "trends" : "rss");
        fx.putObject("headers").put("User-Agent", "Pip-Studio/1.0 (RSS reader)");
        JsonNode checkpoint = config.path("fetchCheckpoint");
        if (x.fxUrl().equals(checkpoint.path("resolvedFeedUrl").asText())) fx.set("fetchCheckpoint", checkpoint);
        int count = config.path("fxTwitterCount").asInt(0);
        int cap = count > 0 ? (limit > 0 ? Math.min(count, limit) : count) : limit;
        var primary = new HotspotFetchChannelDTO(channel.sourceKey(), channel.sourceName(), "rss", "",
                fx.toString(), channel.sourceTimezone());
        String reason;
        try {
            var result = fetchFeed(primary, cap);
            if (result.notModified() || !result.items().isEmpty()) return result;
            reason = "empty";
        } catch (HotspotFetchEvidenceException ex) {
            int status = ex.statusCode();
            if (status >= 400 && status < 500 && status != 404 && status != 408 && status != 429) throw ex;
            reason = "http_" + status;
        } catch (HotspotUpstreamRateLimitException ex) {
            reason = "http_429";
        } catch (BusinessException ex) {
            if (ex.getCodeInt() != Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode()
                    && ex.getCodeInt() != Code.HOTSPOT_SOURCE_PARSE_FAILED.getCode()) throw ex;
            reason = "fetch_or_parse_failed";
        }
        // 不复用 FxTwitter 的条件请求头；备用响应也不能覆盖下次请求的主地址和检查点。
        common.put("feedUrl", config.path("feedUrl").asText()).put("fxTwitterFeed", "rss");
        var secondary = new HotspotFetchChannelDTO(channel.sourceKey(), channel.sourceName(), "rss", "",
                common.toString(), channel.sourceTimezone(), channel.trustedPrivateNetworkOrigin(),
                channel.trustedProviderResponseTimeoutMillis(), channel.trustedProviderRequestTimeoutMillis());
        HotspotFetchResult result;
        try {
            result = fetchFeed(secondary, cap);
            if (result.items().isEmpty()) throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        } catch (HotspotFetchEvidenceException | HotspotUpstreamRateLimitException | BusinessException ex) {
            // 只记录两端的失败分类，不记录订阅账号、URL 或响应正文。
            String secondaryReason = ex instanceof HotspotFetchEvidenceException failure
                    ? "http_" + failure.statusCode() + "/" + XFeedRoute.accessIssue(failure)
                    : ex instanceof HotspotUpstreamRateLimitException ? "http_429" : "fetch_or_parse_failed";
            log.warn("X 订阅抓取失败，FxTwitter={}，RSSHub={}", reason, secondaryReason);
            throw ex;
        }
        var diagnostic = (ObjectNode) JsonPayloads.parseJson(result.diagnosticJson());
        diagnostic.remove(List.of("outputCheckpoint", "webSub", "redirectChain", "permanentRedirectUrl",
                "configuredRequestUrl", "finalRequestUrl"));
        diagnostic.put("resolvedFeedUrl", x.fxUrl()).put("failoverUsed", true).put("failoverReason", reason)
                .put("usedEndpoint", "rsshub:/" + x.rssHubRoute());
        return result.withDiagnosticJson(diagnostic.toString());
    }

    private HotspotFetchResult fetchFeed(HotspotFetchChannelDTO safeChannel, int limit) {
        FeedConfig config = feedConfig(safeChannel);
        HotspotConfiguredRequest request = HotspotConfiguredRequest.get(
                        config.endpointUrl(),
                        config.referer(),
                        config.headers()
                )
                .withTrustedProviderRuntime(
                        safeChannel.trustedPrivateNetworkOrigin(),
                        safeChannel.trustedProviderResponseTimeoutMillis(),
                        safeChannel.trustedProviderRequestTimeoutMillis()
                )
                .withMaxResponseBytes(config.maxResponseBytes())
                .withRuntimeHeaders(conditionalHeaders(config.fetchCheckpoint()));
        HotspotConfiguredRequest.Response response;
        boolean basicProfile = false;
        try {
            response = loadFeedResponse(request, config.fxTwitterFeed());
        } catch (HotspotFetchEvidenceException ex) {
            // FxTwitter can briefly return 404 for an existing public profile or its followers.
            if (ex.statusCode() != 404 || !List.of("profile", "followers").contains(config.fxTwitterFeed())) {
                throw ex;
            }
            basicProfile = "profile".equals(config.fxTwitterFeed()) && request.url().endsWith("?about_account=1");
            HotspotConfiguredRequest retry = basicProfile
                    ? HotspotConfiguredRequest.get(request.url().substring(0, request.url().indexOf('?')),
                            request.referer(), request.headers()).withMaxResponseBytes(request.maxResponseBytes())
                    : request;
            response = requestLoader.apply(retry);
        }
        if (response == null) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        if (response.notModified()) {
            return HotspotFetchResult.httpSuccess(
                    safeChannel,
                    List.of(),
                    "",
                    false,
                    diagnosticJson(response, config, false).toString(),
                    response
            );
        }
        if (response.payloadBytes() == 0L) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        if (config.fxTwitterCount() > 0) {
            limit = limit > 0 ? Math.min(limit, config.fxTwitterCount()) : config.fxTwitterCount();
        }
        if (!config.fxTwitterFeed().isEmpty() && !"rss".equals(config.fxTwitterFeed())) {
            var items = FxTwitterFeedParser.parse(config.fxTwitterFeed(), response.body(), config.sourceName(),
                    config.referer(), config.endpointUrl(), limit);
            ObjectNode diagnostic = diagnosticJson(response, config, false);
            if (basicProfile) {
                // Basic-profile validators and redirects do not describe the full profile.
                diagnostic.put("resolvedFeedUrl", config.endpointUrl());
                ObjectNode checkpoint = (ObjectNode) diagnostic.get("outputCheckpoint");
                checkpoint.put("resolvedFeedUrl", config.endpointUrl());
                checkpoint.remove(List.of("etag", "lastModified"));
            }
            diagnostic.put("feedParsed", true);
            diagnostic.putObject("feedParser").put("selectedEngine", "fxtwitter");
            return HotspotFetchResult.httpSuccess(safeChannel, items, "", false, diagnostic.toString(), response);
        }
        if ("custom-rss-validation".equals(safeChannel.sourceKey())
                && JsonPayloads.parseJson(safeChannel.rawConfigJson()).path("route").asText().startsWith(RssHubPublicFeed.FEED)) {
            List<String> discovered = RssHubPublicFeed.discover(response);
            if (discovered.size() > 1) {
                ObjectNode diagnostic = JsonPayloads.objectNode();
                var choices = diagnostic.putArray("feedChoices");
                discovered.forEach(choices::add);
                return HotspotFetchResult.httpSuccess(safeChannel, List.of(), "", false, diagnostic.toString(), response);
            }
            if (!discovered.isEmpty()) {
                var feed = JsonPayloads.objectNode().put("feedUrl", discovered.getFirst()).put("sourceName", config.sourceName());
                return fetchFeed(new HotspotFetchChannelDTO(safeChannel.sourceKey(), config.sourceName(), "rss", "",
                        feed.toString(), safeChannel.sourceTimezone(), "", 0, 0), limit);
            }
        }
        PreparedFeedPayload payload = prepareXmlFeedPayload(response);
        var parsed = RomeHotspotFeedParser.parsePrimaryDetails(
                payload.payloadBytes(), payload.contentType(), config.sourceName(), config.referer(),
                firstNotBlank(response.finalUrl(), config.endpointUrl()), limit);
        List<HotspotFetchedItem> items = parsed.items();
        ObjectNode diagnostic = diagnosticJson(response, config, payload.envelopeRepaired());
        diagnostic.putObject("feedParser").put("selectedEngine", "rome");
        diagnostic.set("feedMetadata", parsed.metadata());
        diagnostic.put("feedParsed", true);
        boolean partial = items.isEmpty() && config.fxTwitterFeed().isEmpty();
        return HotspotFetchResult.httpSuccess(
                safeChannel,
                items,
                partial ? HotspotChannelBlockedStageEnum.PARSE.getValue() : "",
                partial,
                diagnostic.toString(),
                response
        );
    }

    /** 公开时间线偶发空响应 HTTP 500。只对原请求补试一次，保留条件头和所有筛选条件。 */
    private HotspotConfiguredRequest.Response loadFeedResponse(HotspotConfiguredRequest request, String kind) {
        try {
            return requestLoader.apply(request);
        } catch (HotspotFetchEvidenceException ex) {
            if (ex.statusCode() != 500 || ex.evidencePayload().available()) throw ex;
            XFeedRoute route = XFeedRoute.fromFx(kind, request.url());
            if (route == null || !route.rssHubRoute().startsWith("/twitter/user/")) throw ex;
            return requestLoader.apply(request);
        }
    }

    private Map<String, String> conditionalHeaders(JsonNode checkpoint) {
        if (checkpoint == null || !checkpoint.isObject()) {
            return Map.of();
        }
        if (!FEED_PARSER_CHECKPOINT_REVISION.equals(checkpoint.path("parserRevision").asText(""))) {
            return Map.of();
        }
        LinkedHashMap<String, String> headers = new LinkedHashMap<>();
        putHeader(headers, "If-None-Match", checkpoint.path("etag").asText(""));
        putHeader(headers, "If-Modified-Since", checkpoint.path("lastModified").asText(""));
        return headers.isEmpty() ? Map.of() : Map.copyOf(headers);
    }

    private void putHeader(Map<String, String> headers, String name, String value) {
        String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
        if (!cleanValue.isBlank()) {
            headers.put(name, cleanValue);
        }
    }

    private ObjectNode diagnosticJson(
            HotspotConfiguredRequest.Response response,
            FeedConfig config,
            boolean feedEnvelopeRepaired
    ) {
        var diagnostic = JsonPayloads.objectNode();
        diagnostic.put("configuredRequestUrl", config.endpointUrl());
        diagnostic.put(
                "finalRequestUrl",
                JsonPayloads.blankDefault(response.finalUrl(), config.endpointUrl())
        );
        diagnostic.put("permanentRedirectUrl", response.permanentRedirectUrl());
        diagnostic.put("resolvedFeedUrl", config.endpointUrl());
        diagnostic.put("feedFormat", "xml-feed");
        diagnostic.put("feedEnvelopeRepaired", feedEnvelopeRepaired);
        diagnostic.put("statusCode", response.statusCode());
        diagnostic.put("notModified", response.notModified());
        diagnostic.put("payloadBytes", response.payloadBytes());
        diagnostic.put("durationMillis", response.durationMillis());
        diagnostic.put("sourceRevision", sourceRevision(response));
        diagnostic.set("redirectChain", JsonPayloads.toJsonNode(response.redirectChain()));
        diagnostic.set(
                "webSub",
                HotspotWebSubDiscovery.discover(
                        response,
                        config.endpointUrl()
                ).toJson()
        );
        ObjectNode checkpoint = outputCheckpoint(response, config.fetchCheckpoint());
        putCheckpoint(checkpoint, "resolvedFeedUrl", config.endpointUrl());
        diagnostic.set("outputCheckpoint", checkpoint);
        return diagnostic;
    }

    private ObjectNode outputCheckpoint(
            HotspotConfiguredRequest.Response response,
            JsonNode inputCheckpoint
    ) {
        ObjectNode checkpoint = inputCheckpoint != null && inputCheckpoint.isObject()
                ? (ObjectNode) inputCheckpoint.deepCopy()
                : JsonPayloads.objectNode();
        putCheckpoint(checkpoint, "etag", response.firstHeaderValue("ETag"));
        putCheckpoint(checkpoint, "lastModified", response.firstHeaderValue("Last-Modified"));
        putCheckpoint(checkpoint, "cacheControl", response.firstHeaderValue("Cache-Control"));
        putCheckpoint(checkpoint, "expires", response.firstHeaderValue("Expires"));
        putCheckpoint(checkpoint, "finalRequestUrl", response.finalUrl());
        checkpoint.put("parserRevision", FEED_PARSER_CHECKPOINT_REVISION);
        checkpoint.put("lastStatusCode", response.statusCode());
        checkpoint.put("lastNotModified", response.notModified());
        return checkpoint;
    }

    private void putCheckpoint(ObjectNode checkpoint, String field, String value) {
        String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
        if (!cleanValue.isBlank()) {
            checkpoint.put(field, cleanValue);
        }
    }

    private String sourceRevision(HotspotConfiguredRequest.Response response) {
        String etag = JsonPayloads.valueOrEmpty(response.firstHeaderValue("ETag")).strip();
        if (!etag.isBlank()) {
            return etag;
        }
        String lastModified = JsonPayloads.valueOrEmpty(response.firstHeaderValue("Last-Modified")).strip();
        if (!lastModified.isBlank()) {
            return lastModified;
        }
        return response.notModified() ? "not-modified" : HotspotPayloadDigest.shortSha256(response.body());
    }

    private PreparedFeedPayload prepareXmlFeedPayload(HotspotConfiguredRequest.Response response) {
        byte[] originalBytes = response.bodyBytes();
        String originalContentType = response.firstHeaderValue("Content-Type");
        String decoded = HotspotHttpBodyDecoder.decode(originalBytes, originalContentType);
        Matcher feedRoot = FEED_ROOT_PATTERN.matcher(decoded);
        Matcher sitemapRoot = SITEMAP_ROOT_PATTERN.matcher(decoded);
        int feedStart = feedRoot.find() ? feedRoot.start() : -1;
        int sitemapStart = sitemapRoot.find() ? sitemapRoot.start() : -1;
        if (sitemapStart >= 0 && (feedStart < 0 || sitemapStart < feedStart)) {
            throw unavailableFeed("响应为 Sitemap，不是 RSS、Atom 或 RDF Feed");
        }
        if (feedStart < 0) {
            Matcher firstElement = XML_ELEMENT_PATTERN.matcher(decoded);
            String rootName = firstElement.find() ? firstElement.group(1) : "";
            throw unavailableFeed(rootName.isBlank()
                    ? "响应不包含 RSS、Atom 或 RDF 根文档"
                    : "响应根节点 " + rootName + " 不是 RSS、Atom 或 RDF Feed");
        }

        String rootName = feedRoot.group(1);
        int feedEnd = closingRootEnd(decoded, rootName, feedRoot.end());
        if (feedEnd < 0) {
            throw unavailableFeed("响应缺少完整的 " + rootName + " 根文档");
        }
        String prefix = decoded.substring(0, feedStart);
        String suffix = decoded.substring(feedEnd);
        if (isLegalXmlBoundary(prefix) && isLegalXmlBoundary(suffix)) {
            return PreparedFeedPayload.original(originalBytes, originalContentType);
        }
        if (prefix.length() > MAX_FEED_ENVELOPE_NOISE_CHARS
                || suffix.length() > MAX_FEED_ENVELOPE_NOISE_CHARS
                || containsXmlElement(prefix)
                || containsXmlElement(suffix)) {
            throw unavailableFeed("响应包含不可安全修复的 Feed 包装内容");
        }
        return new PreparedFeedPayload(
                decoded.substring(feedStart, feedEnd).getBytes(StandardCharsets.UTF_8),
                "application/xml; charset=UTF-8",
                true
        );
    }

    private int closingRootEnd(String document, String rootName, int fromIndex) {
        Pattern closingPattern = Pattern.compile(
                "(?is)</\\s*" + Pattern.quote(rootName) + "\\s*>"
        );
        Matcher matcher = closingPattern.matcher(document);
        int end = -1;
        matcher.region(Math.max(0, fromIndex), document.length());
        while (matcher.find()) {
            end = matcher.end();
        }
        return end;
    }

    private boolean isLegalXmlBoundary(String value) {
        String boundary = JsonPayloads.valueOrEmpty(value);
        int cursor = 0;
        while (cursor < boundary.length()) {
            char current = boundary.charAt(cursor);
            if (current == '\uFEFF' || Character.isWhitespace(current)) {
                cursor++;
                continue;
            }
            if (boundary.startsWith("<?", cursor)) {
                int end = boundary.indexOf("?>", cursor + 2);
                if (end < 0) {
                    return false;
                }
                cursor = end + 2;
                continue;
            }
            if (boundary.startsWith("<!--", cursor)) {
                int end = boundary.indexOf("-->", cursor + 4);
                if (end < 0) {
                    return false;
                }
                String commentBody = boundary.substring(cursor + 4, end);
                if (commentBody.contains("--") || commentBody.endsWith("-")) {
                    return false;
                }
                cursor = end + 3;
                continue;
            }
            return false;
        }
        return true;
    }

    private boolean containsXmlElement(String value) {
        return XML_ELEMENT_PATTERN.matcher(JsonPayloads.valueOrEmpty(value)).find();
    }

    private BusinessException unavailableFeed(String detail) {
        return new BusinessException(
                Code.HOTSPOT_SOURCE_EMPTY_RESULT,
                "RSS 来源未提供可用 Feed：" + JsonPayloads.valueOrEmpty(detail).strip()
        );
    }

    private FeedConfig feedConfig(HotspotFetchChannelDTO channel) {
        JsonNode config = JsonPayloads.parseJson(channel.rawConfigJson());
        HotspotChannelConfigSecurityPolicy.assertSafePublicSourceConfig(config);
        String endpointUrl = config.path("feedUrl").asText("");
        if (endpointUrl.isBlank()) throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        JsonNode checkpoint = config.path("fetchCheckpoint");
        if (!endpointUrl.equals(checkpoint.path("resolvedFeedUrl").asText(""))) {
            checkpoint = JsonPayloads.objectNode();
        }
        Map<String, String> headers = new LinkedHashMap<>();
        config.path("headers").fields().forEachRemaining(field ->
                headers.put(field.getKey(), JsonPayloads.nodeText(field.getValue())));
        return new FeedConfig(
                endpointUrl,
                firstNotBlank(config.path("sourceName").asText(""), channel.sourceName(), channel.sourceKey()),
                firstNotBlank(config.path("referer").asText(""), channel.homeUrl(), endpointUrl),
                headers,
                Math.max(0, config.path("maxResponseBytes").asInt(0)),
                config.path("fxTwitterFeed").asText(""),
                config.path("fxTwitterCount").asInt(0),
                checkpoint
        );
    }

    private record FeedConfig(
            String endpointUrl,
            String sourceName,
            String referer,
            Map<String, String> headers,
            int maxResponseBytes,
            String fxTwitterFeed,
            int fxTwitterCount,
            JsonNode fetchCheckpoint
    ) {
    }

    private record PreparedFeedPayload(
            byte[] payloadBytes,
            String contentType,
            boolean envelopeRepaired
    ) {

        private PreparedFeedPayload {
            payloadBytes = payloadBytes == null ? new byte[0] : payloadBytes.clone();
            contentType = JsonPayloads.valueOrEmpty(contentType).strip();
        }

        private static PreparedFeedPayload original(byte[] payloadBytes, String contentType) {
            return new PreparedFeedPayload(payloadBytes, contentType, false);
        }

        @Override
        public byte[] payloadBytes() {
            return payloadBytes.clone();
        }
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value).strip();
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
