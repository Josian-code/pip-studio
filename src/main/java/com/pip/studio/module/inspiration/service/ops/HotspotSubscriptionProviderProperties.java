package com.pip.studio.module.inspiration.service.ops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotConfiguredEndpointResolver;
import com.pip.studio.module.external.hotspot.XFeedRoute;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 系统 RSS 模板 Provider 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotspot.subscription-provider")
public class HotspotSubscriptionProviderProperties {

    /**
     * RSSHub 服务基址；用户只填写路由参数，不接触该地址。
     */
    private String rsshubBaseUrl = "";

    /** 使用启用了 HTML transform 的 RSSHub 实例执行网页转换。默认复用站内受控采集。 */
    private boolean nativeHtmlTransform;

    /**
     * RSS-Bridge 服务基址；用户只填写 Bridge 参数，不接触该地址。
     */
    private String rssBridgeBaseUrl = "";

    /**
     * 可信 RSSHub / RSS-Bridge 等待响应的最大时间，单位毫秒。
     */
    private int responseTimeoutMillis = 75000;

    /**
     * 可信 RSSHub / RSS-Bridge 单次请求总截止时间，单位毫秒。
     */
    private int requestTimeoutMillis = 90000;

    public String baseUrl(String providerType) {
        return switch (clean(providerType)) {
            case "rsshub" -> clean(rsshubBaseUrl);
            case "rss-bridge" -> clean(rssBridgeBaseUrl);
            default -> "";
        };
    }

    public static ObjectNode sourceConfig(String normalizedUrl, String sourceName) {
        ObjectNode config = JsonPayloads.objectNode();
        if (normalizedUrl.startsWith("rsshub://")) {
            config.put("providerType", "rsshub");
            config.put("route", "/" + normalizedUrl.substring("rsshub://".length()));
        } else {
            config.put("feedUrl", normalizedUrl);
        }
        config.put("sourceName", sourceName);
        return config;
    }

    public static ObjectNode templateSourceConfig(String url, String name, JsonNode template, JsonNode parameters) {
        if ("fxtwitter".equals(template.path("providerType").asText())) {
            ObjectNode config = sourceConfig(url, name);
            config.putObject("headers").put("User-Agent", "Pip-Studio/1.0 (RSS reader)");
            config.put("fxTwitterFeed", template.path("fxTwitterFeed").asText());
            if (parameters.has("count")) config.put("fxTwitterCount", parameters.path("count").asInt());
            return config;
        }
        if (!"rss-bridge".equals(parameters.path("providerType").asText())) return sourceConfig(url, name);
        ObjectNode config = JsonPayloads.objectNode();
        config.put("providerType", "rss-bridge");
        config.put("sourceName", name);
        config.put("bridgeName", template.path("bridgeName").asText(
                template.path("routeTemplate").asText(template.path("route").asText(""))));
        config.put("bridgeContext", template.path("bridgeContext").asText(""));
        ObjectNode bridgeParameters = ((ObjectNode) parameters).deepCopy();
        bridgeParameters.remove("providerType");
        config.set("bridgeParameters", bridgeParameters);
        return config;
    }

    /**
     * 将系统目录中的稳定 Provider 路由编译为当前环境可执行的 Feed URL。
     * Provider 基址只在运行时注入，不持久化到渠道配置。
     */
    public String resolveRuntimeConfig(String rawConfigJson) {
        return resolveRuntimeProviderConfig(rawConfigJson).configJson();
    }

    /**
     * 编译系统 Provider 路由，并返回仅在本次请求内有效的可信 Provider Origin。
     *
     * @param rawConfigJson 渠道持久化配置
     * @return 运行时配置和可信内网 Provider Origin
     */
    public ResolvedProviderConfig resolveRuntimeProviderConfig(String rawConfigJson) {
        JsonNode parsed = JsonPayloads.parseJson(rawConfigJson);
        if (!(parsed instanceof ObjectNode config) || config.path("requiresInstantiation").asBoolean(false)) {
            return new ResolvedProviderConfig(
                    JsonPayloads.blankDefault(rawConfigJson, "{}"),
                    "",
                    0,
                    0
            );
        }
        if (hasDirectFeedUrl(config)) {
            XFeedRoute x = XFeedRoute.fromFx(config.path("fxTwitterFeed").asText(""), config.path("feedUrl").asText(""));
            if (x == null || normalizedOrigin(baseUrl("rsshub")).isBlank()
                    || !HotspotConfiguredEndpointResolver.bridgeRouteAllowed(config, x.rssHubRoute())) {
                return new ResolvedProviderConfig(rawConfigJson, "", 0, 0);
            }
            // 仅运行时组合两个请求，模板实例的原始地址与订阅身份保持不变。
            config = config.deepCopy().retain("sourceName", "sourceTimezone", "maxResponseBytes", "feedParserPolicy",
                    "fetchCheckpoint", "fxTwitterFeed", "fxTwitterCount");
            config.put("providerType", "rsshub").put("route", x.rssHubRoute()).put("fxTwitterPrimaryUrl", x.fxUrl());
        }
        String providerType = firstNotBlank(
                JsonPayloads.textField(config, "runtimeProviderType"),
                JsonPayloads.textField(config, "providerType")
        )
                .toLowerCase(Locale.ROOT);
        String explicitBaseUrl = firstNotBlank(
                JsonPayloads.textField(config, "providerBaseUrl"),
                JsonPayloads.textField(config, "bridgeBaseUrl")
        );
        String route = firstNotBlank(JsonPayloads.textField(config, "route"), JsonPayloads.textField(config, "routeTemplate"));
        String publicFeed = HotspotConfiguredEndpointResolver.publicXTimelineFeedUrl(providerType, route);
        if (!publicFeed.isEmpty() && normalizedOrigin(baseUrl(providerType)).isBlank()
                && explicitBaseUrl.isBlank() && !config.has("bridge")
                && HotspotConfiguredEndpointResolver.bridgeRouteAllowed(config, route)) {
            // 旧 RSSHub 检查点包含请求地址和缓存标记，只能复用当前 Feed 的检查点。
            ObjectNode direct = config.deepCopy().retain("sourceName", "sourceTimezone", "maxResponseBytes", "feedParserPolicy");
            direct.put("feedUrl", publicFeed);
            direct.put("referer", publicFeed);
            direct.putObject("headers").put("User-Agent", "Pip-Studio/1.0 (RSS reader)");
            JsonNode checkpoint = config.path("fetchCheckpoint");
            if (publicFeed.equals(checkpoint.path("resolvedFeedUrl").asText())) direct.set("fetchCheckpoint", checkpoint);
            return new ResolvedProviderConfig(JsonPayloads.toJsonString(direct), "", 0, 0);
        }
        String providerBaseUrl = firstNotBlank(explicitBaseUrl, baseUrl(providerType));
        if (providerBaseUrl.isBlank()) {
            return new ResolvedProviderConfig(JsonPayloads.toJsonString(config), "", 0, 0);
        }
        String feedUrl = switch (providerType) {
            case "rsshub" -> rssHubFeedUrl(config, providerBaseUrl);
            case "rss-bridge" -> rssBridgeFeedUrl(config, providerBaseUrl);
            default -> "";
        };
        if (feedUrl.isBlank()) {
            return new ResolvedProviderConfig(JsonPayloads.toJsonString(config), "", 0, 0);
        }
        ObjectNode runtimeConfig = config.deepCopy();
        runtimeConfig.put("feedUrl", feedUrl);
        runtimeConfig.put("bridgeType", providerType);
        runtimeConfig.put("bridgeBaseUrl", trimTrailingSeparators(providerBaseUrl));
        if ("rsshub".equals(providerType)) {
            runtimeConfig.put("route", route);
        }
        String trustedOrigin = trustedProviderOrigin(providerType, providerBaseUrl);
        return new ResolvedProviderConfig(
                JsonPayloads.toJsonString(runtimeConfig),
                trustedOrigin,
                trustedOrigin.isBlank() ? 0 : responseTimeoutMillis,
                trustedOrigin.isBlank() ? 0 : requestTimeoutMillis
        );
    }

    private String trustedProviderOrigin(String providerType, String resolvedBaseUrl) {
        String configuredOrigin = normalizedOrigin(baseUrl(providerType));
        String resolvedOrigin = normalizedOrigin(resolvedBaseUrl);
        return !configuredOrigin.isBlank() && configuredOrigin.equals(resolvedOrigin)
                ? configuredOrigin
                : "";
    }

    private String normalizedOrigin(String value) {
        try {
            URI uri = URI.create(clean(value));
            String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
            String host = clean(uri.getHost()).replaceAll("\\.$", "").toLowerCase(Locale.ROOT);
            if ((!"http".equals(scheme) && !"https".equals(scheme)) || host.isBlank()) {
                return "";
            }
            int port = uri.getPort() > 0
                    ? uri.getPort()
                    : ("https".equals(scheme) ? 443 : 80);
            String normalizedHost = host.contains(":") ? "[" + host + "]" : host;
            return scheme + "://" + normalizedHost + ":" + port;
        } catch (Exception ignored) {
            return "";
        }
    }

    private String rssHubFeedUrl(JsonNode config, String providerBaseUrl) {
        String route = firstNotBlank(
                JsonPayloads.textField(config, "route"),
                JsonPayloads.textField(config, "routeTemplate")
        );
        if (route.isBlank() || (!route.startsWith(RssHubHtmlTransform.ROUTE) && containsTemplatePlaceholder(route))) {
            return "";
        }
        return trimTrailingSeparators(providerBaseUrl) + "/" + route.replaceAll("^/+", "");
    }

    private String rssBridgeFeedUrl(JsonNode config, String providerBaseUrl) {
        String bridgeName = firstNotBlank(
                JsonPayloads.textField(config, "bridgeName"),
                JsonPayloads.textField(config, "route"),
                JsonPayloads.textField(config, "routeTemplate")
        );
        if (bridgeName.isBlank() || containsTemplatePlaceholder(bridgeName)) {
            return "";
        }
        Map<String, String> query = new LinkedHashMap<>();
        query.put("action", "display");
        query.put("bridge", bridgeName);
        String context = clean(JsonPayloads.textField(config, "bridgeContext"));
        if (isNamedBridgeContext(context)) {
            query.put("context", context);
        }
        JsonNode bridgeParameters = config.path("bridgeParameters");
        if (bridgeParameters.isObject()) {
            bridgeParameters.fields().forEachRemaining(entry -> {
                String value = clean(JsonPayloads.nodeText(entry.getValue()));
                if (!value.isBlank()) {
                    query.put(entry.getKey(), value);
                }
            });
        }
        query.put("format", "Atom");
        String queryString = query.entrySet().stream()
                .map(entry -> urlEncode(entry.getKey()) + "=" + urlEncode(entry.getValue()))
                .reduce((left, right) -> left + "&" + right)
                .orElse("");
        return trimTrailingSeparators(providerBaseUrl) + "/?" + queryString;
    }

    private boolean isNamedBridgeContext(String bridgeContext) {
        String context = clean(bridgeContext);
        return !context.isBlank()
                && !"default".equalsIgnoreCase(context)
                && !"global".equalsIgnoreCase(context)
                && !context.chars().allMatch(Character::isDigit);
    }

    private boolean hasDirectFeedUrl(JsonNode config) {
        return !firstNotBlank(
                JsonPayloads.textField(config, "feedUrl"),
                JsonPayloads.textField(config, "rssUrl"),
                JsonPayloads.textField(config, "feed_url")
        ).isBlank();
    }

    private boolean containsTemplatePlaceholder(String value) {
        String text = clean(value);
        return text.contains("*")
                || text.matches(".*:[A-Za-z][A-Za-z0-9_-]*(?:\\{[^}]*})?\\??.*")
                || text.matches(".*\\{[^}]+}.*")
                || text.matches(".*\\$\\{[^}]+}.*");
    }

    private String trimTrailingSeparators(String value) {
        return clean(value).replaceAll("[?&/]+$", "");
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(clean(value), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Provider 路由运行时解析结果。
     *
     * @param configJson                  注入当前环境 Provider 地址后的请求配置
     * @param trustedPrivateNetworkOrigin 仅当地址精确匹配系统配置 Provider 时返回的可信 Origin
     * @param responseTimeoutMillis       可信 Provider 响应超时，非可信请求固定为 0
     * @param requestTimeoutMillis        可信 Provider 总截止时间，非可信请求固定为 0
     */
    public record ResolvedProviderConfig(
            String configJson,
            String trustedPrivateNetworkOrigin,
            int responseTimeoutMillis,
            int requestTimeoutMillis
    ) {

        public ResolvedProviderConfig {
            configJson = JsonPayloads.blankDefault(configJson, "{}");
            trustedPrivateNetworkOrigin = JsonPayloads.text(trustedPrivateNetworkOrigin);
            responseTimeoutMillis = Math.max(0, responseTimeoutMillis);
            requestTimeoutMillis = Math.max(0, requestTimeoutMillis);
        }
    }
}
