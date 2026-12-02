package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import java.time.Duration;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotCollectionModeHandler;
import com.pip.studio.module.external.hotspot.HotspotCollectionModeRegistry;
import com.pip.studio.module.external.hotspot.HotspotFailureEvidencePayload;
import com.pip.studio.module.external.hotspot.HotspotFetchClient;
import com.pip.studio.module.external.hotspot.HtmlHotspotCollectionModeHandler;
import com.pip.studio.module.external.hotspot.JsonHotspotCollectionModeHandler;
import com.pip.studio.module.external.hotspot.RssHotspotCollectionModeHandler;
import com.pip.studio.module.inspiration.model.dto.HotspotFailureEvidenceCandidateDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.ops.RssHubHtmlTransform;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * 热点来源采集业务服务，负责采集模式路由、渠道业务上下文补全和外部客户端调用。
 */
@Service
public class HotspotSourceFetchService {

    private static final int SOURCE_ITEM_KEY_SOURCE_PREFIX_LIMIT = 96;

    private HotspotCacheService previewCache;

    @Autowired
    void setPreviewCache(HotspotCacheService cache) {
        this.previewCache = cache;
    }

    private final HotspotFetchClient hotspotFetchClient;
    private final HotspotCollectionModeRegistry collectionModeRegistry;
    private final HotspotSubscriptionProviderProperties providerProperties;

    @Autowired
    public HotspotSourceFetchService(
            HotspotFetchClient hotspotFetchClient,
            List<HotspotCollectionModeHandler> collectionModeHandlers,
            HotspotSubscriptionProviderProperties providerProperties
    ) {
        this.hotspotFetchClient = hotspotFetchClient;
        this.collectionModeRegistry = new HotspotCollectionModeRegistry(collectionModeHandlers);
        this.providerProperties = providerProperties == null
                ? new HotspotSubscriptionProviderProperties()
                : providerProperties;
    }

    /**
     * 测试和离线工具使用的自包含构造器。
     */
    public HotspotSourceFetchService(HotspotFetchClient hotspotFetchClient) {
        this(hotspotFetchClient, new HotspotSubscriptionProviderProperties());
    }

    /**
     * Provider 路由测试和离线验证使用的自包含构造器。
     */
    public HotspotSourceFetchService(
            HotspotFetchClient hotspotFetchClient,
            HotspotSubscriptionProviderProperties providerProperties
    ) {
        this(
                hotspotFetchClient,
                List.of(
                        new RssHotspotCollectionModeHandler(hotspotFetchClient),
                        new JsonHotspotCollectionModeHandler(hotspotFetchClient),
                        new HtmlHotspotCollectionModeHandler(hotspotFetchClient)
                ),
                providerProperties
        );
    }

    public HotspotFetchResult fetchResult(HotspotFetchChannelDTO channel, int limit) {
        return fetchResult(channel, limit, null, null, false);
    }

    public HotspotFetchResult previewResult(WorkspaceRequestContext context, HotspotFetchChannelDTO channel, int limit) {
        return context == null ? fetchResult(channel, limit) : fetchResult(channel, limit,
                context.getWorkspaceId(), context.getOperatorUserId(), true);
    }

    HotspotFetchResult fetchFirstFollow(HotspotFetchChannelDTO channel, Long workspaceId, Long userId) {
        return fetchResult(channel, 0, workspaceId, userId, false);
    }

    private HotspotFetchResult fetchResult(HotspotFetchChannelDTO channel, int limit, Long workspaceId,
                                             Long userId, boolean preview) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        String collectMode = normalizedCollectMode(safeChannel.collectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "adapter 模式渠道必须先由灵感模块的内置适配器完成业务路由。"
            );
        }
        com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO externalRequest =
                externalRequest(safeChannel, collectMode);
        HotspotCollectionModeHandler handler = collectionModeRegistry.require(externalRequest.collectMode());
        if (!handler.hasExecutableEndpoint(externalRequest)) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "热点渠道缺少可执行 rawConfigJson，sourceKey=" + JsonPayloads.text(safeChannel.sourceKey())
            );
        }
        String batchKey = previewBatchKey(externalRequest, workspaceId, userId);
        if (!batchKey.isEmpty()) {
            var cached = previewCache.getJson(batchKey, com.pip.studio.module.external.hotspot.HotspotFetchResult.class);
            if (cached.isPresent()) return attachBusinessContext(safeChannel, cached.get(), null, !preview);
        }
        com.pip.studio.module.external.hotspot.HotspotFetchResult fetched =
                handler.fetch(externalRequest, limit);
        HotspotFailureEvidencePayload evidencePayload = null;
        if (fetched != null && fetched.partial()) {
            evidencePayload = hotspotFetchClient.takeFailureEvidencePayload();
        } else {
            hotspotFetchClient.clearResponseEvidence();
        }
        HotspotFailureEvidenceCandidateDTO evidenceCandidate = fetched != null
                && fetched.partial()
                && evidencePayload != null && evidencePayload.available()
                ? new HotspotFailureEvidenceCandidateDTO(
                evidencePayload.payloadBytes(),
                evidencePayload.contentType()
        )
                : null;
        if (preview && !batchKey.isEmpty() && fetched != null && !fetched.partial() && !fetched.notModified()
                && fetched.errorCode().isBlank() && !fetched.items().isEmpty()
                && fetched.items().size() <= limit && fetched.payloadBytes() <= 4 * 1024 * 1024) {
            previewCache.setJson(batchKey, fetched, Duration.ofMinutes(10));
            // HTML auto-detection returns resolved selectors; confirmation submits those exact selectors.
            var config = (ObjectNode) JsonPayloads.parseJson(externalRequest.rawConfigJson()).deepCopy();
            JsonNode diagnostic = JsonPayloads.parseJson(fetched.diagnosticJson());
            if ("html".equals(collectMode)) {
                for (String field : List.of("itemSelector", "titleSelector", "urlSelector", "urlAttribute",
                        "summarySelector", "publishedAtSelector", "publishedAtAttribute", "imageSelector", "imageAttribute")) {
                    String resolved = diagnostic.path("resolved" + Character.toUpperCase(field.charAt(0)) + field.substring(1)).asText("");
                    if (!resolved.isBlank()) config.put(field, resolved);
                }
                config.put("autoSuggestSelectors", false);
            } else if (config.has("feedUrl") && !config.has("providerType")) {
                String resolved = diagnostic.path("resolvedFeedUrl").asText("");
                if (!resolved.isBlank()) config.put("feedUrl", resolved);
            }
            String resolvedKey = previewBatchKey(config, externalRequest, workspaceId, userId);
            if (!resolvedKey.isBlank() && !resolvedKey.equals(batchKey)) {
                previewCache.setJson(resolvedKey, fetched, Duration.ofMinutes(10));
            }
        }
        return attachBusinessContext(safeChannel, fetched, evidenceCandidate, false);
    }

    private String previewBatchKey(com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO request,
                                   Long workspaceId, Long userId) {
        if (previewCache == null || workspaceId == null || userId == null
                || !(JsonPayloads.parseJson(request.rawConfigJson()) instanceof ObjectNode config)) return "";
        return previewBatchKey(config, request, workspaceId, userId);
    }

    private String previewBatchKey(ObjectNode config,
                                   com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO request,
                                   Long workspaceId, Long userId) {
        ObjectNode identity = config.deepCopy();
        // Only presentation and business metadata differ between a draft and its saved channel.
        identity.remove(List.of("sourceName", "templateChannelKey", "templateVersion", "instanceParameters", "queryMatched"));
        if ("subscription".equals(identity.path("feedKind").asText())) identity.remove("feedKind");
        if (identity.path("fetchCheckpoint").isEmpty()) identity.remove("fetchCheckpoint");
        String hash = previewCache.queryHash(List.of(identity, JsonPayloads.text(request.trustedPrivateNetworkOrigin()),
                JsonPayloads.text(request.sourceTimezone())));
        return hash.isEmpty() ? "" : RedisConstant.INSPIRATION_DISCOVERY_PREVIEW + "batch:" + workspaceId
                + ":" + userId + ":" + request.collectMode() + ":" + hash;
    }

    private com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO externalRequest(
            HotspotFetchChannelDTO channel,
            String collectMode
    ) {
        JsonNode stored = JsonPayloads.parseJson(channel.rawConfigJson());
        String route = stored.path("route").asText("");
        if (!providerProperties.isNativeHtmlTransform() && "rss".equals(collectMode)
                && "rsshub".equals(stored.path("providerType").asText()) && route.startsWith(RssHubHtmlTransform.ROUTE)) {
            ObjectNode html = RssHubHtmlTransform.htmlConfig(route, channel.sourceName());
            return new com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO(
                    channel.sourceKey(), html.path("sourceName").asText(), "html", html.path("pageUrl").asText(),
                    html.toString(), channel.sourceTimezone());
        }
        HotspotSubscriptionProviderProperties.ResolvedProviderConfig runtimeProviderConfig =
                providerProperties.resolveRuntimeProviderConfig(channel.rawConfigJson());
        String runtimeConfigJson = runtimeProviderConfig.configJson();
        JsonNode config = JsonPayloads.parseJson(runtimeConfigJson);
        return new com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO(
                channel.sourceKey(),
                channel.sourceName(),
                collectMode,
                channel.homeUrl(),
                runtimeConfigJson,
                firstNotBlank(JsonPayloads.textField(config, "sourceTimezone"), channel.sourceTimezone()),
                runtimeProviderConfig.trustedPrivateNetworkOrigin(),
                runtimeProviderConfig.responseTimeoutMillis(),
                runtimeProviderConfig.requestTimeoutMillis()
        );
    }

    private String normalizedCollectMode(String value) {
        String normalized = HotspotCollectModeEnum.normalize(value);
        return normalized.isBlank() ? HotspotCollectModeEnum.defaultValue() : normalized;
    }

    boolean hasExecutableConfig(HotspotFetchChannelDTO channel) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        String collectMode = normalizedCollectMode(safeChannel.collectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)
                || !collectionModeRegistry.supports(collectMode)) {
            return false;
        }
        var request = externalRequest(safeChannel, collectMode);
        return collectionModeRegistry.require(request.collectMode()).hasExecutableEndpoint(request);
    }

    private HotspotFetchResult attachBusinessContext(
            HotspotFetchChannelDTO channel,
            com.pip.studio.module.external.hotspot.HotspotFetchResult fetched,
            HotspotFailureEvidenceCandidateDTO evidenceCandidate,
            boolean fromPreview
    ) {
        com.pip.studio.module.external.hotspot.HotspotFetchResult safeResult = fetched == null
                ? com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                externalRequest(channel, normalizedCollectMode(channel.collectMode())),
                List.of(),
                "parse",
                true
        )
                : fetched;
        ChannelBusinessContext context = businessContext(channel);
        List<HotspotFetchedItem> items = safeResult.items().stream()
                .map(item -> attachBusinessContext(item, context, safeResult.fetchedAt()))
                .toList();
        String diagnosticJson = safeResult.diagnosticJson();
        if (fromPreview && JsonPayloads.parseJson(diagnosticJson) instanceof ObjectNode diagnostic) {
            // A bounded first page is not proof the whole feed was consumed.
            diagnostic.remove("outputCheckpoint");
            diagnosticJson = JsonPayloads.toJsonString(diagnostic);
        }
        return new HotspotFetchResult(
                fromPreview ? channel.sourceKey() : safeResult.sourceKey(),
                fromPreview ? channel.sourceName() : safeResult.sourceName(),
                channel.channelId(),
                channel.sourceKind(),
                channel.hotlistEnabled(),
                channel.subscriptionEnabled(),
                channel.inspirationType(),
                safeResult.fetchedAt(),
                items,
                safeResult.adapterVersion(),
                safeResult.configVersion(),
                safeResult.requestProfile(),
                safeResult.runtimeBudgetJson(),
                safeResult.fieldCoverageJson(),
                safeResult.partial(),
                safeResult.retryable(),
                safeResult.blockedStage(),
                safeResult.errorCode(),
                safeResult.errorMessage(),
                safeResult.rawPayloadDigest(),
                diagnosticJson,
                safeResult.notModified(),
                safeResult.statusCode(),
                safeResult.payloadBytes(),
                safeResult.durationMillis(),
                evidenceCandidate
        );
    }

    private ChannelBusinessContext businessContext(HotspotFetchChannelDTO channel) {
        JsonNode config = JsonPayloads.parseJson(channel.rawConfigJson());
        String sourceKey = firstNotBlank(JsonPayloads.textField(config, "sourceKey"), channel.sourceKey());
        return new ChannelBusinessContext(
                firstNotBlank(JsonPayloads.textField(config, "platformKey"), channel.platformKey()),
                sourceKey,
                firstNotBlank(JsonPayloads.textField(config, "boardKey"), channel.boardKey(), sourceKey),
                firstNotBlank(
                        JsonPayloads.textField(config, "collectionMode"),
                        channel.collectionMode(),
                        HotspotFetchedItem.COLLECTION_MODE_HOT_LIST
                ),
                firstNotBlank(JsonPayloads.textField(config, "timeWindow"), channel.timeWindow()),
                firstNotBlank(JsonPayloads.textField(config, "region"), channel.region()),
                firstNotBlank(JsonPayloads.textField(config, "language"), channel.language()),
                firstNotBlank(JsonPayloads.textField(config, "mediaType"), channel.mediaType()),
                firstPositive(JsonPayloads.intField(config, "sourceTopN"), channel.sourceTopN()),
                firstNotBlank(JsonPayloads.textField(config, "sourceTimezone"), channel.sourceTimezone()),
                "true".equalsIgnoreCase(JsonPayloads.textField(config, "queryMatched"))
        );
    }

    private HotspotFetchedItem attachBusinessContext(
            com.pip.studio.module.external.hotspot.HotspotFetchedItem item,
            ChannelBusinessContext context,
            String fetchedAt
    ) {
        if (item == null) {
            return null;
        }
        return new HotspotFetchedItem(
                item.title(),
                item.source(),
                context.platformKey(),
                context.sourceKey(),
                context.boardKey(),
                context.collectionMode(),
                context.timeWindow(),
                context.region(),
                context.language(),
                context.mediaType(),
                externalSourceItemKey(context.sourceKey(), item.externalId()),
                item.url(),
                item.canonicalUrl(),
                item.finalUrl(),
                item.clickUrl(),
                item.imageUrl(),
                item.coverSource(),
                item.coverConfidence(),
                item.coverFallbackReason(),
                item.hot(),
                item.rawHeatValue(),
                item.heatSignalType(),
                item.heatConfidence(),
                item.description(),
                item.publishedAt(),
                item.publishedAtRawText(),
                item.publishedAtSource(),
                item.publishedAtPrecision(),
                item.publishedAtConfidence(),
                fetchedAt,
                fetchedAt,
                context.sourceTimezone(),
                context.queryMatched(),
                item.externalId(),
                item.rankNo(),
                item.rankConfidence(),
                context.sourceTopN(),
                item.rawHeatText(),
                item.metricType(),
                item.metricUnit(),
                item.metricConfidence(),
                item.metricJson(),
                item.author(),
                item.mobileUrl(),
                item.extractPathJson(),
                item.fieldCoverageJson(),
                item.rawPayloadDigest(),
                item.contentFormat(),
                item.contentBody(),
                item.sourceUpdatedAt(),
                item.authors(),
                item.media(),
                item.sourceLifecycle()
        );
    }

    private String externalSourceItemKey(String sourceKey, String externalId) {
        String source = JsonPayloads.text(sourceKey);
        String external = JsonPayloads.text(externalId);
        if (source.isBlank() || external.isBlank()) {
            return "";
        }
        return compactSourceKey(source) + ":external:" + digest(external);
    }

    private String compactSourceKey(String value) {
        String key = JsonPayloads.text(value).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-");
        if (key.isBlank()) {
            return "unknown";
        }
        if (key.length() <= SOURCE_ITEM_KEY_SOURCE_PREFIX_LIMIT) {
            return key;
        }
        return key.substring(0, SOURCE_ITEM_KEY_SOURCE_PREFIX_LIMIT - 13) + "-" + digest(key).substring(0, 12);
    }

    private String digest(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(JsonPayloads.valueOrEmpty(value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes).substring(0, 24);
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
        }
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

    private int firstPositive(int first, Integer second) {
        if (first > 0) {
            return first;
        }
        return second == null ? 0 : Math.max(second, 0);
    }

    private record ChannelBusinessContext(
            String platformKey,
            String sourceKey,
            String boardKey,
            String collectionMode,
            String timeWindow,
            String region,
            String language,
            String mediaType,
            int sourceTopN,
            String sourceTimezone,
            boolean queryMatched
    ) {
    }
}
