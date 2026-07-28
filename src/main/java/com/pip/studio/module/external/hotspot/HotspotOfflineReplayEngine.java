package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BaseException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 热点完全离线回放引擎，只消费传入字节，不允许访问外部网络。
 */
@Component
public class HotspotOfflineReplayEngine {

    /**
     * 回放单次最大条目数。
     */
    private static final int MAX_REPLAY_ITEMS = 100;
    /**
     * 当前标准解析器版本名称。
     */
    public static final String PARSER_CURRENT = "current";
    /**
     * Feed 旧 DOM 解析器版本名称，只用于差分测试。
     */
    public static final String PARSER_LEGACY = "legacy";
    /**
     * Adapter 标准条目证据格式。
     */
    public static final String STANDARD_ADAPTER_REPLAY = "standard-items-v1";

    /**
     * 对固定字节执行完全离线回放。
     *
     * @param request 回放请求
     * @return 回放结果
     */
    public ReplayResult replay(ReplayRequest request) {
        ReplayRequest safeRequest = request == null ? ReplayRequest.empty() : request;
        try {
            List<HotspotFetchedItem> items = switch (safeRequest.collectMode()) {
                case "rss" -> replayFeed(safeRequest);
                case "json" -> replayJson(safeRequest);
                case "html" -> replayHtml(safeRequest);
                case "adapter" -> replayAdapter(safeRequest);
                default -> throw new IllegalArgumentException(
                        "不支持的离线回放模式：" + safeRequest.collectMode()
                );
            };
            ObjectNode diagnostic = JsonPayloads.objectNode();
            diagnostic.put("offline", true);
            diagnostic.put("networkAccessed", false);
            diagnostic.put("collectMode", safeRequest.collectMode());
            diagnostic.put("parserVersion", safeRequest.parserVersion());
            diagnostic.put("itemCount", items.size());
            diagnostic.put("payloadBytes", safeRequest.payloadBytes().length);
            return new ReplayResult(
                    true,
                    safeRequest.collectMode(),
                    safeRequest.parserVersion(),
                    items,
                    JsonPayloads.toJsonString(diagnostic),
                    0,
                    "",
                    false
            );
        } catch (Exception ex) {
            int code = ex instanceof BaseException baseException && baseException.getCodeInt() != null
                    ? baseException.getCodeInt()
                    : Code.HOTSPOT_SOURCE_PARSE_FAILED.getCode();
            ObjectNode diagnostic = JsonPayloads.objectNode();
            diagnostic.put("offline", true);
            diagnostic.put("networkAccessed", false);
            diagnostic.put("collectMode", safeRequest.collectMode());
            diagnostic.put("parserVersion", safeRequest.parserVersion());
            diagnostic.put("payloadBytes", safeRequest.payloadBytes().length);
            diagnostic.put("failed", true);
            return new ReplayResult(
                    false,
                    safeRequest.collectMode(),
                    safeRequest.parserVersion(),
                    List.of(),
                    JsonPayloads.toJsonString(diagnostic),
                    code,
                    JsonPayloads.blankDefault(ex.getMessage(), Code.HOTSPOT_SOURCE_PARSE_FAILED.getMessage()),
                    false
            );
        }
    }

    /**
     * 比较两次离线回放的字段和诊断差异。
     *
     * @param baseline 基线结果
     * @param candidate 候选结果
     * @return 差分结果
     */
    public ReplayDiff diff(ReplayResult baseline, ReplayResult candidate) {
        ReplayResult left = baseline == null ? ReplayResult.empty() : baseline;
        ReplayResult right = candidate == null ? ReplayResult.empty() : candidate;
        ArrayList<FieldDifference> differences = new ArrayList<>();
        int maxItems = Math.max(left.items().size(), right.items().size());
        for (int index = 0; index < maxItems; index++) {
            HotspotFetchedItem leftItem = index < left.items().size() ? left.items().get(index) : null;
            HotspotFetchedItem rightItem = index < right.items().size() ? right.items().get(index) : null;
            compareField(differences, index, "title", value(leftItem == null ? null : leftItem.title()), value(rightItem == null ? null : rightItem.title()));
            compareField(differences, index, "url", value(leftItem == null ? null : leftItem.url()), value(rightItem == null ? null : rightItem.url()));
            compareField(differences, index, "externalId", value(leftItem == null ? null : leftItem.externalId()), value(rightItem == null ? null : rightItem.externalId()));
            compareField(differences, index, "publishedAt", value(leftItem == null ? null : leftItem.publishedAt()), value(rightItem == null ? null : rightItem.publishedAt()));
            compareField(differences, index, "imageUrl", value(leftItem == null ? null : leftItem.imageUrl()), value(rightItem == null ? null : rightItem.imageUrl()));
            compareField(differences, index, "author", value(leftItem == null ? null : leftItem.author()), value(rightItem == null ? null : rightItem.author()));
            compareField(differences, index, "contentFormat", value(leftItem == null ? null : leftItem.contentFormat()), value(rightItem == null ? null : rightItem.contentFormat()));
        }
        boolean diagnosticChanged = !value(left.diagnosticJson()).equals(value(right.diagnosticJson()));
        return new ReplayDiff(
                left.items().size(),
                right.items().size(),
                List.copyOf(differences),
                diagnosticChanged,
                left.diagnosticJson(),
                right.diagnosticJson()
        );
    }

    private List<HotspotFetchedItem> replayFeed(ReplayRequest request) {
        if (PARSER_LEGACY.equals(request.parserVersion())) {
            String xml = HotspotHttpBodyDecoder.decode(request.payloadBytes(), request.contentType());
            return HotspotFeedParser.parseLegacy(
                    xml,
                    request.sourceName(),
                    request.homeUrl(),
                    request.endpointUrl(),
                    request.limit()
            );
        }
        HotspotFetchChannelDTO channel = channel(request, "rss");
        HotspotConfiguredRequest.Response response = response(request);
        return FeedHotspotAdapter.withRequestLoader(ignored -> response)
                .fetch(channel, request.limit())
                .items();
    }

    private List<HotspotFetchedItem> replayJson(ReplayRequest request) {
        HotspotFetchChannelDTO channel = channel(request, "json");
        HotspotConfiguredRequest.Response response = response(request);
        return JsonApiHotspotAdapter.withResponseLoader(ignored -> response)
                .fetch(channel, request.limit())
                .items();
    }

    private List<HotspotFetchedItem> replayHtml(ReplayRequest request) {
        HotspotFetchChannelDTO channel = channel(request, "html");
        String body = HotspotHttpBodyDecoder.decode(request.payloadBytes(), request.contentType());
        return HtmlHotspotAdapter.withBodyLoader((ignoredUrl, ignoredReferer) -> body)
                .fetch(channel, request.limit())
                .items();
    }

    private List<HotspotFetchedItem> replayAdapter(ReplayRequest request) {
        if (!STANDARD_ADAPTER_REPLAY.equals(request.adapterCode())) {
            throw new IllegalArgumentException("adapter 离线回放需要已登记解析器，当前仅支持 standard-items-v1");
        }
        JsonNode root = JsonPayloads.parseJson(new String(request.payloadBytes(), StandardCharsets.UTF_8));
        JsonNode rows = root == null ? null : root.path("items");
        if (rows == null || !rows.isArray()) {
            throw new IllegalArgumentException("adapter 标准证据必须包含 items 数组");
        }
        ArrayList<HotspotFetchedItem> items = new ArrayList<>();
        for (JsonNode row : rows) {
            if (row == null || !row.isObject() || items.size() >= request.limit()) {
                break;
            }
            String title = text(row, "title");
            if (title.isBlank()) {
                continue;
            }
            HotspotFetchedItem item = HotspotFetchedItem.sourceItem(
                    title,
                    request.sourceName(),
                    text(row, "url"),
                    text(row, "imageUrl"),
                    row.path("hot").asDouble(0D),
                    firstNotBlank(text(row, "description"), title),
                    text(row, "publishedAt"),
                    firstNotBlank(text(row, "externalId"), text(row, "url")),
                    row.path("rankNo").asInt(0),
                    text(row, "rawHeatText"),
                    row.path("metricJson").isObject()
                            ? JsonPayloads.toJsonString(row.path("metricJson"))
                            : "{}",
                    text(row, "author"),
                    text(row, "mobileUrl"),
                    HotspotPayloadDigest.shortSha256(JsonPayloads.toJsonString(row))
            );
            items.add(item.withContent(
                    text(row, "contentFormat"),
                    text(row, "contentBody"),
                    text(row, "sourceUpdatedAt")
            ));
        }
        return items;
    }

    private HotspotFetchChannelDTO channel(ReplayRequest request, String collectMode) {
        String rawConfigJson = replayConfig(request, collectMode);
        return new HotspotFetchChannelDTO(
                request.sourceKey(),
                request.sourceName(),
                collectMode,
                request.homeUrl(),
                rawConfigJson,
                request.sourceTimezone()
        );
    }

    private String replayConfig(ReplayRequest request, String collectMode) {
        JsonNode parsed = JsonPayloads.parseJson(request.rawConfigJson());
        ObjectNode config = parsed instanceof ObjectNode objectNode
                ? objectNode.deepCopy()
                : JsonPayloads.objectNode();
        putIfBlank(config, "sourceName", request.sourceName());
        switch (collectMode) {
            case "rss" -> putIfBlank(config, "feedUrl", request.endpointUrl());
            case "json" -> putIfBlank(config, "apiUrl", request.endpointUrl());
            case "html" -> putIfBlank(config, "pageUrl", request.endpointUrl());
            default -> {
            }
        }
        return JsonPayloads.toJsonString(config);
    }

    private void putIfBlank(ObjectNode config, String field, String value) {
        if (config == null || !JsonPayloads.textField(config, field).isBlank()) {
            return;
        }
        config.put(field, value(value));
    }

    private HotspotConfiguredRequest.Response response(ReplayRequest request) {
        return new HotspotConfiguredRequest.Response(
                request.payloadBytes(),
                200,
                request.contentType().isBlank()
                        ? java.util.Map.of()
                        : java.util.Map.of("Content-Type", List.of(request.contentType())),
                request.endpointUrl(),
                0L
        );
    }

    private void compareField(
            List<FieldDifference> differences,
            int itemIndex,
            String field,
            String baseline,
            String candidate
    ) {
        if (!baseline.equals(candidate)) {
            differences.add(new FieldDifference(itemIndex, field, baseline, candidate));
        }
    }

    private String text(JsonNode node, String field) {
        return node == null ? "" : JsonPayloads.nodeText(node.get(field));
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = value(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String value(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }

    /**
     * 离线回放请求。
     *
     * @param collectMode   采集模式：rss、json、html、adapter
     * @param parserVersion 解析器版本：current 或 legacy
     * @param adapterCode   adapter 回放解析器 code
     * @param sourceKey     来源稳定 key
     * @param sourceName    来源名称
     * @param endpointUrl   证据对应的请求地址，只用于相对 URL 解析
     * @param homeUrl       来源主页，只用于相对 URL 解析
     * @param rawConfigJson 渠道配置 JSON
     * @param contentType   证据内容类型
     * @param sourceTimezone 来源时区
     * @param limit         最大回放条目数
     * @param payloadBytes  已脱敏固定证据字节
     */
    public record ReplayRequest(
            String collectMode,
            String parserVersion,
            String adapterCode,
            String sourceKey,
            String sourceName,
            String endpointUrl,
            String homeUrl,
            String rawConfigJson,
            String contentType,
            String sourceTimezone,
            int limit,
            byte[] payloadBytes
    ) {

        public ReplayRequest {
            collectMode = valueOf(collectMode).toLowerCase(Locale.ROOT);
            parserVersion = firstValue(parserVersion, PARSER_CURRENT).toLowerCase(Locale.ROOT);
            adapterCode = valueOf(adapterCode);
            sourceKey = firstValue(sourceKey, "offline-replay");
            sourceName = firstValue(sourceName, sourceKey);
            endpointUrl = firstValue(endpointUrl, "https://offline.invalid/source");
            homeUrl = firstValue(homeUrl, endpointUrl);
            rawConfigJson = firstValue(rawConfigJson, "{}");
            contentType = valueOf(contentType);
            sourceTimezone = firstValue(sourceTimezone, "UTC");
            limit = Math.max(1, Math.min(limit, MAX_REPLAY_ITEMS));
            payloadBytes = payloadBytes == null ? new byte[0] : payloadBytes.clone();
        }

        @Override
        public byte[] payloadBytes() {
            return payloadBytes.clone();
        }

        private static ReplayRequest empty() {
            return new ReplayRequest("", PARSER_CURRENT, "", "", "", "", "", "{}", "", "UTC", 30, new byte[0]);
        }
    }

    /**
     * 离线回放结果。
     */
    public record ReplayResult(
            boolean success,
            String collectMode,
            String parserVersion,
            List<HotspotFetchedItem> items,
            String diagnosticJson,
            int errorCode,
            String errorMessage,
            boolean networkAccessed
    ) {

        public ReplayResult {
            collectMode = valueOf(collectMode);
            parserVersion = valueOf(parserVersion);
            items = items == null ? List.of() : List.copyOf(items);
            diagnosticJson = firstValue(diagnosticJson, "{}");
            errorMessage = valueOf(errorMessage);
        }

        private static ReplayResult empty() {
            return new ReplayResult(false, "", "", List.of(), "{}", 0, "", false);
        }
    }

    /**
     * 单字段差异。
     */
    public record FieldDifference(
            int itemIndex,
            String field,
            String baseline,
            String candidate
    ) {
    }

    /**
     * 两次回放的字段和诊断差异。
     */
    public record ReplayDiff(
            int baselineItemCount,
            int candidateItemCount,
            List<FieldDifference> fieldDifferences,
            boolean diagnosticChanged,
            String baselineDiagnosticJson,
            String candidateDiagnosticJson
    ) {

        public ReplayDiff {
            fieldDifferences = fieldDifferences == null ? List.of() : List.copyOf(fieldDifferences);
            baselineDiagnosticJson = firstValue(baselineDiagnosticJson, "{}");
            candidateDiagnosticJson = firstValue(candidateDiagnosticJson, "{}");
        }
    }

    private static String valueOf(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }

    private static String firstValue(String value, String fallback) {
        String text = valueOf(value);
        return text.isBlank() ? valueOf(fallback) : text;
    }
}
