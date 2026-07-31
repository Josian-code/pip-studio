package com.pip.studio.module.inspiration.service.collect;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotMetricTextParser;
import com.pip.studio.module.inspiration.model.dto.HotspotFailureEvidenceCandidateDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.service.time.HotspotUtcTimeCodec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 内置热点 adapter 路由服务。adapter 只负责登记受控平台能力，底层 HTTP、解析和标准 DTO 仍复用公开采集门面。
 */
@Service
@RequiredArgsConstructor
public class HotspotBuiltinAdapterService {

    /**
     * 将已验证的热榜型 RSS 转换为公共热榜的内置 adapter code。
     */
    private static final String RSS_HOTLIST_ADAPTER_CODE = "rss_hotlist_adapter";
    /**
     * 热榜型 RSS 配置声明：Feed 顺序就是榜单顺序。
     */
    private static final String RSS_RANKING_ORDER_FEED_ORDER = "feed_order";
    /**
     * 热榜型 RSS 配置声明：每次响应是完整榜单快照。
     */
    private static final String RSS_SNAPSHOT_MODE_FULL = "full";
    /**
     * 聚合多个公开 JSON 端点并输出一个订阅渠道的内置 adapter code。
     */
    private static final String JSON_MULTI_SOURCE_ADAPTER_CODE = "json_multi_source_adapter";
    /**
     * 多端点聚合 adapter 版本。
     */
    private static final String JSON_MULTI_SOURCE_ADAPTER_VERSION = "json-multi-source-adapter-v1";

    /**
     * 已接入 adapter code 对应的内部解析模式。这里只登记具备真实运行时实现的渠道，不登记占位 adapter。
     */
    private static final Map<String, String> ADAPTER_COLLECT_MODES = Map.of(
            "douyin_hot", "json",
            "kuaishou_hot", "json",
            "xueqiu_hotstock", "json",
            "cls_hot", "json",
            RSS_HOTLIST_ADAPTER_CODE, "rss",
            JSON_MULTI_SOURCE_ADAPTER_CODE, "json"
    );

    private final HotspotSourceFetchService sourceFetchService;

    /**
     * 判断 adapter code 是否已经接入内置采集运行时。
     *
     * @param adapterCode adapter 路由 key
     * @return 是否已接入
     */
    public boolean supports(String adapterCode) {
        return ADAPTER_COLLECT_MODES.containsKey(clean(adapterCode));
    }

    boolean hasExecutableConfig(String adapterCode, HotspotFetchChannelDTO channel) {
        String normalizedCode = clean(adapterCode);
        if (JSON_MULTI_SOURCE_ADAPTER_CODE.equals(normalizedCode)) {
            List<HotspotFetchChannelDTO> sourceChannels = multiSourceChannels(channel);
            return !sourceChannels.isEmpty()
                    && sourceChannels.stream().allMatch(sourceFetchService::hasExecutableConfig);
        }
        String routedCollectMode = ADAPTER_COLLECT_MODES.get(normalizedCode);
        return routedCollectMode != null
                && sourceFetchService.hasExecutableConfig(routedChannel(channel, routedCollectMode));
    }

    /**
     * 执行内置 adapter 采集并保留完整诊断结果。
     *
     * @param adapterCode adapter 路由 key
     * @param channel     渠道抓取配置
     * @param limit       条目数上限；小于等于 0 表示不按条目数截断
     * @return 标准抓取结果
     */
    public HotspotFetchResult fetchResult(
            String adapterCode,
            HotspotFetchChannelDTO channel,
            int limit
    ) {
        String normalizedCode = clean(adapterCode);
        String routedCollectMode = ADAPTER_COLLECT_MODES.get(normalizedCode);
        if (routedCollectMode == null) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "热点内置 adapter 尚未接入，adapterCode=" + normalizedCode
            );
        }
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        if (JSON_MULTI_SOURCE_ADAPTER_CODE.equals(normalizedCode)) {
            return fetchMultiSourceResult(safeChannel, limit);
        }
        HotspotFetchChannelDTO routedChannel = routedChannel(safeChannel, routedCollectMode);
        if (RSS_HOTLIST_ADAPTER_CODE.equals(normalizedCode)) {
            validateRssHotlistChannel(safeChannel);
        }
        HotspotFetchResult result = sourceFetchService.fetchResult(routedChannel, limit);
        if (!RSS_HOTLIST_ADAPTER_CODE.equals(normalizedCode)) {
            return result;
        }
        return convertRssHotlistResult(safeChannel, result, limit);
    }

    private HotspotFetchResult fetchMultiSourceResult(HotspotFetchChannelDTO channel, int limit) {
        List<HotspotFetchChannelDTO> sourceChannels = multiSourceChannels(channel);
        if (sourceChannels.isEmpty()) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "json_multi_source_adapter 至少需要一个可执行 sources 配置"
            );
        }
        List<HotspotFetchResult> successfulResults = new ArrayList<>();
        List<BusinessException> failures = new ArrayList<>();
        for (HotspotFetchChannelDTO sourceChannel : sourceChannels) {
            try {
                successfulResults.add(sourceFetchService.fetchResult(sourceChannel, Math.max(0, limit)));
            } catch (BusinessException exception) {
                failures.add(exception);
            }
        }
        if (successfulResults.isEmpty()) {
            throw failures.isEmpty()
                    ? new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "json_multi_source_adapter 所有端点均未返回可用结果"
            )
                    : failures.getLast();
        }

        LinkedHashMap<String, HotspotFetchedItem> uniqueItems = new LinkedHashMap<>();
        for (HotspotFetchResult result : successfulResults) {
            for (HotspotFetchedItem item : result.items()) {
                String identity = multiSourceIdentity(item);
                if (!identity.isBlank()) {
                    uniqueItems.merge(
                            identity,
                            item,
                            (existing, incoming) -> publishedInstant(incoming).isAfter(publishedInstant(existing))
                                    ? incoming
                                    : existing
                    );
                }
            }
        }
        List<HotspotFetchedItem> mergedItems = uniqueItems.values().stream()
                .sorted(Comparator.comparing(
                        this::publishedInstant,
                        Comparator.reverseOrder()
                ).thenComparing(HotspotFetchedItem::title))
                .toList();
        if (limit > 0 && mergedItems.size() > limit) {
            mergedItems = mergedItems.subList(0, limit);
        }
        return aggregateMultiSourceResult(
                channel,
                successfulResults,
                failures.size(),
                sourceChannels.size(),
                mergedItems
        );
    }

    private List<HotspotFetchChannelDTO> multiSourceChannels(HotspotFetchChannelDTO channel) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        JsonNode config = JsonPayloads.parseJson(safeChannel.rawConfigJson());
        JsonNode sources = config == null ? null : config.get("sources");
        if (!(config instanceof ObjectNode baseConfig) || !(sources instanceof ArrayNode sourceArray)) {
            return List.of();
        }
        List<HotspotFetchChannelDTO> result = new ArrayList<>();
        for (JsonNode source : sourceArray) {
            if (!(source instanceof ObjectNode sourceConfig)) {
                continue;
            }
            ObjectNode runtimeConfig = baseConfig.deepCopy();
            runtimeConfig.remove("sources");
            runtimeConfig.setAll(sourceConfig);
            String collectMode = clean(JsonPayloads.textField(runtimeConfig, "collectMode"));
            result.add(channelWithConfig(
                    safeChannel,
                    collectMode.isBlank() ? "json" : collectMode,
                    JsonPayloads.toJsonString(runtimeConfig)
            ));
        }
        return List.copyOf(result);
    }

    private HotspotFetchChannelDTO channelWithConfig(
            HotspotFetchChannelDTO channel,
            String collectMode,
            String rawConfigJson
    ) {
        return new HotspotFetchChannelDTO(
                channel.sourceKey(),
                channel.sourceName(),
                collectMode,
                channel.homeUrl(),
                rawConfigJson,
                channel.platformKey(),
                channel.boardKey(),
                channel.collectionMode(),
                channel.timeWindow(),
                channel.region(),
                channel.language(),
                channel.mediaType(),
                channel.sourceTopN(),
                channel.sourceTimezone(),
                channel.channelId(),
                channel.sourceKind(),
                channel.hotlistEnabled(),
                channel.subscriptionEnabled(),
                channel.inspirationType()
        );
    }

    private HotspotFetchResult aggregateMultiSourceResult(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchResult> successfulResults,
            int failureCount,
            int sourceCount,
            List<HotspotFetchedItem> items
    ) {
        HotspotFetchResult first = successfulResults.getFirst();
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("adapterCode", JSON_MULTI_SOURCE_ADAPTER_CODE);
        diagnostic.put("sourceCount", sourceCount);
        diagnostic.put("successCount", successfulResults.size());
        diagnostic.put("failureCount", failureCount);
        diagnostic.put("itemCount", items.size());
        ArrayNode sourceTransports = diagnostic.putArray("sourceTransports");
        successfulResults.forEach(result -> {
            ObjectNode transport = sourceTransports.addObject();
            transport.put("sourceKey", result.sourceKey());
            transport.put("statusCode", result.statusCode());
            transport.put("notModified", result.notModified());
            transport.put("partial", result.partial());
            transport.put("retryable", result.retryable());
            transport.put("payloadBytes", result.payloadBytes());
            transport.put("durationMillis", result.durationMillis());
            transport.put("blockedStage", result.blockedStage());
            transport.put("errorCode", result.errorCode());
            transport.put("rawPayloadDigest", result.rawPayloadDigest());
        });

        boolean partial = failureCount > 0 || successfulResults.stream().anyMatch(HotspotFetchResult::partial);
        boolean retryable = failureCount > 0 || successfulResults.stream().anyMatch(HotspotFetchResult::retryable);
        boolean notModified = failureCount == 0
                && successfulResults.stream().allMatch(HotspotFetchResult::notModified);
        long payloadBytes = successfulResults.stream().mapToLong(HotspotFetchResult::payloadBytes).sum();
        long durationMillis = successfulResults.stream().mapToLong(HotspotFetchResult::durationMillis).sum();
        HotspotFailureEvidenceCandidateDTO failureEvidence = successfulResults.stream()
                .map(HotspotFetchResult::failureEvidenceCandidate)
                .filter(candidate -> candidate != null && candidate.payloadBytes().length > 0)
                .findFirst()
                .orElse(null);
        return new HotspotFetchResult(
                channel.sourceKey(),
                channel.sourceName(),
                channel.channelId(),
                channel.sourceKind(),
                channel.hotlistEnabled(),
                channel.subscriptionEnabled(),
                channel.inspirationType(),
                first.fetchedAt(),
                items,
                JSON_MULTI_SOURCE_ADAPTER_VERSION,
                first.configVersion(),
                first.requestProfile(),
                first.runtimeBudgetJson(),
                first.fieldCoverageJson(),
                partial,
                retryable,
                firstNotBlank(successfulResults, HotspotFetchResult::blockedStage),
                partial ? firstNotBlank(successfulResults, HotspotFetchResult::errorCode) : "",
                partial ? firstNotBlank(successfulResults, HotspotFetchResult::errorMessage) : "",
                aggregateDigest(successfulResults),
                JsonPayloads.toJsonString(diagnostic),
                notModified,
                first.statusCode(),
                payloadBytes,
                durationMillis,
                failureEvidence
        );
    }

    private String firstNotBlank(
            List<HotspotFetchResult> results,
            java.util.function.Function<HotspotFetchResult, String> extractor
    ) {
        return results.stream()
                .map(extractor)
                .map(JsonPayloads::text)
                .filter(value -> !value.isBlank())
                .findFirst()
                .orElse("");
    }

    private String aggregateDigest(List<HotspotFetchResult> results) {
        String digests = results.stream()
                .map(HotspotFetchResult::rawPayloadDigest)
                .map(JsonPayloads::text)
                .filter(value -> !value.isBlank())
                .sorted()
                .reduce("", (left, right) -> left + "\n" + right);
        if (digests.isBlank()) {
            return "";
        }
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(digests.getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception ignored) {
            return "";
        }
    }

    private String multiSourceIdentity(HotspotFetchedItem item) {
        if (item == null) {
            return "";
        }
        String canonicalUrl = clean(item.canonicalUrl());
        if (!canonicalUrl.isBlank()) {
            return "url:" + canonicalUrl;
        }
        String url = clean(item.url());
        if (!url.isBlank()) {
            return "url:" + url;
        }
        String externalId = clean(item.externalId());
        if (!externalId.isBlank()) {
            return "id:" + externalId;
        }
        String sourceItemKey = clean(item.sourceItemKey());
        return sourceItemKey.isBlank() ? "" : "source:" + sourceItemKey;
    }

    private Instant publishedInstant(HotspotFetchedItem item) {
        String normalized = HotspotUtcTimeCodec.normalize(item == null ? "" : item.publishedAt());
        try {
            return Instant.parse(normalized);
        } catch (Exception ignored) {
            return Instant.EPOCH;
        }
    }

    private HotspotFetchChannelDTO routedChannel(HotspotFetchChannelDTO channel, String collectMode) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        return new HotspotFetchChannelDTO(
                safeChannel.sourceKey(),
                safeChannel.sourceName(),
                collectMode,
                safeChannel.homeUrl(),
                safeChannel.rawConfigJson(),
                safeChannel.platformKey(),
                safeChannel.boardKey(),
                safeChannel.collectionMode(),
                safeChannel.timeWindow(),
                safeChannel.region(),
                safeChannel.language(),
                safeChannel.mediaType(),
                safeChannel.sourceTopN(),
                safeChannel.sourceTimezone(),
                safeChannel.channelId(),
                safeChannel.sourceKind(),
                safeChannel.hotlistEnabled(),
                safeChannel.subscriptionEnabled(),
                safeChannel.inspirationType()
        );
    }

    private HotspotFetchResult convertRssHotlistResult(
            HotspotFetchChannelDTO channel,
            HotspotFetchResult result,
            int limit
    ) {
        HotspotFetchResult safeResult = result == null
                ? HotspotFetchResult.success(channel, List.of(), "parse", true)
                : result;
        if (safeResult.notModified()) {
            return safeResult;
        }
        List<HotspotFetchedItem> sourceItems = safeResult.items();
        boolean allowEmptySnapshot = JsonPayloads.parseJson(channel.rawConfigJson())
                .path("allowEmptySnapshot")
                .asBoolean(false);
        int minimumItemCount = allowEmptySnapshot ? 0 : rssHotlistMinimumItemCount(channel);
        if ((!allowEmptySnapshot && sourceItems.isEmpty()) || sourceItems.size() < minimumItemCount) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_PARSE_FAILED,
                    "热榜型 RSS 未达到完整快照最小条目数，actual="
                            + sourceItems.size()
                            + ", minimum="
                            + minimumItemCount
            );
        }
        int sourceTopN = channel.sourceTopN() == null || channel.sourceTopN() <= 0
                ? Math.max(Math.max(1, limit), sourceItems.size())
                : Math.max(channel.sourceTopN(), sourceItems.size());
        ArrayList<HotspotFetchedItem> rankedItems = new ArrayList<>(sourceItems.size());
        for (int index = 0; index < sourceItems.size(); index++) {
            HotspotFetchedItem item = sourceItems.get(index);
            if (!hasStableIdentity(item)) {
                throw new BusinessException(
                        Code.HOTSPOT_SOURCE_PARSE_FAILED,
                        "热榜型 RSS 条目缺少稳定 ID 或规范 URL，rank=" + (index + 1)
                );
            }
            rankedItems.add(rankedHotlistItem(item, index + 1, sourceTopN));
        }
        var diagnostic = JsonPayloads.parseJson(safeResult.diagnosticJson()).deepCopy();
        if (!diagnostic.isObject()) {
            diagnostic = JsonPayloads.objectNode();
        }
        ((com.fasterxml.jackson.databind.node.ObjectNode) diagnostic).put("adapterCode", RSS_HOTLIST_ADAPTER_CODE);
        ((com.fasterxml.jackson.databind.node.ObjectNode) diagnostic).put("snapshotComplete", true);
        ((com.fasterxml.jackson.databind.node.ObjectNode) diagnostic).put("rankSource", RSS_RANKING_ORDER_FEED_ORDER);
        ((com.fasterxml.jackson.databind.node.ObjectNode) diagnostic).put("itemCount", rankedItems.size());
        ((com.fasterxml.jackson.databind.node.ObjectNode) diagnostic).put("minimumItemCount", minimumItemCount);
        return replaceItemsAndDiagnostic(
                safeResult,
                rankedItems,
                JsonPayloads.toJsonString(diagnostic)
        );
    }

    private HotspotFetchResult replaceItemsAndDiagnostic(
            HotspotFetchResult source,
            List<HotspotFetchedItem> items,
            String diagnosticJson
    ) {
        return new HotspotFetchResult(
                source.sourceKey(),
                source.sourceName(),
                source.channelId(),
                source.sourceKind(),
                source.hotlistEnabled(),
                source.subscriptionEnabled(),
                source.inspirationType(),
                source.fetchedAt(),
                items,
                source.adapterVersion(),
                source.configVersion(),
                source.requestProfile(),
                source.runtimeBudgetJson(),
                source.fieldCoverageJson(),
                source.partial(),
                source.retryable(),
                source.blockedStage(),
                source.errorCode(),
                source.errorMessage(),
                source.rawPayloadDigest(),
                diagnosticJson,
                source.notModified(),
                source.statusCode(),
                source.payloadBytes(),
                source.durationMillis(),
                source.failureEvidenceCandidate()
        );
    }

    private void validateRssHotlistChannel(HotspotFetchChannelDTO channel) {
        if (!channel.hotlistEnabled() || !"rss".equals(clean(channel.sourceKind()))) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "rss_hotlist_adapter 只允许用于具备热榜能力的 RSS 来源"
            );
        }
        var config = JsonPayloads.parseJson(channel.rawConfigJson());
        String feedKind = clean(JsonPayloads.textField(config, "feedKind"));
        String rankingOrder = clean(JsonPayloads.textField(config, "rankingOrder"));
        String snapshotMode = clean(JsonPayloads.textField(config, "snapshotMode"));
        if (!List.of("hotlist", "ranking").contains(feedKind)
                || !RSS_RANKING_ORDER_FEED_ORDER.equals(rankingOrder)
                || !RSS_SNAPSHOT_MODE_FULL.equals(snapshotMode)) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "热榜型 RSS 必须显式配置 feedKind=hotlist、rankingOrder=feed_order、snapshotMode=full"
            );
        }
    }

    private int rssHotlistMinimumItemCount(HotspotFetchChannelDTO channel) {
        int configured = JsonPayloads.intField(
                JsonPayloads.parseJson(channel.rawConfigJson()),
                "minimumSnapshotItemCount"
        );
        return Math.max(1, configured);
    }

    private boolean hasStableIdentity(HotspotFetchedItem item) {
        return item != null
                && (!clean(item.sourceItemKey()).isBlank()
                || !clean(item.externalId()).isBlank()
                || !clean(item.canonicalUrl()).isBlank()
                || !clean(item.url()).isBlank());
    }

    private HotspotFetchedItem rankedHotlistItem(HotspotFetchedItem item, int targetRankNo, int targetTopN) {
        int safeRankNo = Math.max(1, targetRankNo);
        int safeTopN = Math.max(Math.max(1, targetTopN), safeRankNo);
        String description = JsonPayloads.valueOrEmpty(item.description()).strip();
        boolean metricOnlyDescription = item.rawHeatValue() <= 0D
                && HotspotMetricTextParser.isStrictNumberMetricText(description);
        double inferredRawHeat = metricOnlyDescription
                ? HotspotMetricTextParser.firstNumber(description)
                : 0D;
        double rawHeatValue = Math.max(item.rawHeatValue(), inferredRawHeat);
        String rawHeatText = metricOnlyDescription && JsonPayloads.valueOrEmpty(item.rawHeatText()).isBlank()
                ? description
                : item.rawHeatText();
        String contentBody = metricOnlyDescription
                && HotspotMetricTextParser.isStrictNumberMetricText(item.contentBody())
                ? ""
                : item.contentBody();
        boolean hasRealMetric = rawHeatValue > 0D;
        double rankedHeat = hasRealMetric
                ? Math.max(item.hot(), rawHeatValue)
                : Math.max(1, safeTopN - safeRankNo + 1);
        return new HotspotFetchedItem(
                item.title(),
                item.source(),
                item.platformKey(),
                item.sourceKey(),
                item.boardKey(),
                HotspotFetchedItem.COLLECTION_MODE_HOT_LIST,
                item.timeWindow(),
                item.region(),
                item.language(),
                item.mediaType(),
                item.sourceItemKey(),
                item.url(),
                item.canonicalUrl(),
                item.finalUrl(),
                item.clickUrl(),
                item.imageUrl(),
                item.coverSource(),
                item.coverConfidence(),
                item.coverFallbackReason(),
                rankedHeat,
                rawHeatValue,
                hasRealMetric ? HotspotFetchedItem.HEAT_SIGNAL_REAL_METRIC : HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK,
                hasRealMetric ? Math.max(item.heatConfidence(), 0.8D) : 0.4D,
                metricOnlyDescription ? item.title() : item.description(),
                item.publishedAt(),
                item.publishedAtRawText(),
                item.publishedAtSource(),
                item.publishedAtPrecision(),
                item.publishedAtConfidence(),
                item.observedAt(),
                item.capturedAt(),
                item.sourceTimezone(),
                item.queryMatched(),
                item.externalId(),
                safeRankNo,
                1D,
                safeTopN,
                rawHeatText,
                metricOnlyDescription && HotspotFetchedItem.METRIC_TYPE_UNKNOWN.equals(item.metricType())
                        ? "heat"
                        : item.metricType(),
                item.metricUnit(),
                metricOnlyDescription ? Math.max(item.metricConfidence(), 0.8D) : item.metricConfidence(),
                item.metricJson(),
                item.author(),
                item.mobileUrl(),
                item.extractPathJson(),
                item.fieldCoverageJson(),
                item.rawPayloadDigest(),
                contentBody.isBlank() ? HotspotFetchedItem.CONTENT_FORMAT_NONE : item.contentFormat(),
                contentBody,
                item.sourceUpdatedAt(),
                item.authors(),
                item.media(),
                item.sourceLifecycle()
        );
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT);
    }
}
