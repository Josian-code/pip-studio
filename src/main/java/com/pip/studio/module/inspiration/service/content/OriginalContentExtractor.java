package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.external.hotspot.HotspotContentFallbackWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotReadabilityWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.WebArticleClient;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 原文正文抽取器。按质量依次使用 Readability、Trafilatura 和隔离浏览器，保留本地 Jsoup 基线。
 */
@Service
@RequiredArgsConstructor
public class OriginalContentExtractor {

    private static final int MAX_CONTENT_BYTES = 512 * 1024;
    private static final int MAX_MEDIA = 24;
    private static final BigDecimal FALLBACK_QUALITY_THRESHOLD = new BigDecimal("0.5800");
    private static final String ARTICLE_BODY_SELECTOR = String.join(",",
            "[itemprop=articleBody]",
            ".article-body",
            ".article-content",
            ".article__content",
            ".post-content",
            ".post__content",
            ".entry-content",
            ".story-body"
    );
    private static final String CONTENT_NOISE_SELECTOR = String.join(",",
            "script", "style", "nav", "footer", "header", "aside", "noscript", "iframe", "form",
            "button", "input", "select", "textarea", "dialog", "[role=dialog]", "[role=navigation]",
            "[class~=comment]", "[class*=comment-]", "[class*=comment_]", "[class*=comments]",
            "[id=comment]", "[id^=comment-]", "[id^=comment_]", "[id*=comments]",
            "[class*=reaction]", "[class*=popover]",
            "[class*=toolbar]", "[class*=related]", "[class*=recommend]", "[class*=share]",
            "[class*=newsletter]", "[class*=subscribe]", "[class*=subscription]",
            "[class*=advertisement]", "[class*=ad-slot]", "[class*=ad_slot]",
            "[class*=sidebar]", "[class*=breadcrumb]", "[class*=author-card]", "[class*=author_card]",
            "[class*=pagination]", "[class*=pager]", "[class*=promo]", "[class*=outbrain]",
            "[id*=newsletter]", "[id*=subscribe]", "[id*=advertisement]", "[id*=sidebar]",
            "[id*=breadcrumb]", "[id*=pagination]",
            ".article__footer", ".article__bar__wrapper", ".article__directory__wrapper"
    );

    private final WebArticleClient webArticleClient;
    private final HotspotReadabilityWorkerClient readabilityWorkerClient;
    private HotspotContentFallbackWorkerClient fallbackWorkerClient;

    /** 注入受控 Trafilatura 和浏览器降级 Worker。 */
    @Autowired(required = false)
    public void setFallbackWorkerClient(HotspotContentFallbackWorkerClient fallbackWorkerClient) {
        this.fallbackWorkerClient = fallbackWorkerClient;
    }

    /**
     * 安全抓取网页并提取清洗正文。
     */
    public ExtractionResult extract(String sourceUrl) {
        WebArticleClient.ArticleResponse response = webArticleClient.fetch(sourceUrl);
        Document document = Jsoup.parse(clean(response.html()), clean(response.finalUrl()));
        String canonicalUrl = firstNotBlank(
                absUrl(document.selectFirst("link[rel=canonical]"), "href"),
                absoluteUrl(meta(document, "property", "og:url"), response.finalUrl()),
                response.finalUrl()
        );
        String coverUrl = firstNotBlank(
                absoluteUrl(meta(document, "property", "og:image"), response.finalUrl()),
                absoluteUrl(meta(document, "name", "twitter:image"), response.finalUrl())
        );
        HotspotReadabilityWorkerClient.ReadabilityResult readability = readabilityWorkerClient
                .extract(response.finalUrl(), response.html())
                .orElse(null);
        String rawBody;
        String title;
        String author;
        String language;
        String summary;
        String extractor;
        String extractorVersion;
        if (readability != null && !clean(readability.content()).isBlank()) {
            rawBody = readability.content();
            title = firstNotBlank(readability.title(), document.title());
            author = firstNotBlank(readability.byline(), meta(document, "name", "author"));
            language = firstNotBlank(readability.lang(), document.select("html").attr("lang"));
            summary = firstNotBlank(readability.excerpt(), meta(document, "name", "description"));
            extractor = "mozilla-readability";
            extractorVersion = firstNotBlank(readability.version(), "worker");
        } else {
            Element content = firstElement(
                    document.selectFirst(ARTICLE_BODY_SELECTOR),
                    document.selectFirst("article"),
                    document.selectFirst("main"),
                    document.selectFirst("[role=main]")
            );
            rawBody = content == null ? "" : content.html();
            title = firstNotBlank(
                    meta(document, "property", "og:title"),
                    document.select("h1").text(),
                    document.title()
            );
            author = firstNotBlank(
                    meta(document, "name", "author"),
                    meta(document, "property", "article:author")
            );
            language = document.select("html").attr("lang");
            summary = firstNotBlank(
                    meta(document, "name", "description"),
                    meta(document, "property", "og:description")
            );
            extractor = "jsoup-article-fallback";
            extractorVersion = "1";
        }
        ContentCandidate selected = candidate(
                rawBody, title, author, language, summary, extractor, extractorVersion,
                response.finalUrl(), canonicalUrl, coverUrl
        );
        if (fallbackWorkerClient != null && selected.quality().compareTo(FALLBACK_QUALITY_THRESHOLD) < 0) {
            ContentCandidate current = selected;
            selected = chooseBetter(current, fallbackWorkerClient
                    .extractWithTrafilatura(response.finalUrl(), response.html())
                    .map(value -> candidate(value, current))
                    .orElse(null));
        }
        if (fallbackWorkerClient != null && selected.quality().compareTo(FALLBACK_QUALITY_THRESHOLD) < 0) {
            ContentCandidate current = selected;
            selected = chooseBetter(current, fallbackWorkerClient
                    .extractWithBrowser(response.finalUrl())
                    .map(value -> candidate(value, current))
                    .orElse(null));
        }
        String body = selected.body();
        String plainText = selected.plainText();
        BigDecimal quality = selected.quality();
        String status = plainText.length() >= 240 ? "ready" : "partial";
        List<HotspotSourceMediaDTO> media = media(
                body,
                selected.finalUrl(),
                selected.coverUrl(),
                mediaSource(selected.extractor())
        );
        return new ExtractionResult(
                response.requestUrl(),
                selected.finalUrl(),
                selected.canonicalUrl(),
                HotspotTextSanitizer.cleanText(selected.title()),
                HotspotTextSanitizer.cleanText(selected.author()),
                HotspotTextSanitizer.cleanText(selected.language()),
                HotspotTextSanitizer.summary(selected.summary(), 480),
                selected.format(),
                body,
                body.getBytes(StandardCharsets.UTF_8).length,
                sha256(body),
                selected.coverUrl(),
                media,
                selected.extractor(),
                selected.extractorVersion(),
                quality,
                status,
                LocalDateTime.now()
        );
    }

    private ContentCandidate candidate(
            String rawBody,
            String title,
            String author,
            String language,
            String summary,
            String extractor,
            String extractorVersion,
            String finalUrl,
            String canonicalUrl,
            String coverUrl
    ) {
        String cleanedBody = removeContentNoise(rawBody, finalUrl);
        HotspotTextSanitizer.SanitizedContent sanitized = HotspotTextSanitizer.sanitizeContent(
                cleanedBody,
                "html",
                finalUrl
        );
        String body = truncateUtf8(sanitized.body(), MAX_CONTENT_BYTES);
        String plainText = HotspotTextSanitizer.cleanHtmlText(body);
        return new ContentCandidate(
                body,
                plainText,
                sanitized.format(),
                title,
                author,
                language,
                summary,
                extractor,
                extractorVersion,
                finalUrl,
                canonicalUrl,
                coverUrl,
                quality(plainText, body)
        );
    }

    private String removeContentNoise(String body, String baseUrl) {
        Document fragment = Jsoup.parseBodyFragment(clean(body), clean(baseUrl));
        fragment.select(CONTENT_NOISE_SELECTOR).remove();
        return fragment.body().html();
    }

    private ContentCandidate candidate(
            HotspotContentFallbackWorkerClient.FallbackResult value,
            ContentCandidate fallback
    ) {
        String finalUrl = firstNotBlank(value.finalUrl(), fallback.finalUrl());
        return candidate(
                value.content(),
                firstNotBlank(value.title(), fallback.title()),
                firstNotBlank(value.author(), fallback.author()),
                firstNotBlank(value.lang(), fallback.language()),
                firstNotBlank(value.excerpt(), fallback.summary()),
                firstNotBlank(value.extractor(), "content-fallback-worker"),
                firstNotBlank(value.version(), "worker"),
                finalUrl,
                firstNotBlank(value.canonicalUrl(), fallback.canonicalUrl(), finalUrl),
                firstNotBlank(value.coverUrl(), fallback.coverUrl())
        );
    }

    private ContentCandidate chooseBetter(ContentCandidate current, ContentCandidate candidate) {
        if (candidate == null || clean(candidate.body()).isBlank()) {
            return current;
        }
        return candidate.quality().compareTo(current.quality()) > 0 ? candidate : current;
    }

    private List<HotspotSourceMediaDTO> media(
            String body,
            String baseUrl,
            String coverUrl,
            String mediaSource
    ) {
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        if (!clean(coverUrl).isBlank()) {
            urls.add(clean(coverUrl));
        }
        Document fragment = Jsoup.parseBodyFragment(clean(body), clean(baseUrl));
        for (Element image : fragment.select("img[src]")) {
            String url = firstNotBlank(image.absUrl("src"), image.attr("src"));
            if (!url.isBlank()) {
                urls.add(url);
            }
            if (urls.size() >= MAX_MEDIA) {
                break;
            }
        }
        List<HotspotSourceMediaDTO> result = new ArrayList<>();
        for (String url : urls) {
            result.add(new HotspotSourceMediaDTO(
                    "image", url, mediaSource, "", "", 0L, 0L, 0, 0
            ));
        }
        return List.copyOf(result);
    }

    private String mediaSource(String extractor) {
        String value = clean(extractor);
        if (value.startsWith("mozilla-readability")) {
            return "page_readability";
        }
        if (value.startsWith("trafilatura")) {
            return "page_trafilatura";
        }
        if (value.startsWith("playwright")) {
            return "page_browser";
        }
        return "page_jsoup";
    }

    private BigDecimal quality(String text, String html) {
        int textLength = clean(text).length();
        if (textLength == 0) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        int paragraphs = Jsoup.parseBodyFragment(clean(html)).select("p").size();
        double lengthScore = Math.min(1D, textLength / 2400D);
        double paragraphScore = Math.min(1D, paragraphs / 8D);
        double score = 0.25D + lengthScore * 0.55D + paragraphScore * 0.20D;
        return BigDecimal.valueOf(Math.min(1D, score)).setScale(4, RoundingMode.HALF_UP);
    }

    private String truncateUtf8(String value, int maxBytes) {
        String text = clean(value);
        if (text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return text;
        }
        int low = 0;
        int high = text.length();
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (text.substring(0, mid).getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        int paragraphBoundary = text.lastIndexOf("</p>", low);
        int end = paragraphBoundary > low / 2 ? paragraphBoundary + 4 : low;
        return text.substring(0, end).strip();
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(clean(value).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("正文指纹生成失败", ex);
        }
    }

    private String meta(Document document, String attribute, String value) {
        Element element = document == null ? null : document.selectFirst("meta[" + attribute + "=" + value + "]");
        return element == null ? "" : clean(element.attr("content"));
    }

    private String absUrl(Element element, String attribute) {
        return element == null ? "" : clean(element.absUrl(attribute));
    }

    private String absoluteUrl(String value, String baseUrl) {
        String candidate = clean(value);
        if (candidate.isBlank()) {
            return "";
        }
        try {
            return java.net.URI.create(clean(baseUrl)).resolve(candidate).toString();
        } catch (Exception ignored) {
            return candidate;
        }
    }

    private Element firstElement(Element... values) {
        if (values != null) {
            for (Element value : values) {
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    private String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (!clean(value).isBlank()) {
                    return clean(value);
                }
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record ExtractionResult(
            String requestUrl,
            String finalUrl,
            String canonicalUrl,
            String title,
            String author,
            String language,
            String summary,
            String contentFormat,
            String contentBody,
            int contentSizeBytes,
            String contentFingerprint,
            String coverUrl,
            List<HotspotSourceMediaDTO> media,
            String extractor,
            String extractorVersion,
            BigDecimal quality,
            String status,
            LocalDateTime fetchedTime
    ) {
    }

    private record ContentCandidate(
            String body,
            String plainText,
            String format,
            String title,
            String author,
            String language,
            String summary,
            String extractor,
            String extractorVersion,
            String finalUrl,
            String canonicalUrl,
            String coverUrl,
            BigDecimal quality
    ) {
    }
}
