package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotChannelBlockedStageEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * RSS / Atom 公开 Feed 热点 adapter。
 */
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
    private final HotspotFeedParsingClient feedParsingClient;

    private FeedHotspotAdapter(
            Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader,
            HotspotFeedParsingClient feedParsingClient
    ) {
        this.requestLoader = requestLoader;
        this.feedParsingClient = feedParsingClient == null
                ? HotspotFeedParsingClient.localDefault()
                : feedParsingClient;
    }

    /**
     * 创建自包含 Feed adapter，用于配置化 Feed 解析和测试。
     *
     * @param bodyLoader 响应体加载函数
     * @return Feed adapter
     */
    public static FeedHotspotAdapter withBodyLoader(BiFunction<String, String, String> bodyLoader) {
        return withBodyLoader(bodyLoader, HotspotFeedParsingClient.localDefault());
    }

    /**
     * 创建带指定双引擎解析编排的自包含 Feed adapter。
     *
     * @param bodyLoader         响应体加载函数
     * @param feedParsingClient Feed 解析编排
     * @return Feed adapter
     */
    static FeedHotspotAdapter withBodyLoader(
            BiFunction<String, String, String> bodyLoader,
            HotspotFeedParsingClient feedParsingClient
    ) {
        return withRequestLoader(request -> new HotspotConfiguredRequest.Response(
                bodyLoader.apply(request.url(), request.referer()),
                java.util.Map.of(),
                request.url()
        ), feedParsingClient);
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
        return withRequestLoader(requestLoader, HotspotFeedParsingClient.localDefault());
    }

    /**
     * 创建带双引擎 Feed 解析编排的 adapter。
     *
     * @param requestLoader      完整请求加载函数
     * @param feedParsingClient Feed 解析编排
     * @return Feed adapter
     */
    static FeedHotspotAdapter withRequestLoader(
            Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader,
            HotspotFeedParsingClient feedParsingClient
    ) {
        return new FeedHotspotAdapter(requestLoader, feedParsingClient);
    }

    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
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
            response = requestLoader.apply(request);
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
        if (config.fxTwitterFeed().isEmpty() && !response.notModified() && looksLikeHtml(response)) {
            List<String> feedCandidates = discoverFeedUrls(response, config);
            if (feedCandidates.isEmpty()) {
                throw unavailableFeed("页面未发现 RSS、Atom 或 JSON Feed");
            }
            RuntimeException lastFailure = unavailableFeed("页面声明的 Feed 均不可用");
            for (String discoveredFeedUrl : feedCandidates) {
                try {
                    Map<String, String> discoveredHeaders = discoveredFeedUrl.equals(
                            config.fetchCheckpoint().path("resolvedFeedUrl").asText(""))
                            ? conditionalHeaders(config.fetchCheckpoint()) : Map.of();
                    HotspotConfiguredRequest.Response candidate = requestLoader.apply(
                            HotspotConfiguredRequest.get(discoveredFeedUrl, config.referer(), config.headers())
                            .withTrustedProviderRuntime(
                                    safeChannel.trustedPrivateNetworkOrigin(),
                                    safeChannel.trustedProviderResponseTimeoutMillis(),
                                    safeChannel.trustedProviderRequestTimeoutMillis()
                            )
                            .withMaxResponseBytes(config.maxResponseBytes())
                            .withRuntimeHeaders(discoveredHeaders)
                    );
                    if (candidate == null) throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
                    if (!candidate.notModified() && looksLikeHtml(candidate)) {
                        throw unavailableFeed("自动发现地址仍返回 HTML");
                    }
                    return parseResponse(safeChannel, config, candidate, discoveredFeedUrl, feedCandidates, limit, false);
                } catch (RuntimeException ex) {
                    lastFailure = ex;
                }
            }
            throw lastFailure;
        }
        return parseResponse(safeChannel, config, response, "", List.of(), limit, basicProfile);
    }

    private HotspotFetchResult parseResponse(HotspotFetchChannelDTO safeChannel, FeedConfig config,
            HotspotConfiguredRequest.Response response, String discoveredFeedUrl, List<String> feedCandidates, int limit,
            boolean basicProfile) {
        if (response.notModified()) {
            return HotspotFetchResult.httpSuccess(
                    safeChannel,
                    List.of(),
                    "",
                    false,
                    diagnosticJson(response, config, discoveredFeedUrl, false),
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
            ObjectNode diagnostic = (ObjectNode) JsonPayloads.parseJson(diagnosticJson(response, config, "", false));
            if (basicProfile) {
                // Basic-profile validators and redirects do not describe the full profile.
                diagnostic.put("resolvedFeedUrl", config.configuredEndpointUrl());
                ObjectNode checkpoint = (ObjectNode) diagnostic.get("outputCheckpoint");
                checkpoint.put("resolvedFeedUrl", config.configuredEndpointUrl());
                checkpoint.remove(List.of("etag", "lastModified"));
            }
            diagnostic.put("feedParsed", true);
            diagnostic.putObject("feedParser").put("selectedEngine", "fxtwitter");
            return HotspotFetchResult.httpSuccess(safeChannel, items, "", false, diagnostic.toString(), response);
        }
        boolean jsonFeed = looksLikeJsonFeed(response);
        if (!jsonFeed) {
            rejectNonFeedJson(response);
        }
        PreparedFeedPayload preparedPayload = jsonFeed
                ? PreparedFeedPayload.original(
                response.bodyBytes(),
                response.firstHeaderValue("Content-Type")
        )
                : prepareXmlFeedPayload(response);
        HotspotFeedParsingClient.ParseResult parsed = jsonFeed
                ? new HotspotFeedParsingClient.ParseResult(
                JsonFeedHotspotParser.parse(
                preparedPayload.payloadBytes(),
                preparedPayload.contentType(),
                config.sourceName(),
                config.referer(),
                effectiveEndpointUrl(config, response, discoveredFeedUrl),
                limit
                ),
                "{\"primaryEngine\":\"json-feed\",\"selectedEngine\":\"json-feed\"}"
        )
                : feedParsingClient.parse(
                safeChannel,
                preparedPayload.payloadBytes(),
                preparedPayload.contentType(),
                config.sourceName(),
                config.referer(),
                effectiveEndpointUrl(config, response, discoveredFeedUrl),
                limit
        );
        List<HotspotFetchedItem> items = parsed.items();
        String diagnosticJson = withParserDiagnostic(
                diagnosticJson(
                        response,
                        config,
                        discoveredFeedUrl,
                        preparedPayload.envelopeRepaired()
                ),
                parsed.diagnosticJson()
        );
        ObjectNode diagnostic = (ObjectNode) JsonPayloads.parseJson(diagnosticJson);
        diagnostic.set("feedCandidates", JsonPayloads.toJsonNode(feedCandidates));
        diagnostic.set("feedMetadata", parsed.metadata() != null ? parsed.metadata() : feedMetadata(preparedPayload, jsonFeed,
                effectiveEndpointUrl(config, response, discoveredFeedUrl)));
        diagnostic.put("feedParsed", true);
        diagnosticJson = diagnostic.toString();
        boolean partial = items.isEmpty() && config.fxTwitterFeed().isEmpty();
        return HotspotFetchResult.httpSuccess(
                safeChannel,
                items,
                partial ? HotspotChannelBlockedStageEnum.PARSE.getValue() : "",
                partial,
                diagnosticJson,
                response
        );
    }

    private String withParserDiagnostic(String diagnosticJson, String parserDiagnosticJson) {
        JsonNode source = JsonPayloads.parseJson(diagnosticJson);
        ObjectNode diagnostic = source instanceof ObjectNode objectNode
                ? objectNode
                : JsonPayloads.objectNode();
        JsonNode parserDiagnostic = JsonPayloads.parseJson(parserDiagnosticJson);
        diagnostic.set(
                "feedParser",
                parserDiagnostic == null ? JsonPayloads.objectNode() : parserDiagnostic
        );
        return JsonPayloads.toJsonString(diagnostic);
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

    private String diagnosticJson(
            HotspotConfiguredRequest.Response response,
            FeedConfig config,
            String discoveredFeedUrl,
            boolean feedEnvelopeRepaired
    ) {
        var diagnostic = JsonPayloads.objectNode();
        diagnostic.put("configuredRequestUrl", config.configuredEndpointUrl());
        diagnostic.put(
                "finalRequestUrl",
                JsonPayloads.blankDefault(response.finalUrl(), config.endpointUrl())
        );
        diagnostic.put("permanentRedirectUrl", response.permanentRedirectUrl());
        diagnostic.put("resolvedFeedUrl", stableResolvedFeedUrl(config, response, discoveredFeedUrl));
        diagnostic.put("htmlDiscovered", !JsonPayloads.valueOrEmpty(discoveredFeedUrl).isBlank());
        diagnostic.put("feedFormat", looksLikeJsonFeed(response) ? "json-feed" : "xml-feed");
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
                        stableResolvedFeedUrl(config, response, discoveredFeedUrl)
                ).toJson()
        );
        ObjectNode checkpoint = outputCheckpoint(response, config.fetchCheckpoint());
        putCheckpoint(checkpoint, "resolvedFeedUrl", stableResolvedFeedUrl(config, response, discoveredFeedUrl));
        diagnostic.set("outputCheckpoint", checkpoint);
        return JsonPayloads.toJsonString(diagnostic);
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

    private boolean looksLikeHtml(HotspotConfiguredRequest.Response response) {
        String body = JsonPayloads.valueOrEmpty(response.body());
        Matcher feedRoot = FEED_ROOT_PATTERN.matcher(body);
        if (feedRoot.find() && isLegalXmlBoundary(body.substring(0, feedRoot.start()))) {
            return false;
        }
        String contentType = JsonPayloads.valueOrEmpty(response.firstHeaderValue("Content-Type"))
                .toLowerCase();
        if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
            return true;
        }
        String lead = body.stripLeading().toLowerCase();
        return lead.startsWith("<!doctype html") || lead.startsWith("<html");
    }

    private boolean looksLikeJsonFeed(HotspotConfiguredRequest.Response response) {
        String contentType = JsonPayloads.valueOrEmpty(response.firstHeaderValue("Content-Type"))
                .toLowerCase();
        if (contentType.contains("application/feed+json")) {
            return true;
        }
        String lead = JsonPayloads.valueOrEmpty(response.body()).stripLeading();
        if (!lead.startsWith("{")) {
            return false;
        }
        JsonNode root = JsonPayloads.parseJson(lead);
        return root.isObject()
                && JsonPayloads.valueOrEmpty(root.path("version").asText(""))
                .startsWith("https://jsonfeed.org/version/");
    }

    private void rejectNonFeedJson(HotspotConfiguredRequest.Response response) {
        String lead = JsonPayloads.valueOrEmpty(response == null ? "" : response.body()).stripLeading();
        if (!lead.startsWith("{") && !lead.startsWith("[")) {
            return;
        }
        JsonNode root = JsonPayloads.parseJson(lead);
        if (root == null) {
            return;
        }
        int businessStatus = firstPositiveInt(
                root.path("code").asInt(0),
                root.path("statusCode").asInt(0),
                root.path("status").asInt(0)
        );
        String message = firstNotBlank(
                root.path("msg").asText(""),
                root.path("message").asText(""),
                root.path("error").asText("")
        );
        StringBuilder detail = new StringBuilder("热点来源返回非 Feed JSON");
        if (businessStatus > 0) {
            detail.append("，business_status=").append(businessStatus);
        }
        if (!message.isBlank()) {
            detail.append("，message=").append(message);
        }
        throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT, detail.toString());
    }

    /**
     * 恢复被少量插件调试输出包裹的 Feed 根文档。恢复必须同时满足根节点、完整闭合、边界大小和无包装元素约束。
     */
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

    private int firstPositiveInt(int... values) {
        if (values == null) {
            return 0;
        }
        for (int value : values) {
            if (value > 0) {
                return value;
            }
        }
        return 0;
    }

    private BusinessException unavailableFeed(String detail) {
        return new BusinessException(
                Code.HOTSPOT_SOURCE_EMPTY_RESULT,
                "RSS 来源未提供可用 Feed：" + JsonPayloads.valueOrEmpty(detail).strip()
        );
    }

    private List<String> discoverFeedUrls(HotspotConfiguredRequest.Response response, FeedConfig config) {
        String baseUrl = JsonPayloads.blankDefault(response.finalUrl(), config.endpointUrl());
        Document document = Jsoup.parse(response.body(), baseUrl);
        java.util.LinkedHashSet<String> candidates = new java.util.LinkedHashSet<>();
        for (Element link : document.select("link[rel~=(?i)alternate][href]")) {
            String type = JsonPayloads.valueOrEmpty(link.attr("type")).strip().toLowerCase();
            if (!List.of(
                    "application/rss+xml",
                    "application/atom+xml",
                    "application/rdf+xml",
                    "application/feed+json",
                    "application/json"
            ).contains(type)) {
                continue;
            }
            String href = JsonPayloads.valueOrEmpty(link.absUrl("href")).strip();
            if (HotspotUrlNormalizer.looksAbsoluteUrl(href)) {
                candidates.add(href);
                if (candidates.size() >= 8) break;
            }
        }
        return List.copyOf(candidates);
    }

    private ObjectNode feedMetadata(PreparedFeedPayload payload, boolean jsonFeed, String baseUrl) {
        ObjectNode metadata = JsonPayloads.objectNode();
        String body = HotspotHttpBodyDecoder.decode(payload.payloadBytes(), payload.contentType());
        if (jsonFeed) {
            JsonNode root = JsonPayloads.parseJson(body);
            metadata.put("title", HotspotTextSanitizer.cleanHtmlText(root.path("title").asText("")));
            metadata.put("description", HotspotTextSanitizer.summary(root.path("description").asText(""), 1000));
            metadata.put("homeUrl", feedMetadataUrl(root.path("home_page_url").asText(""), baseUrl));
            metadata.put("iconUrl", feedMetadataUrl(
                    firstNotBlank(root.path("icon").asText(""), root.path("favicon").asText("")), baseUrl));
        } else {
            Document document = Jsoup.parse(body, baseUrl, org.jsoup.parser.Parser.xmlParser());
            Element root = document.selectFirst("channel");
            if (root == null) root = document.selectFirst("feed");
            if (root == null) return metadata;
            metadata.put("title", HotspotTextSanitizer.cleanHtmlText(root.children().select("title").text()));
            metadata.put("description", HotspotTextSanitizer.summary(root.children().select("description, subtitle").text(), 1000));
            Element link = root.children().select("link:not([rel]), link[rel=alternate]").first();
            metadata.put("homeUrl", link == null ? "" : feedMetadataUrl(
                    firstNotBlank(link.attr("href"), link.text()), baseUrl));
            metadata.put("iconUrl", feedMetadataUrl(
                    firstNotBlank(root.children().select("image").select("url").text(),
                            root.children().select("icon, logo").text()), baseUrl));
        }
        return metadata;
    }

    private String feedMetadataUrl(String value, String baseUrl) {
        String url = HotspotUrlNormalizer.normalize(value, baseUrl, baseUrl);
        try {
            java.net.URI uri = java.net.URI.create(url);
            return HotspotUrlNormalizer.looksAbsoluteUrl(url) && uri.getHost() != null && uri.getUserInfo() == null ? url : "";
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }

    private String effectiveEndpointUrl(
            FeedConfig config,
            HotspotConfiguredRequest.Response response,
            String discoveredFeedUrl
    ) {
        return firstNotBlank(
                discoveredFeedUrl,
                response == null ? "" : response.finalUrl(),
                config.endpointUrl()
        );
    }

    private String stableResolvedFeedUrl(
            FeedConfig config,
            HotspotConfiguredRequest.Response response,
            String discoveredFeedUrl
    ) {
        return firstNotBlank(
                discoveredFeedUrl,
                response == null ? "" : response.permanentRedirectUrl(),
                config.endpointUrl(),
                config.configuredEndpointUrl()
        );
    }

    private FeedConfig feedConfig(HotspotFetchChannelDTO channel) {
        JsonNode config = JsonPayloads.parseJson(channel.rawConfigJson());
        String configuredEndpointUrl = HotspotConfiguredEndpointResolver.resolveFeedEndpointUrl(config, channel.homeUrl());
        JsonNode checkpoint = config.path("fetchCheckpoint");
        String checkpointFeedUrl = JsonPayloads.valueOrEmpty(checkpoint.path("resolvedFeedUrl").asText("")).strip();
        String endpointUrl = HotspotUrlNormalizer.looksAbsoluteUrl(checkpointFeedUrl)
                ? checkpointFeedUrl
                : configuredEndpointUrl;
        HotspotSourceConfigContext sourceContext = HotspotSourceConfigContext.from(channel, config, configuredEndpointUrl);
        return new FeedConfig(
                configuredEndpointUrl,
                endpointUrl,
                sourceContext.sourceName(),
                sourceContext.referer(),
                HotspotConfiguredPayloadReader.stringMapField(config, "headers"),
                Math.max(0, config.path("maxResponseBytes").asInt(0)),
                config.path("fxTwitterFeed").asText(""),
                config.path("fxTwitterCount").asInt(0),
                checkpoint
        );
    }

    private record FeedConfig(
            String configuredEndpointUrl,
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
