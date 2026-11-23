package com.pip.studio.module.inspiration.model.dto;

import org.jsoup.Jsoup;

import java.util.List;

/** Feed 正文中的原始链接，保留显示文字与点击地址的区别。 */
public record SocialPostLink(String text, String href, String parentPostText) {
    public static List<SocialPostLink> fromHtml(String html, String pageUrl) {
        if (html == null || html.length() > 32768 || !html.contains("<a") || pageUrl == null
                || !pageUrl.matches("(?i)https?://(?:www\\.)?(?:x|twitter)\\.com/\\w+/status/\\d+.*")) return List.of();
        var body = Jsoup.parseBodyFragment(html, pageUrl).body();
        var quote = body.selectFirst(":root > blockquote:last-child > a[href]:only-child");
        String parent = null;
        if (quote != null && quote.parent().text().equals(quote.text())
                && quote.absUrl("href").matches("(?i)https?://(?:www\\.)?(?:x|twitter)\\.com/(?!i/)[a-z0-9_]{1,15}/status/\\d+/?(?:[?#].*)?")) {
            var own = body.clone();
            own.selectFirst(":root > blockquote:last-child").remove();
            parent = com.pip.studio.module.external.hotspot.HotspotFeedContentPolicy.displaySummary(pageUrl, own.text(), own.html());
        }
        String parentText = parent;
        return body.select("a[href]").stream()
                .map(a -> new SocialPostLink(a.text(), a.absUrl("href"), a == quote ? parentText : null))
                .filter(a -> !a.text().isBlank() && (a.href().startsWith("https://") || a.href().startsWith("http://")))
                .limit(64).toList();
    }
}
