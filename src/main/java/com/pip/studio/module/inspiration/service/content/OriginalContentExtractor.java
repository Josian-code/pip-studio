package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotArticleBodySelector;
import com.pip.studio.module.external.hotspot.HotspotContentFallbackWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotReadabilityWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.WebArticleClient;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 原文正文抽取器。优先使用可信站点正文入口，再按质量降级到 Readability、Trafilatura、隔离浏览器和 Jsoup 基线。
 */
@Service
public class OriginalContentExtractor {

    private static final int MAX_CONTENT_BYTES = 512 * 1024;
    private static final Pattern SCRIPT_TEXT_BODY_ASSIGNMENT = Pattern.compile(
            "(?i)(?:var\\s+|let\\s+|const\\s+)?(?:window\\.)?[a-z_$]*?(?:article|post|body|content|text)[\\w$]*\\s*=\\s*(\"(?:\\\\.|[^\"\\\\])*\")\\s*;?",
            Pattern.DOTALL
    );
    private static final Pattern SCRIPT_OBJECT_ASSIGNMENT = Pattern.compile(
            "(?i)(?:window\\.)?([a-z_$][\\w$]*)\\s*="
    );
    private static final Set<String> STRONG_APPLICATION_BODY_FIELDS = Set.of(
            "articlebody", "bodyhtml", "contentbody", "contenthtml", "htmlcontent", "postcontent", "storycontent"
    );
    private static final Set<String> GENERIC_APPLICATION_BODY_FIELDS = Set.of("content", "body", "html");
    private static final Set<String> APPLICATION_BODY_CONTEXT_FIELDS = Set.of(
            "article", "articlebody", "detail", "details", "post", "story", "thread", "entry", "news", "pageprops"
    );
    private static final Set<String> APPLICATION_BODY_EXCLUDED_FIELDS = Set.of(
            "comment", "comments", "reply", "replies", "recommend", "recommendations", "related", "sidebar",
            "navigation", "footer", "header", "menu", "menus", "list", "lists", "items", "feed", "feeds",
            "rank", "ranking", "search", "results", "result", "topiclist", "author", "authors", "profile",
            "metadata", "meta", "description", "summary", "excerpt", "title", "name", "url", "cover", "image",
            "images", "media", "thumbnail", "thumbnails", "share", "toolbar", "promo", "advertisement", "ad"
    );
    private static final Set<String> STRUCTURED_ARTICLE_TYPES = Set.of(
            "article", "newsarticle", "analysisnewsarticle", "opinionnewsarticle", "reviewnewsarticle",
            "report", "blogposting", "liveblogposting", "discussionforumposting", "socialmediaposting",
            "techarticle", "scholarlyarticle", "satiricalarticle"
    );
    private static final Set<String> STRUCTURED_CONTENT_EXCLUDED_FIELDS = Set.of(
            "comment", "comments", "reply", "replies", "review", "reviews", "recommend",
            "recommendations", "related", "sidebar", "navigation", "footer", "header", "menu",
            "menus", "list", "lists", "items", "feed", "feeds", "rank", "ranking", "search",
            "results", "result"
    );
    private final WebArticleClient webArticleClient;
    private final HotspotReadabilityWorkerClient readabilityWorkerClient;
    private final OriginalMediaExtractor mediaExtractor;
    private final HotspotContentFallbackWorkerClient fallbackWorkerClient;

    public OriginalContentExtractor(
            WebArticleClient webArticleClient,
            HotspotReadabilityWorkerClient readabilityWorkerClient,
            OriginalMediaExtractor mediaExtractor,
            HotspotContentFallbackWorkerClient fallbackWorkerClient
    ) {
        this.webArticleClient = webArticleClient;
        this.readabilityWorkerClient = readabilityWorkerClient;
        this.mediaExtractor = mediaExtractor;
        this.fallbackWorkerClient = fallbackWorkerClient;
    }

    /**
     * 安全抓取网页并提取清洗正文。
     */
    public ExtractionResult extract(String sourceUrl) {
        WebArticleClient.ArticleResponse response;
        try {
            response = webArticleClient.fetch(sourceUrl);
        } catch (RuntimeException fetchFailure) {
            if (fetchFailure instanceof com.pip.studio.common.exception.BusinessException business
                    && (business.getCodeInt() == com.pip.studio.common.code.Code.HOTSPOT_URL_BLOCKED.getCode()
                    || business.getCodeInt() == com.pip.studio.common.code.Code.HOTSPOT_URL_REDIRECT_BLOCKED.getCode())) {
                throw fetchFailure;
            }
            return extractWithBrowserOrThrow(sourceUrl, fetchFailure);
        }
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
        ContentCandidate selected = readabilityCandidate(response, document, canonicalUrl, coverUrl);
        if (fallbackWorkerClient != null && needsFallback(selected)) {
            ContentCandidate current = selected;
            selected = chooseBetter(current, fallbackWorkerClient
                    .extractWithTrafilatura(response.finalUrl(), response.html())
                    .map(value -> candidate(value, current))
                    .orElse(null));
        }
        if (needsFallback(selected)) {
            selected = chooseBetter(selected, embeddedContentCandidate(response, document, canonicalUrl, coverUrl));
        }
        if (needsFallback(selected)) {
            selected = chooseBetter(selected, jsoupFallbackCandidate(response, document, canonicalUrl, coverUrl));
        }
        if (fallbackWorkerClient != null && needsFallback(selected)) {
            ContentCandidate current = selected;
            selected = chooseBetter(current, fallbackWorkerClient
                    .extractWithBrowser(response.finalUrl())
                    .map(value -> candidate(value, current))
                    .orElse(null));
        }
        return extractionResult(response.requestUrl(), document, selected);
    }

    private ContentCandidate readabilityCandidate(
            WebArticleClient.ArticleResponse response,
            Document document,
            String canonicalUrl,
            String coverUrl
    ) {
        HotspotReadabilityWorkerClient.ReadabilityResult readability = readabilityWorkerClient
                .extract(response.finalUrl(), response.html())
                .orElse(null);
        if (readability != null && !clean(readability.content()).isBlank()) {
            return candidate(
                    readability.content(),
                    firstNotBlank(readability.title(), document.title()),
                    firstNotBlank(readability.byline(), meta(document, "name", "author")),
                    firstNotBlank(readability.lang(), document.select("html").attr("lang")),
                    firstNotBlank(readability.excerpt(), meta(document, "name", "description")),
                    "mozilla-readability",
                    firstNotBlank(readability.version(), "worker"),
                    response.finalUrl(),
                    canonicalUrl,
                    coverUrl,
                    BodyEvidence.WORKER
            );
        }
        return candidate(
                "",
                firstNotBlank(meta(document, "property", "og:title"), document.select("h1").text(), document.title()),
                firstNotBlank(meta(document, "name", "author"), meta(document, "property", "article:author")),
                document.select("html").attr("lang"),
                firstNotBlank(meta(document, "name", "description"), meta(document, "property", "og:description")),
                "metadata-only",
                OriginalContentReadabilityPolicy.CURRENT_JSOUP_EXTRACTOR_VERSION,
                response.finalUrl(),
                canonicalUrl,
                coverUrl,
                BodyEvidence.GENERIC_ARTICLE
        );
    }

    private ContentCandidate jsoupFallbackCandidate(
            WebArticleClient.ArticleResponse response,
            Document document,
            String canonicalUrl,
            String coverUrl
    ) {
        HotspotArticleBodySelector.Selection pageBody = HotspotArticleBodySelector.select(document);
        String rawBody = pageBody.found() && pageBody.explicit() ? pageBody.html() : "";
        String extractor = "jsoup-body-selector";
        BodyEvidence bodyEvidence = BodyEvidence.EXPLICIT_SELECTOR;
        if (rawBody.isBlank()) {
            rawBody = embeddedApplicationStateArticleBody(document);
            extractor = "jsoup-inline-state";
            bodyEvidence = BodyEvidence.INLINE_STATE;
        }
        if (rawBody.isBlank()) {
            rawBody = assignedTextBody(document);
            extractor = "jsoup-inline-assignment";
            bodyEvidence = BodyEvidence.INLINE_STATE;
        }
        if (rawBody.isBlank()) {
            rawBody = structuredDataArticleBody(document);
            extractor = "jsoup-structured-data";
            bodyEvidence = BodyEvidence.STRUCTURED_DATA;
        }
        if (rawBody.isBlank()) {
            rawBody = pageBody.found() && !pageBody.rejectedAsCollection() ? pageBody.html() : "";
            extractor = "jsoup-article-fallback";
            bodyEvidence = BodyEvidence.GENERIC_ARTICLE;
        }
        return candidate(
                rawBody,
                firstNotBlank(meta(document, "property", "og:title"), document.select("h1").text(), document.title()),
                firstNotBlank(meta(document, "name", "author"), meta(document, "property", "article:author")),
                document.select("html").attr("lang"),
                firstNotBlank(meta(document, "name", "description"), meta(document, "property", "og:description")),
                extractor,
                OriginalContentReadabilityPolicy.CURRENT_JSOUP_EXTRACTOR_VERSION,
                response.finalUrl(),
                canonicalUrl,
                coverUrl,
                bodyEvidence
        );
    }

    private ExtractionResult extractWithBrowserOrThrow(String sourceUrl, RuntimeException fetchFailure) {
        if (fallbackWorkerClient == null) {
            throw fetchFailure;
        }
        HotspotContentFallbackWorkerClient.FallbackResult browser = fallbackWorkerClient
                .extractWithBrowser(sourceUrl)
                .orElse(null);
        if (browser == null) {
            throw fetchFailure;
        }
        ContentCandidate selected = candidate(browser, null);
        Document document = Jsoup.parse(clean(selected.body()), clean(selected.finalUrl()));
        return extractionResult(sourceUrl, document, selected);
    }

    private boolean needsFallback(ContentCandidate candidate) {
        if (candidate == null) {
            return true;
        }
        if (hasReadableMediaCandidate(candidate) && !isReadableCandidate(candidate)) {
            return false;
        }
        // 长度评分用于候选排序；完整短讯不能仅因字数少而触发动态渲染。
        return !isReadableCandidate(candidate) || candidate.plainText().length() < 20;
    }

    private ExtractionResult extractionResult(
            String requestUrl,
            Document document,
            ContentCandidate selected
    ) {
        ContentCandidate safeSelected = selected == null
                ? candidate("", "", "", "", "", "none", "none", requestUrl, requestUrl, "", BodyEvidence.GENERIC_ARTICLE)
                : selected;
        boolean readableBody = isReadableCandidate(safeSelected);
        String body = readableBody ? safeSelected.body() : "";
        List<HotspotSourceMediaDTO> media = mediaExtractor.mergeMedia(
                safeSelected.media(),
                mediaExtractor.extract(
                document,
                body,
                safeSelected.finalUrl(),
                safeSelected.coverUrl(),
                mediaSource(safeSelected.extractor())
                ),
                safeSelected.finalUrl(),
                mediaSource(safeSelected.extractor())
        );
        boolean readableMedia = OriginalContentReadabilityPolicy.hasReadableSourceMedia(
                media,
                safeSelected.coverUrl(),
                ""
        );
        boolean readable = readableBody || readableMedia;
        BigDecimal quality = readableBody
                ? safeSelected.quality()
                : readableMedia
                ? BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        String status = readable ? "ready" : "empty";
        String extractor = !readableBody && readableMedia
                ? safeSelected.extractor().startsWith("playwright")
                ? safeSelected.extractor()
                : "jsoup-structured-media"
                : safeSelected.extractor();
        String extractorVersion = !readableBody && readableMedia
                ? safeSelected.extractor().startsWith("playwright")
                ? safeSelected.extractorVersion()
                : OriginalContentReadabilityPolicy.CURRENT_JSOUP_EXTRACTOR_VERSION
                : safeSelected.extractorVersion();
        String fingerprintSource = body.isBlank()
                ? media.stream()
                .map(value -> clean(value.type()) + "\n" + clean(value.sourceUrl()))
                .reduce("", (left, right) -> left + right + "\n")
                : body;
        return new ExtractionResult(
                requestUrl,
                safeSelected.finalUrl(),
                safeSelected.canonicalUrl(),
                HotspotTextSanitizer.cleanText(safeSelected.title()),
                HotspotTextSanitizer.cleanText(safeSelected.author()),
                HotspotTextSanitizer.cleanText(safeSelected.language()),
                HotspotTextSanitizer.summary(safeSelected.summary(), 480),
                readableBody ? safeSelected.format() : "none",
                body,
                body.getBytes(StandardCharsets.UTF_8).length,
                sha256(fingerprintSource),
                safeSelected.coverUrl(),
                media,
                extractor,
                extractorVersion,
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
            String coverUrl,
            BodyEvidence bodyEvidence
    ) {
        return candidate(
                rawBody, title, author, language, summary, extractor, extractorVersion,
                finalUrl, canonicalUrl, coverUrl, "html", List.of(), bodyEvidence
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
            String coverUrl,
            String declaredFormat,
            BodyEvidence bodyEvidence
    ) {
        return candidate(
                rawBody, title, author, language, summary, extractor, extractorVersion,
                finalUrl, canonicalUrl, coverUrl, declaredFormat, List.of(), bodyEvidence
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
            String coverUrl,
            String declaredFormat,
            List<HotspotSourceMediaDTO> media,
            BodyEvidence bodyEvidence
    ) {
        HotspotTextSanitizer.SanitizedContent sanitized = HotspotTextSanitizer.sanitizeOriginalBody(
                rawBody,
                declaredFormat,
                finalUrl,
                title,
                summary,
                author,
                coverUrl
        );
        String body = truncateUtf8(sanitized.body(), MAX_CONTENT_BYTES);
        String plainText = HotspotTextSanitizer.cleanHtmlText(body);
        String format = sanitized.format();
        if (looksLikePageShell(body, plainText)) {
            body = "";
            plainText = "";
            format = "none";
        }
        return new ContentCandidate(
                body,
                plainText,
                format,
                title,
                author,
                language,
                summary,
                extractor,
                extractorVersion,
                finalUrl,
                canonicalUrl,
                coverUrl,
                media,
                bodyEvidence,
                quality(plainText, body)
        );
    }

    private boolean isReadableCandidate(ContentCandidate candidate) {
        if (candidate == null) {
            return false;
        }
        return HotspotTextSanitizer.hasMeaningfulBody(
                candidate.body(),
                candidate.title(),
                candidate.summary(),
                candidate.author(),
                candidate.bodyEvidence().allowsSummaryEquivalent()
        );
    }

    /**
     * 读取标准化结构化数据和应用状态中的正文候选。字段名和对象路径只作为通用语义信号，
     * 不按平台、域名或渠道名称写分支。
     */
    private ContentCandidate embeddedContentCandidate(
            WebArticleClient.ArticleResponse response,
            Document document,
            String canonicalUrl,
            String coverUrl
    ) {
        ContentCandidate selected = null;
        String structuredBody = structuredDataArticleBody(document);
        if (!structuredBody.isBlank()) {
            selected = candidate(
                    structuredBody,
                    firstNotBlank(meta(document, "property", "og:title"), document.title()),
                    meta(document, "name", "author"),
                    document.select("html").attr("lang"),
                    firstNotBlank(meta(document, "name", "description"), meta(document, "property", "og:description")),
                    "jsoup-structured-data",
                    OriginalContentReadabilityPolicy.CURRENT_JSOUP_EXTRACTOR_VERSION,
                    response.finalUrl(),
                    canonicalUrl,
                    coverUrl,
                    "html",
                    BodyEvidence.STRUCTURED_DATA
            );
        }
        String applicationBody = embeddedApplicationStateArticleBody(document);
        if (!applicationBody.isBlank()) {
            selected = chooseBetter(
                    selected,
                    candidate(
                            applicationBody,
                            firstNotBlank(meta(document, "property", "og:title"), document.title()),
                            meta(document, "name", "author"),
                            document.select("html").attr("lang"),
                            firstNotBlank(meta(document, "name", "description"), meta(document, "property", "og:description")),
                            "jsoup-inline-state",
                            OriginalContentReadabilityPolicy.CURRENT_JSOUP_EXTRACTOR_VERSION,
                            response.finalUrl(),
                            canonicalUrl,
                            coverUrl,
                            "html",
                            BodyEvidence.INLINE_STATE
                    )
            );
        }
        return selected;
    }

    private boolean looksLikePageShell(String body, String plainText) {
        String text = clean(plainText);
        if (text.isBlank()) {
            return false;
        }
        if (HotspotTextSanitizer.looksLikeNonContentShell(text)) {
            return true;
        }
        Document fragment = Jsoup.parseBodyFragment(clean(body));
        int linkCount = fragment.select("a").size();
        int linkTextLength = fragment.select("a").stream()
                .mapToInt(link -> link.text().length())
                .sum();
        int blockCount = fragment.select("p,li,h1,h2,h3,h4,blockquote,pre").size();
        boolean linkDominated = linkCount >= 6 && linkTextLength > text.length() * 0.45D && blockCount == 0;
        int chromeMarkerCount = List.of(
                "登录", "注册", "下载客户端", "推荐", "热门", "导航", "关于我们",
                "隐私政策", "联系我们", "评论", "收藏", "分享", "关注"
        ).stream().mapToInt(marker -> text.contains(marker) ? 1 : 0).sum();
        return HotspotArticleBodySelector.looksLikeCollection(fragment)
                || linkDominated
                || blockCount == 0 && chromeMarkerCount >= 5 && text.length() < 2400;
    }

    private String structuredDataArticleBody(Document document) {
        for (Element script : document.select("script[type=application/ld+json]")) {
            JsonNode root = JsonPayloads.parseJson(script.data());
            String body = findArticleBody(root, false);
            if (!body.isBlank()) {
                return body;
            }
        }
        return "";
    }

    private String embeddedApplicationStateArticleBody(Document document) {
        ApplicationBodyCandidate selected = ApplicationBodyCandidate.empty();
        for (Element script : document.select("script")) {
            String scriptText = script.data();
            if (scriptText.isBlank()) {
                continue;
            }
            JsonNode root = parseEmbeddedJson(scriptText);
            if (root == null) {
                continue;
            }
            ApplicationBodyCandidate candidate = applicationStateBody(root, root, false, "");
            if (candidate.isBetterThan(selected)) {
                selected = candidate;
            }
        }
        return selected.body();
    }

    private ApplicationBodyCandidate applicationStateBody(
            JsonNode node,
            JsonNode root,
            boolean excluded,
            String path
    ) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return ApplicationBodyCandidate.empty();
        }
        ApplicationBodyCandidate selected = ApplicationBodyCandidate.empty();
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                String normalizedName = normalizeApplicationField(field.getKey());
                boolean childExcluded = excluded || isExcludedApplicationField(normalizedName);
                String childPath = path.isBlank() ? normalizedName : path + "." + normalizedName;
                if (!childExcluded && isApplicationBodyField(normalizedName, childPath)) {
                    String body = applicationBodyValue(field.getValue(), root);
                    selected = betterApplicationBody(
                            selected,
                            new ApplicationBodyCandidate(body, applicationBodyScore(body, normalizedName, childPath))
                    );
                }
                if (!childExcluded && field.getValue().isContainerNode()) {
                    selected = betterApplicationBody(
                            selected,
                            applicationStateBody(field.getValue(), root, false, childPath)
                    );
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                selected = betterApplicationBody(
                        selected,
                        applicationStateBody(child, root, excluded, path + ".item")
                );
            }
        }
        return selected;
    }

    private String applicationBodyValue(JsonNode value, JsonNode root) {
        JsonNode resolved = value;
        if (value != null && value.isIntegralNumber() && root != null && root.isArray()) {
            int index = value.asInt(-1);
            resolved = index >= 0 && index < root.size() ? root.get(index) : null;
        }
        if (resolved == null || !resolved.isTextual()) {
            return "";
        }
        String body = clean(resolved.asText());
        if (body.startsWith("{") || body.startsWith("[")) {
            return "";
        }
        return looksLikeRichBody(body) ? body : "";
    }

    private ApplicationBodyCandidate betterApplicationBody(
            ApplicationBodyCandidate current,
            ApplicationBodyCandidate candidate
    ) {
        return candidate != null && candidate.isBetterThan(current) ? candidate : current;
    }

    private String normalizeApplicationField(String value) {
        return clean(value).toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    private boolean isExcludedApplicationField(String value) {
        return APPLICATION_BODY_EXCLUDED_FIELDS.contains(value);
    }

    private boolean isApplicationBodyField(String field, String path) {
        if (STRONG_APPLICATION_BODY_FIELDS.contains(field)) {
            return true;
        }
        if (!GENERIC_APPLICATION_BODY_FIELDS.contains(field)) {
            return false;
        }
        return APPLICATION_BODY_CONTEXT_FIELDS.stream().anyMatch(path::contains);
    }

    private int applicationBodyScore(String value, String field, String path) {
        if (value.isBlank()) {
            return Integer.MIN_VALUE;
        }
        int score = HotspotTextSanitizer.cleanHtmlText(value).length();
        if (STRONG_APPLICATION_BODY_FIELDS.contains(field)) {
            score += 400;
        }
        if (APPLICATION_BODY_CONTEXT_FIELDS.stream().anyMatch(path::contains)) {
            score += 180;
        }
        if (looksLikeRichBody(value)) {
            score += 180;
        }
        return score;
    }

    private boolean looksLikeRichBody(String value) {
        String body = clean(value).toLowerCase();
        String plainText = HotspotTextSanitizer.cleanHtmlText(value);
        if (plainText.length() < 48) {
            return false;
        }
        int blockMarkers = List.of("<p", "<h1", "<h2", "<h3", "<blockquote", "<figure", "<pre")
                .stream()
                .mapToInt(marker -> body.contains(marker) ? 1 : 0)
                .sum();
        boolean sentenceLike = plainText.matches(".*[。！？.!?；;].*")
                || plainText.lines().filter(line -> !line.isBlank()).count() >= 2;
        return blockMarkers >= 1 || sentenceLike;
    }

    private String assignedTextBody(Document document) {
        String selected = "";
        for (Element script : document.select("script")) {
            Matcher matcher = SCRIPT_TEXT_BODY_ASSIGNMENT.matcher(script.data());
            while (matcher.find()) {
                JsonNode value = JsonPayloads.parseJson(matcher.group(1));
                if (value != null && value.isTextual() && looksLikeRichBody(value.asText())
                        && HotspotTextSanitizer.cleanHtmlText(value.asText()).length()
                        > HotspotTextSanitizer.cleanHtmlText(selected).length()) {
                    selected = value.asText();
                }
            }
        }
        return selected;
    }

    private JsonNode parseEmbeddedJson(String value) {
        JsonNode direct = JsonPayloads.parseJson(value);
        if (direct != null) {
            return direct;
        }
        Matcher matcher = SCRIPT_OBJECT_ASSIGNMENT.matcher(value);
        while (matcher.find()) {
            if (!pathContainsAny(
                    matcher.group(1), "state", "store", "data", "payload", "props", "content", "article"
            )) {
                continue;
            }
            String json = firstJsonContainer(value, matcher.end());
            JsonNode parsed = JsonPayloads.parseJson(json);
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }

    private String firstJsonContainer(String source, int offset) {
        int start = -1;
        char opening = 0;
        for (int index = Math.max(0, offset); index < source.length(); index++) {
            char current = source.charAt(index);
            if (current == '{' || current == '[') {
                start = index;
                opening = current;
                break;
            }
            if (!Character.isWhitespace(current)) {
                return "";
            }
        }
        if (start < 0) {
            return "";
        }
        char closing = opening == '{' ? '}' : ']';
        int depth = 0;
        boolean quoted = false;
        boolean escaped = false;
        for (int index = start; index < source.length(); index++) {
            char current = source.charAt(index);
            if (quoted) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == '"') {
                    quoted = false;
                }
                continue;
            }
            if (current == '"') {
                quoted = true;
            } else if (current == opening) {
                depth++;
            } else if (current == closing && --depth == 0) {
                return source.substring(start, index + 1);
            }
        }
        return "";
    }

    private String findArticleBody(JsonNode node, boolean excluded) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isObject()) {
            if (!excluded) {
                String body = JsonPayloads.textField(node, "articleBody");
                if (body.isBlank() && hasStructuredType(node, STRUCTURED_ARTICLE_TYPES)) {
                    body = JsonPayloads.textField(node, "text");
                }
                if (!body.isBlank()) {
                    return body;
                }
            }
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                boolean childExcluded = excluded
                        || STRUCTURED_CONTENT_EXCLUDED_FIELDS.contains(normalizeStructuredField(field.getKey()));
                String nested = findArticleBody(field.getValue(), childExcluded);
                if (!nested.isBlank()) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                String nested = findArticleBody(child, excluded);
                if (!nested.isBlank()) {
                    return nested;
                }
            }
        }
        return "";
    }

    private boolean hasStructuredType(JsonNode node, Set<String> expectedTypes) {
        JsonNode type = node == null ? null : node.get("@type");
        if (type == null || type.isNull() || type.isMissingNode()) {
            return false;
        }
        if (type.isArray()) {
            for (JsonNode value : type) {
                if (expectedTypes.contains(normalizeStructuredType(value.asText()))) {
                    return true;
                }
            }
            return false;
        }
        return expectedTypes.contains(normalizeStructuredType(type.asText()));
    }

    private String normalizeStructuredType(String value) {
        String text = clean(value);
        int separator = Math.max(text.lastIndexOf('/'), text.lastIndexOf('#'));
        if (separator >= 0 && separator + 1 < text.length()) {
            text = text.substring(separator + 1);
        }
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private String normalizeStructuredField(String value) {
        return clean(value).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private boolean pathContainsAny(String path, String... markers) {
        String value = clean(path).toLowerCase(Locale.ROOT);
        for (String marker : markers) {
            if (value.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private ContentCandidate candidate(
            HotspotContentFallbackWorkerClient.FallbackResult value,
            ContentCandidate fallback
    ) {
        if (value == null) {
            return fallback;
        }
        String fallbackFinalUrl = fallback == null ? "" : fallback.finalUrl();
        String fallbackCanonicalUrl = fallback == null ? "" : fallback.canonicalUrl();
        String fallbackTitle = fallback == null ? "" : fallback.title();
        String fallbackAuthor = fallback == null ? "" : fallback.author();
        String fallbackLanguage = fallback == null ? "" : fallback.language();
        String fallbackSummary = fallback == null ? "" : fallback.summary();
        String fallbackCoverUrl = fallback == null ? "" : fallback.coverUrl();
        String finalUrl = firstNotBlank(value.finalUrl(), fallbackFinalUrl);
        return candidate(
                value.content(),
                firstNotBlank(value.title(), fallbackTitle),
                firstNotBlank(value.author(), fallbackAuthor),
                firstNotBlank(value.lang(), fallbackLanguage),
                firstNotBlank(value.excerpt(), fallbackSummary),
                firstNotBlank(value.extractor(), "content-fallback-worker"),
                firstNotBlank(value.version(), "worker"),
                finalUrl,
                firstNotBlank(value.canonicalUrl(), fallbackCanonicalUrl, finalUrl),
                firstNotBlank(value.coverUrl(), fallbackCoverUrl),
                "html",
                value.media(),
                BodyEvidence.WORKER
        );
    }

    private ContentCandidate chooseBetter(ContentCandidate current, ContentCandidate candidate) {
        if (candidate == null) {
            return current;
        }
        if (!hasCandidatePayload(current)) {
            return candidate;
        }
        if (!hasCandidatePayload(candidate)) {
            return current;
        }
        boolean candidateBody = isReadableCandidate(candidate);
        boolean currentBody = isReadableCandidate(current);
        if (candidateBody != currentBody) {
            return candidateBody ? candidate : current;
        }
        if (candidateBody) {
            return candidate.quality().compareTo(current.quality()) > 0 ? candidate : current;
        }
        boolean candidateMedia = hasReadableMediaCandidate(candidate);
        boolean currentMedia = hasReadableMediaCandidate(current);
        if (candidateMedia != currentMedia) {
            return candidateMedia ? candidate : current;
        }
        return candidate.media().size() > current.media().size() ? candidate : current;
    }

    private boolean hasCandidatePayload(ContentCandidate candidate) {
        return candidate != null
                && (!clean(candidate.body()).isBlank() || !candidate.media().isEmpty());
    }

    private boolean hasReadableMediaCandidate(ContentCandidate candidate) {
        return candidate != null && OriginalContentReadabilityPolicy.hasReadableSourceMedia(
                candidate.media(),
                candidate.coverUrl(),
                ""
        );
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
            List<HotspotSourceMediaDTO> media,
            BodyEvidence bodyEvidence,
            BigDecimal quality
    ) {

        private ContentCandidate {
            media = media == null ? List.of() : List.copyOf(media);
        }
    }

    private record ApplicationBodyCandidate(
            String body,
            int score
    ) {

        private static ApplicationBodyCandidate empty() {
            return new ApplicationBodyCandidate("", Integer.MIN_VALUE);
        }

        private boolean isBetterThan(ApplicationBodyCandidate other) {
            if (body == null || body.isBlank()) {
                return false;
            }
            return other == null || score > other.score();
        }
    }

    private enum BodyEvidence {
        WORKER(true),
        INLINE_STATE(true),
        STRUCTURED_DATA(true),
        EXPLICIT_SELECTOR(true),
        GENERIC_ARTICLE(false);

        private final boolean summaryEquivalentAllowed;

        BodyEvidence(boolean summaryEquivalentAllowed) {
            this.summaryEquivalentAllowed = summaryEquivalentAllowed;
        }

        boolean allowsSummaryEquivalent() {
            return summaryEquivalentAllowed;
        }
    }
}
