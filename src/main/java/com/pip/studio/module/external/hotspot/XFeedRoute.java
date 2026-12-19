package com.pip.studio.module.external.hotspot;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** 仅映射两个服务都能表达的公开 X 订阅。不能丢掉翻译、敏感内容过滤等参数。 */
public record XFeedRoute(String fxUrl, String rssHubRoute) {
    private static final Pattern ACCOUNT = Pattern.compile(
            "https://fxtwitter\\.com/([A-Za-z0-9_]{1,15})/(feed|media)\\.xml(?:\\?(.+))?");
    private static final Pattern TRENDS = Pattern.compile(
            "https://api\\.fxtwitter\\.com/2/trends(?:\\?count=(?:[1-9]|[1-4][0-9]|50))?");
    private static final Pattern USER = Pattern.compile(
            "/twitter/(user|media)/([A-Za-z0-9_]{1,15})(?:/(includeReplies=true|include_replies)?)?");

    public enum AccessIssue { GUEST_UNAVAILABLE, ACCESS_DENIED, AUTH_REQUIRED, UNKNOWN }

    /** RSSHub 将多种上游错误包装成 503。只识别已知提示，不向调用方返回响应正文。 */
    public static AccessIssue accessIssue(HotspotFetchEvidenceException failure) {
        if (failure.statusCode() != 503) return AccessIssue.UNKNOWN;
        String body = new String(failure.evidencePayload().payloadBytes(), StandardCharsets.UTF_8);
        if (body.contains("x.com shows guests no account")) return AccessIssue.GUEST_UNAVAILABLE;
        if (body.contains("Twitter API error: 403")) return AccessIssue.ACCESS_DENIED;
        if (body.contains("No valid Twitter token found")) return AccessIssue.AUTH_REQUIRED;
        return AccessIssue.UNKNOWN;
    }

    public static XFeedRoute fromFx(String kind, String url) {
        if ("trends".equals(kind) && TRENDS.matcher(url).matches()) {
            return new XFeedRoute(url, "/twitter/trends");
        }
        var account = ACCOUNT.matcher(url);
        if (!"rss".equals(kind) || !account.matches()) return null;
        boolean media = "media".equals(account.group(2));
        boolean replies = false;
        if (account.group(3) != null) {
            for (String parameter : account.group(3).split("&", -1)) {
                if ("with_replies=1".equals(parameter)) replies = true;
                else if (!parameter.matches("count=(?:[1-9][0-9]?|100)|with_replies=0|safe=0")) return null;
            }
        }
        if (media && replies) return null;
        return new XFeedRoute(url, (media ? "/twitter/media/" : "/twitter/user/") + account.group(1)
                + (replies ? "/includeReplies=true" : ""));
    }

    /** 普通 X 账号时间线的公开 Feed。带筛选参数的路由仍由 RSSHub 解释。 */
    public static String publicXTimelineFeedUrl(String providerType, String route) {
        if (!"rsshub".equals(providerType) || !route.startsWith("/twitter/user/")) return "";
        XFeedRoute x = fromRssHub(route);
        return x != null && !x.fxUrl().contains("?") ? x.fxUrl() : "";
    }

    static XFeedRoute fromRssHub(String route) {
        if ("/twitter/trends".equals(route) || "/twitter/trends/1".equals(route)) {
            return new XFeedRoute("https://api.fxtwitter.com/2/trends", route);
        }
        var user = USER.matcher(route);
        if (!user.matches()) return null;
        boolean media = "media".equals(user.group(1));
        boolean replies = user.group(3) != null;
        if (media && replies) return null;
        return new XFeedRoute("https://fxtwitter.com/" + user.group(2) + (media ? "/media.xml" : "/feed.xml")
                + (replies ? "?with_replies=1" : ""), route);
    }
}
