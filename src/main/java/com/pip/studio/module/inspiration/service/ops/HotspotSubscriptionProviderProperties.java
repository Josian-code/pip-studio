package com.pip.studio.module.inspiration.service.ops;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.XFeedRoute;
import com.pip.studio.module.external.hotspot.RssHubPublicFeed;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Locale;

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

    /** RSSHub 冷路由响应和单次请求总截止时间，单位为毫秒。 */
    private int responseTimeoutMillis = 75000;
    private int requestTimeoutMillis = 90000;

    /** 将规范订阅地址转成可持久化配置，实例地址仅在采集时注入。 */
    public static ObjectNode sourceConfig(String url, String name) {
        if (url == null || !url.startsWith("rsshub://")) throw invalidRoute();
        String route = "/" + url.substring("rsshub://".length());
        requireRoute(route);
        return JsonPayloads.objectNode().put("providerType", "rsshub").put("route", route).put("sourceName", name);
    }

    /** 校验已实例化的 RSSHub 路由，禁止绝对地址、路径穿越或未展开的参数。 */
    public static void requireRoute(String route) {
        try {
            URI uri = URI.create(route);
            RssHubPublicFeed.target(route);
            if (!route.startsWith("/") || route.startsWith("//") || uri.getRawFragment() != null
                    || uri.getPath().length() < 2 || uri.getPath().contains("\\")
                    || uri.getPath().matches("(?s).*/\\.{1,2}(/.*)?")
                    || uri.getRawPath().matches(".*/:[A-Za-z_].*")
                    || !route.matches("/[a-zA-Z0-9_.-]+(?:[/?].*)?")) throw invalidRoute();
        } catch (IllegalArgumentException ex) {
            throw invalidRoute();
        }
    }

    /** X 专用模板只接受固定服务的公开接口。 */
    public static boolean isXFeed(JsonNode config) {
        String url = config.path("feedUrl").asText("");
        String kind = config.path("fxTwitterFeed").asText("");
        return switch (kind) {
            case "rss" -> url.matches("https://fxtwitter\\.com/[A-Za-z0-9_]{1,15}/(media|feed)\\.xml(\\?[^#]*)?");
            case "articles", "following", "followers", "profile" ->
                    url.matches("https://api\\.fxtwitter\\.com/2/profile/[A-Za-z0-9_]{1,15}"
                            + ("profile".equals(kind) ? "" : "/" + kind) + "(\\?[^#]*)?");
            case "trends" -> url.matches("https://api\\.fxtwitter\\.com/2/trends(\\?[^#]*)?");
            case "status", "conversation", "thread", "reposts" ->
                    url.matches("https://api\\.fxtwitter\\.com/2/" + ("reposts".equals(kind) ? "status" : kind)
                            + "/[0-9]{1,20}" + ("reposts".equals(kind) ? "/reposts" : "") + "(\\?[^#]*)?");
            default -> false;
        };
    }

    public static ObjectNode templateSourceConfig(String url, String name, JsonNode template, JsonNode parameters) {
        if (!"fxtwitter".equals(template.path("providerType").asText())) return sourceConfig(url, name);
        ObjectNode config = JsonPayloads.objectNode().put("feedUrl", url).put("sourceName", name);
        config.putObject("headers").put("User-Agent", "Pip-Studio/1.0 (RSS reader)");
        config.put("fxTwitterFeed", template.path("fxTwitterFeed").asText());
        if (parameters.has("count")) config.put("fxTwitterCount", parameters.path("count").asInt());
        if (!isXFeed(config)) throw invalidRoute();
        return config;
    }

    private static BusinessException invalidRoute() {
        return new BusinessException(Code.REQUEST_BODY_INVALID, "请输入有效的 rsshub:// 路由");
    }

    /** 编译当前环境的 RSSHub 请求，永远不采用来源提供的请求地址或实例基址。 */
    public ResolvedProviderConfig resolveRuntimeProviderConfig(String rawConfigJson) {
        JsonNode config = JsonPayloads.parseJson(rawConfigJson);
        if (isXFeed(config)) {
            ObjectNode fx = ((ObjectNode) config).deepCopy().retain("sourceName", "sourceTimezone", "feedUrl",
                    "fxTwitterFeed", "fxTwitterCount", "fetchCheckpoint", "maxResponseBytes");
            XFeedRoute route = XFeedRoute.fromFx(fx.path("fxTwitterFeed").asText(), fx.path("feedUrl").asText());
            if (route == null || normalizedOrigin(rsshubBaseUrl).isEmpty()) {
                fx.putObject("headers").put("User-Agent", "Pip-Studio/1.0 (RSS reader)");
                return new ResolvedProviderConfig(fx.toString(), "", 0, 0);
            }
            fx.remove("feedUrl");
            config = fx.put("providerType", "rsshub").put("route", route.rssHubRoute())
                    .put("fxTwitterPrimaryUrl", route.fxUrl());
        }
        if (!"rsshub".equals(config.path("providerType").asText()) || config.has("runtimeProviderType")
                || config.has("feedUrl") || config.has("providerBaseUrl") || config.has("bridgeBaseUrl")
                || config.path("requiresInstantiation").asBoolean(false)) throw invalidRoute();
        String route = config.path("route").asText("");
        requireRoute(route);
        // /rss/ 只需要已有的 RSS 阅读器，公网地址始终经过逐跳校验，无需打开实例的任意域名代理。
        if (route.startsWith(RssHubPublicFeed.FEED)) {
            ObjectNode feed = ((ObjectNode) config).deepCopy().retain("sourceName", "sourceTimezone", "fetchCheckpoint");
            feed.put("feedUrl", RssHubPublicFeed.target(route)).put("route", route);
            return new ResolvedProviderConfig(feed.toString(), "", 0, 0);
        }
        String base = clean(rsshubBaseUrl).replaceAll("/+$", "");
        String origin = normalizedOrigin(base);
        String timeline = XFeedRoute.publicXTimelineFeedUrl("rsshub", route);
        if (origin.isEmpty() && !timeline.isEmpty()) {
            ObjectNode fx = templateSourceConfig(timeline, config.path("sourceName").asText(""),
                    JsonPayloads.objectNode().put("providerType", "fxtwitter").put("fxTwitterFeed", "rss"), config);
            JsonNode checkpoint = config.path("fetchCheckpoint");
            if (timeline.equals(checkpoint.path("resolvedFeedUrl").asText())) fx.set("fetchCheckpoint", checkpoint);
            return new ResolvedProviderConfig(fx.toString(), "", 0, 0);
        }
        if (origin.isEmpty() || base.contains("?") || base.contains("#") || URI.create(base).getUserInfo() != null) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "未配置有效的 RSSHub 实例地址");
        }
        ObjectNode runtime = ((ObjectNode) config).deepCopy().retain("sourceName", "sourceTimezone",
                "maxResponseBytes", "fetchCheckpoint", "providerType", "route");
        if (config.has("fxTwitterPrimaryUrl")) {
            runtime.put("fxTwitterPrimaryUrl", config.path("fxTwitterPrimaryUrl").asText())
                    .put("fxTwitterFeed", config.path("fxTwitterFeed").asText())
                    .put("fxTwitterCount", config.path("fxTwitterCount").asInt());
        }
        runtime.put("feedUrl", base + route);
        return new ResolvedProviderConfig(runtime.toString(), origin, responseTimeoutMillis, requestTimeoutMillis);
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
