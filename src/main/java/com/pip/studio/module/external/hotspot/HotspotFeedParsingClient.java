package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.exception.BaseException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFeedParserWorker.WorkerParseRequest;
import com.pip.studio.module.external.hotspot.HotspotFeedParserWorker.WorkerParseResult;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Feed 双引擎解析编排，负责主解析、受控 fallback 和不落业务事实的影子差分。
 */
@Component
public class HotspotFeedParsingClient {

    /**
     * ROME 引擎名称。
     */
    static final String ENGINE_ROME = "rome";
    /**
     * Feedparser Worker 引擎名称。
     */
    static final String ENGINE_FEEDPARSER = "feedparser";
    /**
     * 旧 DOM 最后应急引擎名称。
     */
    static final String ENGINE_LEGACY = "legacy-dom";
    /**
     * 影子差分最多保留的明细数量。
     */
    private static final int MAX_DIFFERENCE_DETAILS = 32;
    /**
     * 单条差异字段值最大诊断长度。
     */
    private static final int MAX_DIFFERENCE_VALUE_CHARS = 512;
    /**
     * 允许进入配置的解析引擎。
     */
    private static final Set<String> ALLOWED_ENGINES = Set.of(
            ENGINE_ROME,
            ENGINE_FEEDPARSER,
            ENGINE_LEGACY,
            "none"
    );

    private final HotspotFeedParserWorker worker;
    private final boolean legacyEmergencyFallbackEnabled;

    @Autowired
    public HotspotFeedParsingClient(
            HotspotFeedParserWorker worker,
            HotspotFeedParserWorkerProperties properties
    ) {
        this(
                worker,
                properties == null || properties.isLegacyEmergencyFallbackEnabled()
        );
    }

    HotspotFeedParsingClient(
            HotspotFeedParserWorker worker,
            boolean legacyEmergencyFallbackEnabled
    ) {
        this.worker = worker;
        this.legacyEmergencyFallbackEnabled = legacyEmergencyFallbackEnabled;
    }

    static HotspotFeedParsingClient localDefault() {
        return new HotspotFeedParsingClient(null, true);
    }

    /**
     * 按渠道策略解析 Feed。只有最终选中的一份条目返回业务链路；影子结果只进入诊断。
     *
     * @param channel      渠道配置
     * @param payloadBytes Feed 字节
     * @param contentType  响应 Content-Type
     * @param sourceName   来源名称
     * @param referer      来源主页
     * @param endpointUrl  Feed 地址
     * @param limit        条目数上限；小于等于 0 表示完整保留当前响应中的所有条目
     * @return 选中条目和解析器诊断
     */
    public ParseResult parse(
            HotspotFetchChannelDTO channel,
            byte[] payloadBytes,
            String contentType,
            String sourceName,
            String referer,
            String endpointUrl,
            int limit
    ) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        ParseContext context = new ParseContext(
                safeChannel.sourceKey(),
                sourceName,
                referer,
                endpointUrl,
                contentType,
                Math.max(0, limit),
                payloadBytes == null ? new byte[0] : payloadBytes
        );
        ParserPolicy policy = parserPolicy(safeChannel.rawConfigJson());
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("primaryEngine", policy.primary());
        diagnostic.put("fallbackEngine", policy.fallback());
        diagnostic.put("shadowEngine", policy.shadow());

        EngineExecution selected;
        EngineFailure primaryFailure = null;
        EngineFailure fallbackFailure = null;
        boolean fallbackAttempted = false;
        try {
            selected = execute(policy.primary(), context);
        } catch (RuntimeException ex) {
            primaryFailure = failure(policy.primary(), ex);
            fallbackAttempted = !"none".equals(policy.fallback());
            try {
                if (!fallbackAttempted) {
                    throw ex;
                }
                selected = execute(policy.fallback(), context);
            } catch (RuntimeException fallbackEx) {
                fallbackFailure = failure(policy.fallback(), fallbackEx);
                if (!legacyEmergencyFallbackEnabled
                        || ENGINE_LEGACY.equals(policy.primary())
                        || ENGINE_LEGACY.equals(policy.fallback())) {
                    throw ex;
                }
                selected = execute(ENGINE_LEGACY, context);
            }
        }

        diagnostic.put("selectedEngine", selected.engine());
        diagnostic.put("selectedEngineVersion", selected.engineVersion());
        diagnostic.put("selectedItemCount", selected.items().size());
        diagnostic.put("fallbackAttempted", fallbackAttempted);
        diagnostic.put("fallbackSucceeded", fallbackAttempted
                && primaryFailure != null
                && fallbackFailure == null
                && policy.fallback().equals(selected.engine()));
        diagnostic.put("legacyEmergencyUsed", ENGINE_LEGACY.equals(selected.engine())
                && !ENGINE_LEGACY.equals(policy.primary())
                && !ENGINE_LEGACY.equals(policy.fallback()));
        if (primaryFailure != null) {
            diagnostic.set("primaryFailure", primaryFailure.toJson());
        }
        if (fallbackFailure != null) {
            diagnostic.set("fallbackFailure", fallbackFailure.toJson());
        }
        diagnostic.set("selectedDiagnostic", JsonPayloads.parseJson(selected.diagnosticJson()));

        ShadowExecution shadow = shadow(policy, selected, context);
        diagnostic.set("shadow", shadow.toJson(selected.engine()));
        return new ParseResult(selected.items(), JsonPayloads.toJsonString(diagnostic), selected.metadata());
    }

    private ShadowExecution shadow(
            ParserPolicy policy,
            EngineExecution selected,
            ParseContext context
    ) {
        if ("none".equals(policy.shadow()) || policy.shadow().equals(selected.engine())) {
            return ShadowExecution.skipped(policy.shadow(), "disabled_or_same_engine");
        }
        try {
            EngineExecution candidate = execute(policy.shadow(), context);
            ParserDifference difference = difference(selected.items(), candidate.items());
            boolean candidateReady = difference.severeDifferenceCount() == 0;
            boolean rollbackRecommended = ENGINE_FEEDPARSER.equals(selected.engine()) && !candidateReady;
            return new ShadowExecution(
                    true,
                    true,
                    candidate.engine(),
                    candidate.engineVersion(),
                    candidate.items().size(),
                    candidate.diagnosticJson(),
                    difference,
                    candidateReady,
                    rollbackRecommended,
                    null,
                    ""
            );
        } catch (RuntimeException ex) {
            EngineFailure failure = failure(policy.shadow(), ex);
            return new ShadowExecution(
                    true,
                    false,
                    policy.shadow(),
                    "",
                    0,
                    "{}",
                    ParserDifference.empty(selected.items().size()),
                    false,
                    ENGINE_FEEDPARSER.equals(selected.engine()),
                    failure,
                    "shadow_failed"
            );
        }
    }

    private EngineExecution execute(
            String engine,
            ParseContext context
    ) {
        return switch (engine) {
            case ENGINE_ROME -> {
                var parsed = RomeHotspotFeedParser.parsePrimaryDetails(context.payload(), context.contentType(),
                        context.sourceName(), context.referer(), context.endpointUrl(), context.limit());
                yield new EngineExecution(ENGINE_ROME, RomeHotspotFeedParser.engineVersion(), parsed.items(), "{}", parsed.metadata());
            }
            case ENGINE_FEEDPARSER -> executeWorker(context);
            case ENGINE_LEGACY -> new EngineExecution(
                    ENGINE_LEGACY,
                    "v1",
                    HotspotFeedParser.parseLegacy(
                            HotspotHttpBodyDecoder.decode(context.payload(), context.contentType()),
                            context.sourceName(),
                            context.referer(),
                            context.endpointUrl(),
                            context.limit()
                    ),
                    "{}"
            );
            default -> throw new IllegalArgumentException("不支持的 Feed 解析引擎：" + engine);
        };
    }

    private EngineExecution executeWorker(ParseContext context) {
        if (worker == null || !worker.available()) {
            throw new IllegalStateException("feedparser Worker 不可用");
        }
        WorkerParseResult result = worker.parse(new WorkerParseRequest(
                context.sourceKey(),
                context.sourceName(),
                context.referer(),
                context.endpointUrl(),
                context.contentType(),
                context.limit(),
                context.payload()
        ));
        return new EngineExecution(
                ENGINE_FEEDPARSER,
                result.engineVersion(),
                result.items(),
                result.diagnosticJson()
        );
    }

    private ParserPolicy parserPolicy(String rawConfigJson) {
        JsonNode config = JsonPayloads.parseJson(rawConfigJson);
        JsonNode policy = config == null ? null : config.path("feedParserPolicy");
        String primary = normalizedEngine(text(policy, "primary"), ENGINE_ROME);
        String fallback = normalizedEngine(
                text(policy, "fallback"),
                ENGINE_FEEDPARSER.equals(primary) ? ENGINE_ROME : ENGINE_FEEDPARSER
        );
        String shadow = normalizedEngine(text(policy, "shadow"), "none");
        if (primary.equals(fallback)) {
            fallback = "none";
        }
        return new ParserPolicy(primary, fallback, shadow);
    }

    private String normalizedEngine(String value, String fallback) {
        String normalized = JsonPayloads.text(value).toLowerCase(Locale.ROOT);
        if (ALLOWED_ENGINES.contains(normalized)) {
            return normalized;
        }
        return fallback;
    }

    private ParserDifference difference(
            List<HotspotFetchedItem> baseline,
            List<HotspotFetchedItem> candidate
    ) {
        List<HotspotFetchedItem> left = baseline == null ? List.of() : baseline;
        List<HotspotFetchedItem> right = candidate == null ? List.of() : candidate;
        Map<String, HotspotFetchedItem> leftByIdentity = byIdentity(left);
        Map<String, HotspotFetchedItem> rightByIdentity = byIdentity(right);
        LinkedHashSet<String> identities = new LinkedHashSet<>(leftByIdentity.keySet());
        identities.addAll(rightByIdentity.keySet());
        ArrayNode details = JsonNodeFactory.instance.arrayNode();
        int differenceCount = 0;
        int severeDifferenceCount = 0;
        for (String identity : identities) {
            HotspotFetchedItem leftItem = leftByIdentity.get(identity);
            HotspotFetchedItem rightItem = rightByIdentity.get(identity);
            if (leftItem == null || rightItem == null) {
                differenceCount++;
                severeDifferenceCount++;
                appendDifference(
                        details,
                        identity,
                        "itemPresence",
                        leftItem == null ? "missing" : "present",
                        rightItem == null ? "missing" : "present"
                );
                continue;
            }
            differenceCount += compare(details, identity, "title", leftItem.title(), rightItem.title());
            severeDifferenceCount += severe(leftItem.title(), rightItem.title());
            differenceCount += compare(details, identity, "url", leftItem.url(), rightItem.url());
            severeDifferenceCount += severe(leftItem.url(), rightItem.url());
            differenceCount += compare(details, identity, "externalId", leftItem.externalId(), rightItem.externalId());
            severeDifferenceCount += severe(leftItem.externalId(), rightItem.externalId());
            differenceCount += compare(details, identity, "publishedAt", leftItem.publishedAt(), rightItem.publishedAt());
            differenceCount += compare(details, identity, "imageUrl", leftItem.imageUrl(), rightItem.imageUrl());
            differenceCount += compare(details, identity, "author", leftItem.author(), rightItem.author());
            differenceCount += compare(details, identity, "contentFormat", leftItem.contentFormat(), rightItem.contentFormat());
        }
        if (left.size() != right.size()) {
            severeDifferenceCount++;
        }
        return new ParserDifference(
                left.size(),
                right.size(),
                differenceCount,
                severeDifferenceCount,
                details
        );
    }

    private Map<String, HotspotFetchedItem> byIdentity(List<HotspotFetchedItem> items) {
        LinkedHashMap<String, HotspotFetchedItem> result = new LinkedHashMap<>();
        int index = 0;
        for (HotspotFetchedItem item : items) {
            if (item == null) {
                continue;
            }
            String identity = firstNotBlank(
                    normalizedIdentity("id", item.externalId()),
                    normalizedIdentity("url", item.canonicalUrl()),
                    normalizedIdentity("url", item.url()),
                    normalizedIdentity("title", item.title()),
                    "index:" + index
            );
            result.putIfAbsent(identity, item);
            index++;
        }
        return result;
    }

    private String normalizedIdentity(String prefix, String value) {
        String normalized = JsonPayloads.text(value).toLowerCase(Locale.ROOT);
        return normalized.isBlank() ? "" : prefix + ":" + normalized;
    }

    private int compare(
            ArrayNode details,
            String identity,
            String field,
            String baseline,
            String candidate
    ) {
        String left = JsonPayloads.text(baseline);
        String right = JsonPayloads.text(candidate);
        if (left.equals(right)) {
            return 0;
        }
        appendDifference(details, identity, field, left, right);
        return 1;
    }

    private int severe(String baseline, String candidate) {
        return JsonPayloads.text(baseline).equals(JsonPayloads.text(candidate)) ? 0 : 1;
    }

    private void appendDifference(
            ArrayNode details,
            String identity,
            String field,
            String baseline,
            String candidate
    ) {
        if (details.size() >= MAX_DIFFERENCE_DETAILS) {
            return;
        }
        ObjectNode difference = JsonPayloads.objectNode();
        difference.put("identity", limited(identity));
        difference.put("field", field);
        difference.put("baseline", limited(baseline));
        difference.put("candidate", limited(candidate));
        details.add(difference);
    }

    private EngineFailure failure(String engine, RuntimeException ex) {
        int code = ex instanceof BaseException baseException && baseException.getCodeInt() != null
                ? baseException.getCodeInt()
                : 0;
        return new EngineFailure(
                engine,
                ex.getClass().getSimpleName(),
                code,
                limited(ex.getMessage())
        );
    }

    private String limited(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        return text.length() <= MAX_DIFFERENCE_VALUE_CHARS
                ? text
                : text.substring(0, MAX_DIFFERENCE_VALUE_CHARS).strip();
    }

    private String text(JsonNode node, String field) {
        return node == null || !node.isObject() ? "" : JsonPayloads.nodeText(node.get(field));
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

    /**
     * Feed 解析结果。
     *
     * @param items          唯一允许进入业务持久化的条目
     * @param diagnosticJson 主、fallback 和影子解析诊断
     */
    public record ParseResult(
            List<HotspotFetchedItem> items,
            String diagnosticJson,
            ObjectNode metadata
    ) {
        public ParseResult(List<HotspotFetchedItem> items, String diagnosticJson) {
            this(items, diagnosticJson, null);
        }

        public ParseResult {
            items = items == null ? List.of() : List.copyOf(items);
            diagnosticJson = JsonPayloads.blankDefault(diagnosticJson, "{}");
        }
    }

    private record ParseContext(
            String sourceKey,
            String sourceName,
            String referer,
            String endpointUrl,
            String contentType,
            int limit,
            byte[] payload
    ) {

        private ParseContext {
            sourceKey = JsonPayloads.text(sourceKey);
            sourceName = JsonPayloads.text(sourceName);
            referer = JsonPayloads.text(referer);
            endpointUrl = JsonPayloads.text(endpointUrl);
            contentType = JsonPayloads.text(contentType);
            limit = Math.max(0, limit);
            payload = payload == null ? new byte[0] : payload.clone();
        }

        @Override
        public byte[] payload() {
            return payload.clone();
        }
    }

    private record ParserPolicy(
            String primary,
            String fallback,
            String shadow
    ) {
    }

    private record EngineExecution(
            String engine,
            String engineVersion,
            List<HotspotFetchedItem> items,
            String diagnosticJson,
            ObjectNode metadata
    ) {
        private EngineExecution(String engine, String version, List<HotspotFetchedItem> items, String diagnosticJson) {
            this(engine, version, items, diagnosticJson, null);
        }

        private EngineExecution {
            engine = JsonPayloads.text(engine);
            engineVersion = JsonPayloads.blankDefault(engineVersion, "unknown");
            items = items == null ? List.of() : List.copyOf(items);
            diagnosticJson = JsonPayloads.blankDefault(diagnosticJson, "{}");
        }
    }

    private record EngineFailure(
            String engine,
            String exceptionType,
            int errorCode,
            String message
    ) {

        private ObjectNode toJson() {
            ObjectNode root = JsonPayloads.objectNode();
            root.put("engine", engine);
            root.put("exceptionType", exceptionType);
            root.put("errorCode", errorCode);
            root.put("message", message);
            return root;
        }
    }

    private record ParserDifference(
            int baselineItemCount,
            int candidateItemCount,
            int differenceCount,
            int severeDifferenceCount,
            ArrayNode details
    ) {

        private ParserDifference {
            details = details == null ? JsonNodeFactory.instance.arrayNode() : details;
        }

        private static ParserDifference empty(int baselineItemCount) {
            return new ParserDifference(
                    Math.max(0, baselineItemCount),
                    0,
                    0,
                    0,
                    JsonNodeFactory.instance.arrayNode()
            );
        }

        private ObjectNode toJson() {
            ObjectNode root = JsonPayloads.objectNode();
            root.put("baselineItemCount", baselineItemCount);
            root.put("candidateItemCount", candidateItemCount);
            root.put("differenceCount", differenceCount);
            root.put("severeDifferenceCount", severeDifferenceCount);
            root.set("details", details);
            return root;
        }
    }

    private record ShadowExecution(
            boolean attempted,
            boolean succeeded,
            String engine,
            String engineVersion,
            int itemCount,
            String diagnosticJson,
            ParserDifference difference,
            boolean candidateReady,
            boolean rollbackRecommended,
            EngineFailure failure,
            String skippedReason
    ) {

        private static ShadowExecution skipped(String engine, String reason) {
            return new ShadowExecution(
                    false,
                    false,
                    engine,
                    "",
                    0,
                    "{}",
                    ParserDifference.empty(0),
                    false,
                    false,
                    null,
                    reason
            );
        }

        private ObjectNode toJson(String selectedEngine) {
            ObjectNode root = JsonPayloads.objectNode();
            root.put("attempted", attempted);
            root.put("succeeded", succeeded);
            root.put("selectedEngine", selectedEngine);
            root.put("engine", engine);
            root.put("engineVersion", engineVersion);
            root.put("itemCount", itemCount);
            root.put("candidateReady", candidateReady);
            root.put("rollbackRecommended", rollbackRecommended);
            root.put("skippedReason", skippedReason);
            root.set("difference", difference.toJson());
            root.set("diagnostic", JsonPayloads.parseJson(diagnosticJson));
            if (failure != null) {
                root.set("failure", failure.toJson());
            }
            return root;
        }
    }
}
