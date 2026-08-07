package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 版本化 feedparser HTTP Worker 客户端。
 */
@Component
public class HotspotFeedParserWorkerClient implements HotspotFeedParserWorker {

    /**
     * Java 与 Worker 共同遵守的请求协议版本。
     */
    static final String REQUEST_SCHEMA_VERSION = "pip-hotspot-feedparser-request-v1";
    /**
     * Java 与 Worker 共同遵守的响应协议版本。
     */
    static final String RESPONSE_SCHEMA_VERSION = "pip-hotspot-feedparser-response-v1";
    /**
     * Worker 固定解析路径，禁止从渠道配置覆盖。
     */
    private static final String PARSE_PATH = "/v1/parse";
    /**
     * 单次 Worker 请求允许携带的 Feed 最大字节数。
     */
    private static final int MAX_REQUEST_PAYLOAD_BYTES = 5 * 1024 * 1024;
    /**
     * 单次 Worker 响应最大字节数。
     */
    private static final int MAX_RESPONSE_BYTES = 5 * 1024 * 1024;
    /**
     * Worker 返回的单条正文最大保留字符数。
     */
    private static final int MAX_CONTENT_CHARS = 512 * 1024;
    /**
     * 热点列表摘要最大字符数，与 ROME 主解析保持一致。
     */
    private static final int MAX_SUMMARY_CHARS = 240;
    /**
     * Worker 错误摘要最大字符数。
     */
    private static final int MAX_ERROR_CHARS = 512;

    private final HotspotFeedParserWorkerProperties properties;
    private final HttpClient httpClient;
    private final Semaphore permits;
    private final Clock clock;
    private final AtomicReference<LocalDate> budgetDate;
    private final AtomicInteger dailyRequests = new AtomicInteger();

    @Autowired
    public HotspotFeedParserWorkerClient(HotspotFeedParserWorkerProperties properties) {
        this(properties, Clock.systemUTC());
    }

    HotspotFeedParserWorkerClient(
            HotspotFeedParserWorkerProperties properties,
            Clock clock
    ) {
        this.properties = properties == null ? new HotspotFeedParserWorkerProperties() : properties;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.permits = new Semaphore(positive(this.properties.getMaxConcurrentRequests(), 8), true);
        this.budgetDate = new AtomicReference<>(LocalDate.now(this.clock));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(positive(this.properties.getConnectTimeoutMillis(), 1000)))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public boolean available() {
        return properties.isEnabled() && workerUri() != null;
    }

    @Override
    public WorkerParseResult parse(WorkerParseRequest request) {
        WorkerParseRequest safeRequest = request == null
                ? new WorkerParseRequest("", "", "", "", "", 1, new byte[0])
                : request;
        if (!available()) {
            throw parseFailure("feedparser Worker 未启用或地址无效", null);
        }
        byte[] payload = safeRequest.payload();
        if (payload.length == 0 || payload.length > MAX_REQUEST_PAYLOAD_BYTES) {
            throw parseFailure("feedparser Worker 请求载荷为空或超过限制", null);
        }
        acquirePermit();
        try {
            consumeDailyBudget();
            byte[] requestBody = requestBody(safeRequest);
            HttpRequest.Builder builder = HttpRequest.newBuilder(workerUri())
                    .timeout(Duration.ofMillis(positive(properties.getResponseTimeoutMillis(), 5000)))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(requestBody));
            String authToken = JsonPayloads.text(properties.getAuthToken());
            if (!authToken.isBlank()) {
                builder.header("X-Pip-Worker-Token", authToken);
            }
            HttpResponse<InputStream> response = httpClient.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofInputStream()
            );
            byte[] responseBody;
            try (InputStream stream = response.body()) {
                responseBody = stream == null ? new byte[0] : stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            }
            if (responseBody.length > MAX_RESPONSE_BYTES) {
                throw parseFailure("feedparser Worker 响应超过限制", null);
            }
            if (response.statusCode() != 200) {
                throw parseFailure(
                        "feedparser Worker 返回异常状态，statusCode=" + response.statusCode()
                                + "，message=" + workerError(responseBody),
                        null
                );
            }
            return parseResponse(responseBody, safeRequest);
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw parseFailure("feedparser Worker 调用被中断", ex);
        } catch (Exception ex) {
            throw parseFailure("feedparser Worker 调用失败", ex);
        } finally {
            permits.release();
        }
    }

    private void acquirePermit() {
        try {
            boolean acquired = permits.tryAcquire(
                    positive(properties.getAcquireTimeoutMillis(), 100),
                    TimeUnit.MILLISECONDS
            );
            if (!acquired) {
                throw parseFailure("feedparser Worker 并发预算已满", null);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw parseFailure("等待 feedparser Worker 并发许可时被中断", ex);
        }
    }

    private synchronized void consumeDailyBudget() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (!today.equals(budgetDate.get())) {
            budgetDate.set(today);
            dailyRequests.set(0);
        }
        int budget = positive(properties.getDailyRequestBudget(), 10000);
        if (dailyRequests.incrementAndGet() > budget) {
            dailyRequests.decrementAndGet();
            throw parseFailure("feedparser Worker 当日兼容预算已耗尽", null);
        }
    }

    private byte[] requestBody(WorkerParseRequest request) {
        ObjectNode root = JsonPayloads.objectNode();
        root.put("schemaVersion", REQUEST_SCHEMA_VERSION);
        root.put("sourceKey", request.sourceKey());
        root.put("sourceName", request.sourceName());
        root.put("homeUrl", request.homeUrl());
        root.put("endpointUrl", request.endpointUrl());
        root.put("contentType", request.contentType());
        root.put("limit", request.limit());
        root.put("payloadBase64", Base64.getEncoder().encodeToString(request.payload()));
        return JsonPayloads.toJsonString(root).getBytes(StandardCharsets.UTF_8);
    }

    private WorkerParseResult parseResponse(
            byte[] responseBody,
            WorkerParseRequest request
    ) {
        JsonNode root = JsonPayloads.parseJson(new String(responseBody, StandardCharsets.UTF_8));
        if (root == null || !root.isObject()
                || !RESPONSE_SCHEMA_VERSION.equals(root.path("schemaVersion").asText(""))) {
            throw parseFailure("feedparser Worker 响应协议版本不匹配", null);
        }
        JsonNode itemNodes = root.path("items");
        if (!itemNodes.isArray()) {
            throw parseFailure("feedparser Worker 响应缺少 items 数组", null);
        }
        ArrayList<HotspotFetchedItem> items = new ArrayList<>();
        for (JsonNode node : itemNodes) {
            if (node == null || !node.isObject()
                    || (request.limit() > 0 && items.size() >= request.limit())) {
                break;
            }
            HotspotFetchedItem item = toItem(node, request);
            if (item != null) {
                items.add(item);
            }
        }
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("protocolVersion", RESPONSE_SCHEMA_VERSION);
        diagnostic.put("workerVersion", root.path("workerVersion").asText("unknown"));
        diagnostic.put("engine", root.path("engine").asText("feedparser"));
        diagnostic.put("engineVersion", root.path("engineVersion").asText("unknown"));
        diagnostic.put("bozo", root.path("bozo").asBoolean(false));
        diagnostic.put("bozoExceptionType", root.path("bozoExceptionType").asText(""));
        diagnostic.put("bozoExceptionMessage", limited(root.path("bozoExceptionMessage").asText(""), MAX_ERROR_CHARS));
        diagnostic.put("itemCount", items.size());
        return new WorkerParseResult(
                root.path("engineVersion").asText("unknown"),
                root.path("workerVersion").asText("unknown"),
                items,
                JsonPayloads.toJsonString(diagnostic)
        );
    }

    private HotspotFetchedItem toItem(
            JsonNode node,
            WorkerParseRequest request
    ) {
        String title = HotspotTextSanitizer.cleanFeedTitle(node.path("title").asText(""));
        if (title.isBlank()) {
            return null;
        }
        String url = HotspotUrlNormalizer.normalize(
                firstNotBlank(node.path("url").asText(""), node.path("externalId").asText("")),
                request.homeUrl(),
                request.endpointUrl()
        );
        String rawContent = limited(node.path("content").asText(""), MAX_CONTENT_CHARS);
        String contentType = JsonPayloads.text(node.path("contentType").asText(""));
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeFeedContent(
                rawContent,
                contentType.contains("html") ? "html" : "text",
                firstNotBlank(url, request.homeUrl(), request.endpointUrl())
        );
        List<HotspotSourceAuthorDTO> authors = authors(node.path("authors"), request);
        List<HotspotSourceMediaDTO> media = mergeMedia(
                media(node.path("media"), request),
                HotspotFeedHtmlMediaExtractor.extract(
                        rawContent,
                        firstNotBlank(url, request.homeUrl()),
                        request.endpointUrl()
                )
        );
        String imageUrl = HotspotUrlNormalizer.normalize(
                firstNotBlank(
                        node.path("imageUrl").asText(""),
                        media.stream()
                                .filter(item -> "image".equals(item.type()))
                                .map(HotspotSourceMediaDTO::sourceUrl)
                                .findFirst()
                                .orElse("")
                ),
                request.homeUrl(),
                request.endpointUrl()
        );
        String publishedAt = HotspotPublishedAtParser.parsePublishedAt(node.path("publishedAt").asText(""));
        String updatedAt = HotspotPublishedAtParser.parsePublishedAt(node.path("sourceUpdatedAt").asText(""));
        String author = authors.stream()
                .map(HotspotSourceAuthorDTO::name)
                .filter(value -> !value.isBlank())
                .findFirst()
                .orElse(HotspotTextSanitizer.cleanHtmlText(node.path("author").asText("")));
        HotspotFetchedItem item = HotspotFetchedItem.sourceItem(
                title,
                request.sourceName(),
                url,
                imageUrl,
                0D,
                limited(HotspotTextSanitizer.cleanHtmlText(firstNotBlank(
                        node.path("description").asText(""),
                        rawContent,
                        title
                )), MAX_SUMMARY_CHARS),
                firstNotBlank(publishedAt, updatedAt),
                firstNotBlank(node.path("externalId").asText(""), url),
                0,
                "",
                "{}",
                author,
                "",
                HotspotPayloadDigest.shortSha256(JsonPayloads.toJsonString(node))
        ).withSourceMetadata(authors, media);
        return item.withContent(content.format(), content.body(), updatedAt);
    }

    private List<HotspotSourceAuthorDTO> authors(
            JsonNode nodes,
            WorkerParseRequest request
    ) {
        if (!(nodes instanceof ArrayNode arrayNode)) {
            return List.of();
        }
        Map<String, HotspotSourceAuthorDTO> result = new LinkedHashMap<>();
        for (JsonNode node : arrayNode) {
            HotspotSourceAuthorDTO author = new HotspotSourceAuthorDTO(
                    HotspotTextSanitizer.cleanHtmlText(node.path("name").asText("")),
                    HotspotUrlNormalizer.normalize(
                            node.path("url").asText(""),
                            request.homeUrl(),
                            request.endpointUrl()
                    ),
                    HotspotUrlNormalizer.normalize(
                            node.path("avatarUrl").asText(""),
                            request.homeUrl(),
                            request.endpointUrl()
                    )
            );
            if (author.name().isBlank() && author.url().isBlank() && author.avatarUrl().isBlank()) {
                continue;
            }
            result.putIfAbsent(author.name() + "\n" + author.url() + "\n" + author.avatarUrl(), author);
        }
        return List.copyOf(result.values());
    }

    private List<HotspotSourceMediaDTO> media(
            JsonNode nodes,
            WorkerParseRequest request
    ) {
        if (!(nodes instanceof ArrayNode arrayNode)) {
            return List.of();
        }
        Map<String, HotspotSourceMediaDTO> result = new LinkedHashMap<>();
        for (JsonNode node : arrayNode) {
            String sourceUrl = HotspotUrlNormalizer.normalize(
                    node.path("sourceUrl").asText(""),
                    request.homeUrl(),
                    request.endpointUrl()
            );
            if (sourceUrl.isBlank()) {
                continue;
            }
            HotspotSourceMediaDTO value = new HotspotSourceMediaDTO(
                    normalizedMediaType(node.path("type").asText("")),
                    sourceUrl,
                    JsonPayloads.blankDefault(node.path("source").asText(""), "feedparser"),
                    JsonPayloads.text(node.path("mimeType").asText("")),
                    HotspotTextSanitizer.cleanHtmlText(node.path("title").asText("")),
                    Math.max(0L, node.path("sizeBytes").asLong(0L)),
                    Math.max(0L, node.path("durationSeconds").asLong(0L)),
                    Math.max(0, node.path("width").asInt(0)),
                    Math.max(0, node.path("height").asInt(0))
            );
            result.putIfAbsent(value.type() + "\n" + value.sourceUrl(), value);
        }
        return List.copyOf(result.values());
    }

    private String normalizedMediaType(String value) {
        String normalized = JsonPayloads.text(value).toLowerCase(Locale.ROOT);
        return List.of("image", "video", "audio", "file").contains(normalized)
                ? normalized
                : "file";
    }

    private List<HotspotSourceMediaDTO> mergeMedia(
            List<HotspotSourceMediaDTO> first,
            List<HotspotSourceMediaDTO> second
    ) {
        Map<String, HotspotSourceMediaDTO> result = new LinkedHashMap<>();
        for (HotspotSourceMediaDTO media : first == null ? List.<HotspotSourceMediaDTO>of() : first) {
            addMedia(result, media);
        }
        for (HotspotSourceMediaDTO media : second == null ? List.<HotspotSourceMediaDTO>of() : second) {
            addMedia(result, media);
        }
        return List.copyOf(result.values());
    }

    private void addMedia(
            Map<String, HotspotSourceMediaDTO> result,
            HotspotSourceMediaDTO media
    ) {
        if (media == null || media.sourceUrl().isBlank()) {
            return;
        }
        result.putIfAbsent(media.type() + "\n" + media.sourceUrl(), media);
    }

    private URI workerUri() {
        try {
            String baseUrl = JsonPayloads.text(properties.getBaseUrl());
            if (baseUrl.isBlank()) {
                return null;
            }
            URI base = URI.create(baseUrl.endsWith("/") ? baseUrl : baseUrl + "/");
            String scheme = JsonPayloads.text(base.getScheme()).toLowerCase(Locale.ROOT);
            if (!List.of("http", "https").contains(scheme) || JsonPayloads.text(base.getHost()).isBlank()) {
                return null;
            }
            return base.resolve(PARSE_PATH.substring(1));
        } catch (Exception ignored) {
            return null;
        }
    }

    private String workerError(byte[] responseBody) {
        String text = responseBody == null
                ? ""
                : new String(responseBody, StandardCharsets.UTF_8);
        JsonNode root = JsonPayloads.parseJson(text);
        String detail = root == null ? "" : firstNotBlank(
                root.path("detail").asText(""),
                root.path("message").asText("")
        );
        return limited(detail, MAX_ERROR_CHARS);
    }

    private BusinessException parseFailure(String message, Throwable cause) {
        return cause == null
                ? new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, message)
                : new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, message, cause);
    }

    private int positive(int value, int fallback) {
        return value > 0 ? value : fallback;
    }

    private String limited(String value, int maxLength) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        return text.length() <= maxLength ? text : text.substring(0, maxLength).strip();
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
