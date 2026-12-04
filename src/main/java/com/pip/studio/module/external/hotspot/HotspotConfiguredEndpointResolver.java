package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 配置化热点渠道 endpoint 解析策略。
 */
public final class HotspotConfiguredEndpointResolver {

    private static final Pattern X_USER_ROUTE = Pattern.compile("/twitter/user/([A-Za-z0-9_]{1,15})/?");

    private HotspotConfiguredEndpointResolver() {
    }

    /** 普通 X 账号时间线的公开 Feed。带筛选参数的路由仍由 RSSHub 解释。 */
    public static String publicXTimelineFeedUrl(String providerType, String route) {
        if (!"rsshub".equals(providerType)) return "";
        var username = X_USER_ROUTE.matcher(route);
        return username.matches() ? "https://fxtwitter.com/" + username.group(1) + "/feed.xml" : "";
    }

    /**
     * 解析 RSS / Atom 来源 endpoint。
     *
     * @param config          rawConfigJson
     * @param fallbackEndpoint 兜底 endpoint
     * @return endpoint
     */
    public static String resolveFeedEndpointUrl(JsonNode config, String fallbackEndpoint) {
        return firstNotBlank(
                JsonPayloads.textField(config, "feedUrl"),
                JsonPayloads.textField(config, "rssUrl"),
                JsonPayloads.textField(config, "feed_url"),
                JsonPayloads.textField(config, "url"),
                fallbackEndpoint
        );
    }

    /**
     * 解析 JSON API 来源 endpoint。
     *
     * @param config rawConfigJson
     * @return endpoint
     */
    public static String resolveJsonEndpointUrl(JsonNode config) {
        return firstNotBlank(
                JsonPayloads.textField(config, "apiUrl"),
                JsonPayloads.textField(config, "api_url"),
                JsonPayloads.textField(config, "url")
        );
    }

    /**
     * 解析 HTML 来源 endpoint。
     *
     * @param config rawConfigJson
     * @return endpoint
     */
    public static String resolveHtmlEndpointUrl(JsonNode config) {
        return firstNotBlank(
                JsonPayloads.textField(config, "pageUrl"),
                JsonPayloads.textField(config, "page_url"),
                JsonPayloads.textField(config, "htmlUrl"),
                JsonPayloads.textField(config, "html_url"),
                JsonPayloads.textField(config, "url")
        );
    }

    /**
     * 解析任意配置化来源 endpoint，供 preflight 等非主来源请求复用。
     *
     * @param config endpoint 配置
     * @return endpoint
     */
    public static String resolveAnyConfiguredEndpointUrl(JsonNode config) {
        return firstNotBlank(
                resolveFeedEndpointUrl(config, ""),
                resolveJsonEndpointUrl(config),
                resolveHtmlEndpointUrl(config),
                resolveBridgeEndpointUrl(config)
        );
    }

    /**
     * 解析 RSSHub / rss-bridge 桥接来源 endpoint。
     *
     * @param config rawConfigJson
     * @return bridge feed endpoint
     */
    public static String resolveBridgeEndpointUrl(JsonNode config) {
        String endpoint = firstNotBlank(
                JsonPayloads.textField(bridgeNode(config), "feedUrl"),
                JsonPayloads.textField(bridgeNode(config), "rssUrl"),
                JsonPayloads.textField(bridgeNode(config), "url"),
                JsonPayloads.textField(config, "feedUrl"),
                JsonPayloads.textField(config, "rssUrl"),
                JsonPayloads.textField(config, "feed_url"),
                JsonPayloads.textField(config, "url")
        );
        if (!endpoint.isBlank()) {
            return endpoint;
        }
        String baseUrl = resolveBridgeInstanceUrl(config);
        String route = resolveBridgeRoute(config);
        if (baseUrl.isBlank() || route.isBlank()) {
            return "";
        }
        return baseUrl.replaceAll("/+$", "") + "/" + route.replaceAll("^/+", "");
    }

    /**
     * 解析 Bridge 实例 URL。
     *
     * @param config rawConfigJson
     * @return Bridge 实例 URL
     */
    public static String resolveBridgeInstanceUrl(JsonNode config) {
        JsonNode bridge = bridgeNode(config);
        return firstNotBlank(
                JsonPayloads.textField(bridge, "baseUrl"),
                JsonPayloads.textField(bridge, "bridgeBaseUrl"),
                JsonPayloads.textField(bridge, "instanceUrl"),
                JsonPayloads.textField(bridge, "bridgeInstanceUrl"),
                JsonPayloads.textField(config, "bridgeBaseUrl"),
                JsonPayloads.textField(config, "bridge_base_url"),
                JsonPayloads.textField(config, "bridgeUrl"),
                JsonPayloads.textField(config, "bridge_url")
        );
    }

    /**
     * 解析 Bridge 路由。
     *
     * @param config rawConfigJson
     * @return 标准化后的 Bridge 路由
     */
    public static String resolveBridgeRoute(JsonNode config) {
        JsonNode bridge = bridgeNode(config);
        return normalizeRoute(firstNotBlank(
                JsonPayloads.textField(bridge, "routeTemplate"),
                JsonPayloads.textField(bridge, "route"),
                JsonPayloads.textField(bridge, "path"),
                JsonPayloads.textField(config, "route"),
                JsonPayloads.textField(config, "path"),
                JsonPayloads.textField(config, "bridgeRoute"),
                JsonPayloads.textField(config, "bridge_route"),
                JsonPayloads.textField(config, "bridgePath"),
                JsonPayloads.textField(config, "bridge_path")
        ));
    }

    /**
     * 解析 Bridge 实例 key。
     *
     * @param config rawConfigJson
     * @return Bridge key
     */
    public static String resolveBridgeKey(JsonNode config) {
        JsonNode bridge = bridgeNode(config);
        return firstNotBlank(
                JsonPayloads.textField(bridge, "bridgeKey"),
                JsonPayloads.textField(config, "bridgeKey"),
                JsonPayloads.textField(config, "bridge_key")
        );
    }

    /**
     * 解析 Bridge 类型。
     *
     * @param config rawConfigJson
     * @return Bridge 类型
     */
    public static String resolveBridgeType(JsonNode config) {
        JsonNode bridge = bridgeNode(config);
        return firstNotBlank(
                JsonPayloads.textField(bridge, "bridgeType"),
                JsonPayloads.textField(config, "bridgeType"),
                JsonPayloads.textField(config, "bridge_type"),
                "bridge"
        );
    }

    /**
     * 解析 Bridge 路由白名单。
     *
     * @param config rawConfigJson
     * @return 标准化后的 route whitelist
     */
    private static List<String> bridgeRouteWhitelist(JsonNode config) {
        JsonNode bridge = bridgeNode(config);
        List<String> result = new ArrayList<>();
        appendRoutes(result, bridge == null ? null : bridge.get("routeWhitelist"));
        appendRoutes(result, bridge == null ? null : bridge.get("route_whitelist"));
        appendRoutes(result, config == null ? null : config.get("routeWhitelist"));
        appendRoutes(result, config == null ? null : config.get("route_whitelist"));
        return result.stream().distinct().toList();
    }

    /**
     * 判断 Bridge 路由是否通过白名单。
     *
     * @param config rawConfigJson
     * @return 是否允许请求 Bridge 实例
     */
    public static boolean bridgeRouteAllowed(JsonNode config) {
        return bridgeRouteAllowed(config, resolveBridgeRoute(config));
    }

    public static boolean bridgeRouteAllowed(JsonNode config, String route) {
        List<String> whitelist = bridgeRouteWhitelist(config);
        return route.isBlank() || whitelist.isEmpty() || whitelist.contains(route);
    }

    private static JsonNode bridgeNode(JsonNode config) {
        JsonNode bridge = config == null ? null : config.get("bridge");
        return bridge == null || !bridge.isObject() ? null : bridge;
    }

    private static void appendRoutes(List<String> routes, JsonNode node) {
        if (routes == null || node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(item -> {
                String route = normalizeRoute(JsonPayloads.nodeText(item));
                if (!route.isBlank()) {
                    routes.add(route);
                }
            });
            return;
        }
        String route = normalizeRoute(JsonPayloads.nodeText(node));
        if (!route.isBlank()) {
            routes.add(route);
        }
    }

    private static String normalizeRoute(String value) {
        String route = JsonPayloads.text(value);
        if (route.isBlank()) {
            return "";
        }
        return "/" + route.replaceAll("^/+", "");
    }

    private static String firstNotBlank(String... values) {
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
