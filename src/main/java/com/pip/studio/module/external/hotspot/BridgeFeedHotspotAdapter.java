package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.enums.HotspotChannelBlockedStageEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;

import java.time.Instant;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * RSSHub / rss-bridge 桥接 Feed 热点 adapter。
 */
class BridgeFeedHotspotAdapter {

    private static final Pattern X_USER_ROUTE = Pattern.compile("/twitter/user/([A-Za-z0-9_]{1,15})/?");

    private final FeedHotspotAdapter feedAdapter;

    private BridgeFeedHotspotAdapter(
            Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader,
            HotspotFeedParsingClient feedParsingClient
    ) {
        this.feedAdapter = FeedHotspotAdapter.withRequestLoader(requestLoader, feedParsingClient);
    }

    /**
     * 创建自包含桥接 Feed adapter，用于 RSSHub / rss-bridge 路由解析。
     *
     * @param bodyLoader 响应体加载函数
     * @return 桥接 Feed adapter
     */
    public static BridgeFeedHotspotAdapter withBodyLoader(BiFunction<String, String, String> bodyLoader) {
        return withBodyLoader(bodyLoader, HotspotFeedParsingClient.localDefault());
    }

    /**
     * 创建使用统一双引擎解析编排的桥接 Feed adapter。
     *
     * @param bodyLoader         响应体加载函数
     * @param feedParsingClient Feed 解析编排
     * @return 桥接 Feed adapter
     */
    static BridgeFeedHotspotAdapter withBodyLoader(
            BiFunction<String, String, String> bodyLoader,
            HotspotFeedParsingClient feedParsingClient
    ) {
        return withRequestLoader(
                request -> new HotspotConfiguredRequest.Response(
                        bodyLoader.apply(request.url(), request.referer()),
                        java.util.Map.of(),
                        request.url()
                ),
                feedParsingClient
        );
    }

    /**
     * 创建保留完整请求安全上下文的桥接 Feed adapter。
     *
     * @param requestLoader      完整请求加载函数
     * @param feedParsingClient Feed 解析编排
     * @return 桥接 Feed adapter
     */
    static BridgeFeedHotspotAdapter withRequestLoader(
            Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> requestLoader,
            HotspotFeedParsingClient feedParsingClient
    ) {
        return new BridgeFeedHotspotAdapter(requestLoader, feedParsingClient);
    }

    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        JsonNode config = JsonPayloads.parseJson(safeChannel.rawConfigJson());
        BridgeConfig bridgeConfig = bridgeConfig(config);
        if (bridgeConfig.routeForbidden()) {
            return bridgeResult(
                    safeChannel,
                    List.of(),
                    true,
                    false,
                    HotspotChannelBlockedStageEnum.BRIDGE_ROUTE_FORBIDDEN.getValue(),
                    "bridge.route_forbidden",
                    "Bridge route is outside routeWhitelist",
                    "",
                    bridgeDiagnostic(bridgeConfig, "forbidden")
            );
        }
        if (bridgeConfig.endpointUrl().isBlank()) {
            return bridgeResult(
                    safeChannel,
                    List.of(),
                    true,
                    false,
                    HotspotChannelBlockedStageEnum.DISCOVER_URL.getValue(),
                    "bridge.endpoint_missing",
                    "Bridge endpoint is missing",
                    "",
                    bridgeDiagnostic(bridgeConfig, "missing_endpoint")
            );
        }
        HotspotSourceConfigContext sourceContext = HotspotSourceConfigContext.from(safeChannel, config, bridgeConfig.endpointUrl());
        String feedRawConfig = delegatedFeedConfig(sourceContext, bridgeConfig.endpointUrl(), config);
        var primary = new HotspotFetchChannelDTO(
                safeChannel.sourceKey(),
                safeChannel.sourceName(),
                HotspotCollectModeEnum.RSS.getValue(),
                safeChannel.homeUrl(),
                feedRawConfig,
                sourceContext.sourceTimezone(),
                safeChannel.trustedPrivateNetworkOrigin(),
                safeChannel.trustedProviderResponseTimeoutMillis(),
                safeChannel.trustedProviderRequestTimeoutMillis()
        );
        var username = X_USER_ROUTE.matcher(bridgeConfig.route());
        boolean publicTimeline = "rsshub".equals(bridgeConfig.bridgeType())
                && !JsonPayloads.text(safeChannel.trustedPrivateNetworkOrigin()).isEmpty() && username.matches();
        String usedEndpoint = bridgeConfig.endpointUrl();
        HotspotFetchResult feedResult;
        try {
            feedResult = feedAdapter.fetch(primary, limit);
        } catch (HotspotFetchEvidenceException ex) {
            if (!publicTimeline || ex.statusCode() != 503) throw ex;
            feedResult = null;
        }
        if (publicTimeline && (feedResult == null || (!feedResult.notModified() && feedResult.items().isEmpty()))) {
            usedEndpoint = "https://fxtwitter.com/" + username.group(1) + "/feed.xml";
            // 镜像使用独立的 RSS 阅读器请求，不转发主源的凭据、缓存校验头或内网信任。
            var mirrorConfig = JsonPayloads.objectNode().put("feedUrl", usedEndpoint);
            mirrorConfig.putObject("headers").put("User-Agent", "Pip-Studio/1.0 (RSS reader)");
            feedResult = feedAdapter.fetch(new HotspotFetchChannelDTO(primary.sourceKey(), primary.sourceName(),
                    primary.collectMode(), "", mirrorConfig.toString(),
                    primary.sourceTimezone()), limit);
        }
        return bridgeResult(
                safeChannel,
                feedResult.items(),
                feedResult.partial(),
                feedResult.retryable(),
                bridgeBlockedStage(feedResult),
                feedResult.errorCode(),
                feedResult.errorMessage(),
                feedResult.rawPayloadDigest(),
                bridgeDiagnostic(
                        bridgeConfig,
                        feedResult.partial() ? "route_failed" : "allowed",
                        feedResult.diagnosticJson(), usedEndpoint
                )
        );
    }

    private BridgeConfig bridgeConfig(JsonNode config) {
        String baseUrl = HotspotConfiguredEndpointResolver.resolveBridgeInstanceUrl(config);
        String route = HotspotConfiguredEndpointResolver.resolveBridgeRoute(config);
        return new BridgeConfig(
                HotspotConfiguredEndpointResolver.resolveBridgeKey(config),
                HotspotConfiguredEndpointResolver.resolveBridgeType(config),
                baseUrl,
                route,
                HotspotConfiguredEndpointResolver.resolveBridgeEndpointUrl(config),
                !HotspotConfiguredEndpointResolver.bridgeRouteAllowed(config)
        );
    }

    private String bridgeBlockedStage(HotspotFetchResult feedResult) {
        if (feedResult == null || !feedResult.partial()) {
            return "";
        }
        String stage = JsonPayloads.text(feedResult.blockedStage());
        if (HotspotChannelBlockedStageEnum.PARSE.getValue().equals(stage)) {
            return HotspotChannelBlockedStageEnum.BRIDGE_ROUTE_FAILED.getValue();
        }
        return stage;
    }

    private String delegatedFeedConfig(
            HotspotSourceConfigContext sourceContext,
            String endpointUrl,
            JsonNode originalConfig
    ) {
        JsonNode delegated = JsonPayloads.parseJson(sourceContext.feedRawConfig(endpointUrl));
        ObjectNode result = delegated instanceof ObjectNode objectNode
                ? objectNode
                : JsonPayloads.objectNode();
        JsonNode parserPolicy = originalConfig == null ? null : originalConfig.path("feedParserPolicy");
        if (parserPolicy != null && parserPolicy.isObject()) {
            result.set("feedParserPolicy", parserPolicy.deepCopy());
        }
        JsonNode headers = originalConfig == null ? null : originalConfig.path("headers");
        if (headers != null && headers.isObject()) {
            result.set("headers", headers.deepCopy());
        }
        JsonNode fetchCheckpoint = originalConfig == null ? null : originalConfig.path("fetchCheckpoint");
        if (fetchCheckpoint != null && fetchCheckpoint.isObject()) {
            result.set("fetchCheckpoint", fetchCheckpoint.deepCopy());
        }
        int maxResponseBytes = originalConfig == null
                ? 0
                : Math.max(0, originalConfig.path("maxResponseBytes").asInt(0));
        if (maxResponseBytes > 0) {
            result.put("maxResponseBytes", maxResponseBytes);
        }
        return JsonPayloads.toJsonString(result);
    }

    private ObjectNode bridgeDiagnostic(BridgeConfig config, String routeStatus) {
        return bridgeDiagnostic(config, routeStatus, "{}", config.endpointUrl());
    }

    private ObjectNode bridgeDiagnostic(
            BridgeConfig config,
            String routeStatus,
            String feedDiagnosticJson, String usedEndpoint
    ) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("bridgeKey", config.bridgeKey());
        diagnostic.put("bridgeType", config.bridgeType());
        diagnostic.put("bridgeRoute", config.route());
        diagnostic.put("bridgeInstanceUrl", config.instanceUrl());
        diagnostic.put("usedEndpoint", usedEndpoint);
        diagnostic.put("routeStatus", JsonPayloads.blankDefault(routeStatus, "unknown"));
        diagnostic.put("failoverUsed", !config.endpointUrl().equals(usedEndpoint));
        JsonNode feedDiagnostic = JsonPayloads.parseJson(feedDiagnosticJson);
        if (feedDiagnostic != null && feedDiagnostic.isObject()) {
            diagnostic.set("feedDiagnostic", feedDiagnostic);
            JsonNode parserDiagnostic = feedDiagnostic.path("feedParser");
            if (parserDiagnostic.isObject()) {
                diagnostic.set("feedParser", parserDiagnostic);
            }
        }
        return diagnostic;
    }

    private HotspotFetchResult bridgeResult(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchedItem> items,
            boolean partial,
            boolean retryable,
            String blockedStage,
            String errorCode,
            String errorMessage,
            String rawPayloadDigest,
            JsonNode diagnostic
    ) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        return new HotspotFetchResult(
                safeChannel.sourceKey(),
                safeChannel.sourceName(),
                Instant.now().toString(),
                items,
                "java-adapter-v2",
                "hotspot-source-profile-v2",
                "bridge_feed",
                "{}",
                "{}",
                partial,
                retryable,
                blockedStage,
                errorCode,
                errorMessage,
                rawPayloadDigest,
                diagnostic == null ? "{}" : diagnostic.toString()
        );
    }

    private record BridgeConfig(
            String bridgeKey,
            String bridgeType,
            String instanceUrl,
            String route,
            String endpointUrl,
            boolean routeForbidden
    ) {
    }
}
