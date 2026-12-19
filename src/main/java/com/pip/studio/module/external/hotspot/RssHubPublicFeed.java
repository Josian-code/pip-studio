package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.jsoup.Jsoup;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** RSSHub 的原生订阅和网页转换路由。嵌入地址不得继承 RSSHub 实例的内网信任。 */
public final class RssHubPublicFeed {
    public static final String FEED = "/rss/";
    public static final String HTML = "/rsshub/transform/html/";
    private static final Set<String> FEED_TYPES = Set.of("application/rss+xml", "application/atom+xml", "application/rdf+xml");

    private RssHubPublicFeed() {}

    public static String subscriptionUrl(String url) {
        if (url.startsWith("rsshub://")) return url;
        String target = publicUrl(url);
        if (target.matches("https://(?:www\\.)?youtube\\.com/feeds/videos\\.xml\\?channel_id=UC[\\w-]{22}")) {
            return "rsshub://youtube/channel/" + target.substring(target.indexOf('=') + 1);
        }
        if (target.startsWith("https://rsshub.app/")) return "rsshub://" + target.substring("https://rsshub.app/".length());
        return "rsshub:/" + FEED + URLEncoder.encode(target, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static String target(String route) {
        if (!route.startsWith(FEED) && !route.startsWith(HTML)) return "";
        boolean html = route.startsWith(HTML);
        String[] parts = route.substring(html ? HTML.length() : FEED.length()).split("/", -1);
        if (parts.length != (html ? 2 : 1) || route.contains("?") || (html && parts[1].isBlank())) throw invalid();
        try {
            return publicUrl(URLDecoder.decode(parts[0], StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
    }

    private static String publicUrl(String value) {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            if (!Set.of("https", "http").contains(uri.getScheme()) || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null || value.length() > 3000
                    || (uri.getPort() != -1 && uri.getPort() != ("https".equals(uri.getScheme()) ? 443 : 80))
                    || !host.matches("[a-z0-9.-]+\\.[a-z][a-z0-9-]+")
                    || host.matches(".*\\.(localhost|local|internal|lan|home|onion|invalid)")
                    || host.matches("(.+\\.)?(x\\.com|twitter\\.com|fxtwitter\\.com|rss-bridge\\.org)")) throw invalid();
            return value;
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
    }

    /** 只读页面声明的标准 Feed，最多跳转一次，不把普通网页当成 RSS。 */
    static List<String> discover(HotspotConfiguredRequest.Response response) {
        String body = response.body();
        String prefix = body.substring(0, Math.min(1024, body.length())).toLowerCase(Locale.ROOT);
        if (prefix.matches("(?s).*<(?:rss|feed|rdf:rdf)(?:\\s|>).*")) return List.of();
        if (!prefix.contains("<html") && !prefix.contains("<!doctype html") && !prefix.contains("<head")
                && !response.firstHeaderValue("Content-Type").toLowerCase(Locale.ROOT).contains("text/html")) return List.of();
        var document = Jsoup.parse(body, response.finalUrl());
        var feeds = new LinkedHashSet<String>();
        for (var link : document.select("head link[rel=alternate][href][type]")) {
            String mime = link.attr("type").split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            if (!FEED_TYPES.contains(mime)) continue;
            String url = link.absUrl("href");
            if (url.isBlank() || url.equals(response.finalUrl())) continue;
            try {
                feeds.add(publicUrl(url));
            } catch (BusinessException ignored) {
                // 跳过无效候选，继续检查同一网页声明的其他公开订阅。
            }
            if (feeds.size() == 20) break;
        }
        if (!feeds.isEmpty()) return List.copyOf(feeds);
        throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, "网页没有声明 RSS 或 Atom，请选择「网页转 RSS」并填写列表规则");
    }

    private static BusinessException invalid() {
        return new BusinessException(Code.REQUEST_BODY_INVALID, "请填写公开的 HTTP(S) 订阅地址，X 请使用专用模板");
    }
}
