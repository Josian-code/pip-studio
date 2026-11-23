package com.pip.studio.module.external.hotspot;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.Locale;

/**
 * Feed 正文候选判定。Feed 的 description 既可能是正文，也可能只是摘要或热度指标，
 * 这里统一保留来源语义，避免把所有文本都当成可阅读正文。
 */
public final class HotspotFeedContentPolicy {

    private static final int LONG_PLAIN_BODY_MIN_LENGTH = 320;
    private static final int VERY_LONG_PLAIN_BODY_MIN_LENGTH = 520;
    private static final int SHORT_STRUCTURED_BODY_MIN_LENGTH = 24;

    private HotspotFeedContentPolicy() {
    }

    /** Only rebuild a flattened X summary when its full text agrees with the source HTML. */
    public static String displaySummary(String pageUrl, String summary, String html) {
        if (html == null || summary == null || !summary.contains("Media") || !html.contains("video.twimg.com/")
                || pageUrl == null || !pageUrl.matches("(?i)https?://(?:www\\.)?(?:x|twitter)\\.com/\\w+/status/\\d+.*")) {
            return summary;
        }
        Element body = Jsoup.parseBodyFragment(html).body();
        if (!body.text().equals(summary.trim())) return summary;
        boolean changed = false;
        for (Element link : body.select("p > a:only-child[href^=https://video.twimg.com/]")) {
            Element p = link.parent();
            if (p != null && link.closest("blockquote") == null && p.select("img,video,audio").isEmpty()
                    && "Media".equals(p.text()) && "Media".equals(link.text())) {
                p.remove();
                changed = true;
            }
        }
        return changed ? body.text() : summary;
    }

    public static Selection selectRss(String title, String rawContent, String rawDescription) {
        Selection encoded = explicit(title, rawContent, "content-encoded");
        if (encoded.bodyAvailable()) {
            return encoded;
        }
        return description(title, rawDescription);
    }

    public static Selection selectAtom(String title, String rawContent, String rawSummary) {
        Selection content = explicit(title, rawContent, "atom-content");
        if (content.bodyAvailable()) {
            return content;
        }
        return description(title, rawSummary);
    }

    public static boolean isStructuredBody(String value) {
        String raw = clean(value);
        if (raw.isBlank()) {
            return false;
        }
        Document fragment = Jsoup.parseBodyFragment(raw);
        String text = HotspotTextSanitizer.cleanHtmlText(raw);
        if (text.isBlank() || HotspotTextSanitizer.looksLikeNonContentShell(text)) {
            return false;
        }
        int blockCount = fragment.select("p,div,section,article,br,blockquote,pre,li,table,figure,video,audio").size();
        boolean hasMeaningfulStructuredBlock = fragment
                .select("p,section,article,blockquote,pre,li,table,figure")
                .stream()
                .map(element -> HotspotTextSanitizer.cleanHtmlText(element.html()))
                .anyMatch(block -> block.length() >= SHORT_STRUCTURED_BODY_MIN_LENGTH
                        && HotspotTextSanitizer.hasMeaningfulText(block, ""));
        boolean hasMedia = !fragment.select("img,video,audio,source,iframe").isEmpty();
        return hasMeaningfulStructuredBlock
                || blockCount >= 2 && text.length() >= 80
                || blockCount >= 1 && text.length() >= LONG_PLAIN_BODY_MIN_LENGTH
                || text.length() >= VERY_LONG_PLAIN_BODY_MIN_LENGTH
                || hasMedia && text.length() >= 40;
    }

    public static boolean isTrustedSource(String source) {
        return switch (clean(source).toLowerCase(Locale.ROOT)) {
            case "content-encoded", "atom-content", "description" -> true;
            default -> false;
        };
    }

    private static Selection explicit(String title, String value, String source) {
        String candidate = clean(value);
        return validText(candidate, title)
                ? new Selection(candidate, source, true)
                : Selection.empty(source);
    }

    private static Selection description(String title, String value) {
        String candidate = clean(value);
        if (validText(candidate, title) && isStructuredBody(candidate)) {
            return new Selection(candidate, "description", true);
        }
        return new Selection("", candidate.isBlank() ? "none" : "summary", false);
    }

    private static boolean validText(String value, String title) {
        return !value.isBlank()
                && HotspotTextSanitizer.hasMeaningfulText(value, title)
                && !HotspotTextSanitizer.looksLikeNonContentShell(value);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    record Selection(String body, String source, boolean bodyAvailable) {
        Selection {
            body = body == null ? "" : body;
            source = source == null || source.isBlank() ? "none" : source;
        }

        static Selection empty(String source) {
            return new Selection("", source, false);
        }
    }
}
