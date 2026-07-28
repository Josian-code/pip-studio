package com.pip.studio.module.inspiration.service.article;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotArticleExtractStatusEnum;
import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.WebArticleClient;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import com.pip.studio.module.inspiration.model.form.HotspotArticlePreviewForm;
import com.pip.studio.module.inspiration.model.vo.HotspotArticlePreviewVO;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheService;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheTtlPolicy;
import com.pip.studio.module.inspiration.service.cache.HotspotRedisKeyPolicy;
import com.pip.studio.module.inspiration.service.identity.HotspotItemIdentityService;
import com.pip.studio.module.inspiration.service.limit.HotspotRateLimitService;
import com.pip.studio.module.inspiration.service.query.HotspotSourceContextQueryService;
import com.pip.studio.module.inspiration.service.time.HotspotUtcTimeCodec;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 热点原文引用服务，负责按需预览原文摘要和短缓存，不固化热点引用快照。
 */
@Service
@RequiredArgsConstructor
public class HotspotArticleReferenceService {

    /**
     * 默认抽取置信度小数位。
     */
    private static final int CONFIDENCE_SCALE = 4;
    private static final int SUMMARY_MAX_LENGTH = 480;
    private static final int EXCERPT_MAX_LENGTH = 220;
    private static final int MAX_EXCERPTS = 4;

    private final HotspotSourceContextQueryService sourceContextQueryService;
    private final HotspotCacheService cacheService;
    private final WebArticleClient webArticleClient;
    private final HotspotRateLimitService rateLimitService;
    private final HotspotItemIdentityService itemIdentityService;
    private final ObjectMapper objectMapper;
    private final HotspotCacheTtlPolicy ttlPolicy;

    /**
     * 按需预览热点原文。该方法只读热点轻量索引、外部网页和 Redis 短缓存，不写 PostgreSQL 引用快照。
     *
     * @param context Workspace 请求上下文
     * @param user    当前用户
     * @param form    预览请求
     * @return 原文摘要和少量摘录
     */
    public HotspotArticlePreviewVO previewArticle(WorkspaceRequestContext context, UserRefDTO user, HotspotArticlePreviewForm form) {
        ArticleRequest request = resolveRequest(context, form == null ? new HotspotArticlePreviewForm() : form);
        HotspotRateLimitService.RateLimitResult rateLimit = rateLimitService == null
                ? null
                : rateLimitService.acquireArticlePreview(context.getWorkspaceId(), user == null ? context.getOperatorUserId() : user.userId());
        if (rateLimit != null && !rateLimit.allowed()) {
            return rateLimitedVO(request, rateLimit);
        }
        String cacheKey = cacheKey(context, request.workspaceScoped(), request.url());
        ArticlePreviewCachePayload cached = cacheService.getJson(cacheKey, ArticlePreviewCachePayload.class).orElse(null);
        if (cached != null) {
            return toVO(request, cached, HotspotCacheStatusEnum.HIT.getValue(), cacheKey, null, false);
        }
        ArticlePreviewCachePayload payload = fetchAndCache(request, cacheKey);
        return toVO(request, payload, HotspotCacheStatusEnum.MISS.getValue(), cacheKey, null, false);
    }

    private ArticleRequest resolveRequest(WorkspaceRequestContext context, HotspotArticlePreviewForm form) {
        Long workspaceId = context == null ? null : context.getWorkspaceId();
        if (workspaceId == null) {
            throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED);
        }
        Optional<TbHotspotItem> resolved = itemIdentityService.resolveOptional(
                form.getItemId(),
                form.getHotspotKey(),
                form.getChannelKey(),
                form.getUrl()
        );
        if (resolved.isEmpty() && itemIdentityService.hasHotspotIdentity(form.getItemId(), form.getHotspotKey(), form.getChannelKey())) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        TbHotspotItem item = resolved.orElse(null);
        HotspotSourceContext sourceContext = sourceContext(item);
        String url = firstNotBlank(
                form.getUrl(),
                sourceContext.canonicalUrl(),
                sourceContext.sourceUrl()
        );
        if (url.isBlank()) {
            throw new BusinessException(Code.HOTSPOT_URL_BLOCKED);
        }
        return new ArticleRequest(
                item == null ? form.getItemId() : item.getId(),
                item == null ? "" : clean(item.getItemFingerprint()),
                firstNotBlank(
                        form.getChannelKey(),
                        sourceContext.channelKey()
                ),
                clean(sourceContext.platformKey()),
                url,
                Boolean.TRUE.equals(form.getWorkspaceScoped())
        );
    }

    private ArticlePreviewCachePayload fetchAndCache(ArticleRequest request, String cacheKey) {
        try {
            ArticleExtraction fetched = extractArticle(webArticleClient.fetch(request.url()));
            ArticlePreviewCachePayload payload = toPayload(request, fetched);
            cacheService.setJson(cacheKey, payload, ttlPolicy.articlePreviewCacheTtl());
            return payload;
        } catch (BusinessException ex) {
            cacheService.setJson(cacheKey, failurePayload(request, ex), ttlPolicy.articleFailureCacheTtl());
            throw ex;
        }
    }

    ArticleExtraction extractArticle(WebArticleClient.ArticleResponse response) {
        if (response == null) {
            throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED);
        }
        String finalUrl = clean(response.finalUrl());
        Document document = Jsoup.parse(clean(response.html()), finalUrl);
        document.select("script, style, nav, footer, header, aside, noscript, iframe").remove();
        String canonicalUrl = firstNotBlank(
                absUrl(document.selectFirst("link[rel=canonical]"), "href"),
                metaContent(document, "property", "og:url"),
                finalUrl
        );
        String title = cleanArticleText(firstNotBlank(
                metaContent(document, "property", "og:title"),
                metaContent(document, "name", "twitter:title"),
                elementText(document.selectFirst("h1")),
                document.title()
        ));
        String author = cleanArticleText(firstNotBlank(
                metaContent(document, "name", "author"),
                metaContent(document, "property", "article:author"),
                elementText(document.selectFirst("[rel=author], .author, .byline, .article-author"))
        ));
        LocalDateTime publishedAt = parsePublishedAt(firstNotBlank(
                metaContent(document, "property", "article:published_time"),
                metaContent(document, "name", "pubdate"),
                metaContent(document, "name", "date"),
                metaContent(document, "itemprop", "datePublished"),
                attr(document.selectFirst("time[datetime]"), "datetime")
        ));
        List<String> excerpts = excerpts(document);
        String text = cleanArticleText(document.text());
        String summary = truncate(cleanArticleText(firstNotBlank(
                metaContent(document, "name", "description"),
                metaContent(document, "property", "og:description"),
                excerpts.isEmpty() ? "" : excerpts.getFirst(),
                text
        )), SUMMARY_MAX_LENGTH);
        String contentHash = sha256(firstNotBlank(title, canonicalUrl, finalUrl) + "\n" + text);
        String extractStatus = text.length() >= 120 || !excerpts.isEmpty()
                ? HotspotArticleExtractStatusEnum.SUCCESS.getValue()
                : HotspotArticleExtractStatusEnum.PARTIAL.getValue();
        double confidence = HotspotArticleExtractStatusEnum.SUCCESS.getValue().equals(extractStatus) ? 0.86D : 0.42D;
        return new ArticleExtraction(
                response.requestUrl(),
                finalUrl,
                canonicalUrl,
                title,
                author,
                publishedAt,
                LocalDateTime.now(),
                contentHash,
                summary,
                excerpts,
                riskTips(response.requestUrl(), canonicalUrl),
                extractStatus,
                confidence
        );
    }

    private List<String> excerpts(Document document) {
        Elements nodes = document.select("article p, main p, [role=main] p, .article p, .content p, #content p, p");
        List<String> result = new ArrayList<>();
        for (Element node : nodes) {
            String text = truncate(cleanArticleText(node.text()), EXCERPT_MAX_LENGTH);
            if (text.length() < 30 || result.contains(text)) {
                continue;
            }
            result.add(text);
            if (result.size() >= MAX_EXCERPTS) {
                break;
            }
        }
        return result;
    }

    private List<String> riskTips(String requestUrl, String canonicalUrl) {
        try {
            String requestHost = clean(URI.create(requestUrl).getHost()).toLowerCase(Locale.ROOT);
            String canonicalHost = clean(URI.create(canonicalUrl).getHost()).toLowerCase(Locale.ROOT);
            if (!requestHost.isBlank() && !canonicalHost.isBlank() && !requestHost.equals(canonicalHost)) {
                return List.of("canonical_host_changed");
            }
        } catch (Exception ignored) {
            // 非法 canonical URL 不影响摘要返回，后续仍按原始 URL 使用。
        }
        return List.of();
    }

    private LocalDateTime parsePublishedAt(String value) {
        String text = cleanArticleText(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toLocalDateTime();
        } catch (Exception ignored) {
            // 继续尝试其他公开网页时间格式。
        }
        try {
            return ZonedDateTime.parse(text).toLocalDateTime();
        } catch (Exception ignored) {
            // 继续尝试本地时间。
        }
        try {
            return LocalDateTime.parse(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String metaContent(Document document, String attrName, String attrValue) {
        Element meta = document == null ? null : document.selectFirst("meta[" + attrName + "=" + attrValue + "]");
        return meta == null ? "" : cleanArticleText(meta.attr("content"));
    }

    private String absUrl(Element element, String attrName) {
        return element == null ? "" : cleanArticleText(element.absUrl(attrName));
    }

    private String attr(Element element, String attrName) {
        return element == null ? "" : cleanArticleText(element.attr(attrName));
    }

    private String elementText(Element element) {
        return element == null ? "" : cleanArticleText(element.text());
    }

    private String truncate(String value, int maxLength) {
        String text = cleanArticleText(value);
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private String cleanArticleText(Object value) {
        return clean(value)
                .replaceAll("[\\p{Cc}\\p{Cf}&&[^\\r\\n\\t]]+", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private HotspotSourceContext sourceContext(TbHotspotItem item) {
        if (sourceContextQueryService == null) {
            return HotspotSourceContext.empty();
        }
        HotspotSourceContext context = sourceContextQueryService.findPrimarySource(item);
        return context == null ? HotspotSourceContext.empty() : context;
    }

    private ArticlePreviewCachePayload toPayload(ArticleRequest request, ArticleExtraction fetched) {
        String fetchedStatus = fetched.extractStatus();
        return new ArticlePreviewCachePayload(
                request.itemId(),
                request.hotspotKey(),
                request.channelKey(),
                request.platformKey(),
                fetched.requestUrl(),
                fetched.finalUrl(),
                fetched.canonicalUrl(),
                fetched.title(),
                fetched.author(),
                iso(fetched.publishedAt()),
                iso(fetched.fetchedAt()),
                fetched.contentHash(),
                fetched.summary(),
                fetched.excerpts() == null ? List.of() : fetched.excerpts(),
                fetched.riskTips() == null ? List.of() : fetched.riskTips(),
                HotspotArticleExtractStatusEnum.normalizeOrDefault(
                        fetchedStatus,
                        HotspotArticleExtractStatusEnum.UNKNOWN.getValue()
                ),
                fetched.extractConfidence(),
                metadataJson(
                        fetched.canonicalUrl(),
                        "",
                        iso(fetched.publishedAt()),
                        fetched.author(),
                        "",
                        fetched.contentHash()
                ),
                enrichEvidenceJson(
                        "metadata_only",
                        fetchedStatus,
                        "",
                        iso(fetched.fetchedAt()),
                        fetched.excerpts() == null ? 0 : fetched.excerpts().size(),
                        fetched.riskTips() == null ? 0 : fetched.riskTips().size(),
                        fetched.extractConfidence()
                )
        );
    }

    private ArticlePreviewCachePayload failurePayload(ArticleRequest request, BusinessException ex) {
        String now = Instant.now().toString();
        String contentHash = sha256(request.url());
        return new ArticlePreviewCachePayload(
                request.itemId(),
                request.hotspotKey(),
                request.channelKey(),
                request.platformKey(),
                request.url(),
                request.url(),
                request.url(),
                "",
                "",
                "",
                now,
                contentHash,
                "",
                List.of(),
                List.of("fetch_failed:" + ex.getCodeInt()),
                HotspotArticleExtractStatusEnum.FAILED.getValue(),
                0D,
                metadataJson(request.url(), "", "", "", "", contentHash),
                enrichEvidenceJson("metadata_only", HotspotArticleExtractStatusEnum.FAILED.getValue(), "fetch_failed:" + ex.getCodeInt(), now, 0, 1, 0D)
        );
    }

    private HotspotArticlePreviewVO toVO(
            ArticleRequest request,
            ArticlePreviewCachePayload payload,
            String cacheStatus,
            String cacheKey,
            Long snapshotId,
            boolean saved
    ) {
        return HotspotArticlePreviewVO.builder()
                .itemId(payload.itemId() == null ? request.itemId() : payload.itemId())
                .hotspotKey(firstNotBlank(payload.hotspotKey(), request.hotspotKey()))
                .channelKey(firstNotBlank(payload.channelKey(), request.channelKey()))
                .platformKey(firstNotBlank(payload.platformKey(), request.platformKey()))
                .url(payload.url())
                .finalUrl(payload.finalUrl())
                .canonicalUrl(payload.canonicalUrl())
                .title(payload.title())
                .author(payload.author())
                .publishedAt(payload.publishedAt())
                .fetchedAt(payload.fetchedAt())
                .contentHash(payload.contentHash())
                .metadataJson(payload.metadataJson())
                .enrichEvidenceJson(payload.enrichEvidenceJson())
                .summary(payload.summary())
                .excerpts(payload.excerpts() == null ? List.of() : payload.excerpts())
                .riskTips(payload.riskTips() == null ? List.of() : payload.riskTips())
                .extractStatus(HotspotArticleExtractStatusEnum.normalizeOrDefault(
                        payload.extractStatus(),
                        HotspotArticleExtractStatusEnum.UNKNOWN.getValue()
                ))
                .extractConfidence(decimal(payload.extractConfidence()))
                .cacheStatus(cacheStatus)
                .cacheKey(cacheKey)
                .snapshotId(snapshotId)
                .saved(saved)
                .rateLimited(false)
                .cooldownSeconds(0)
                .retryAfterAt("")
                .build();
    }

    private HotspotArticlePreviewVO rateLimitedVO(ArticleRequest request, HotspotRateLimitService.RateLimitResult rateLimit) {
        String now = Instant.now().toString();
        return HotspotArticlePreviewVO.builder()
                .itemId(request.itemId())
                .hotspotKey(request.hotspotKey())
                .channelKey(request.channelKey())
                .platformKey(request.platformKey())
                .url(request.url())
                .finalUrl(request.url())
                .canonicalUrl(request.url())
                .title("")
                .author("")
                .publishedAt("")
                .fetchedAt(now)
                .contentHash(sha256(request.url()))
                .metadataJson(metadataJson(request.url(), "", "", "", "", sha256(request.url())))
                .enrichEvidenceJson(enrichEvidenceJson("metadata_only", HotspotArticleExtractStatusEnum.RATE_LIMITED.getValue(), "rate_limited", now, 0, 1, 0D))
                .summary("")
                .excerpts(List.of())
                .riskTips(List.of("rate_limited"))
                .extractStatus(HotspotArticleExtractStatusEnum.RATE_LIMITED.getValue())
                .extractConfidence(decimal(0D))
                .cacheStatus(HotspotCacheStatusEnum.RATE_LIMITED.getValue())
                .cacheKey("")
                .snapshotId(null)
                .saved(false)
                .rateLimited(true)
                .cooldownSeconds(rateLimit.cooldownSeconds())
                .retryAfterAt(rateLimit.retryAfterAt())
                .build();
    }

    private String cacheKey(WorkspaceRequestContext context, boolean workspaceScoped, String url) {
        String hash = sha256(url);
        if (workspaceScoped) {
            return HotspotRedisKeyPolicy.articleWorkspaceKey(context.getWorkspaceId(), hash);
        }
        return HotspotRedisKeyPolicy.articlePublicKey(hash);
    }

    private BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(CONFIDENCE_SCALE, RoundingMode.HALF_UP);
    }

    private String metadataJson(String canonicalUrl, String coverUrl, String publishedAt, String author, String language, String contentDigest) {
        var metadata = objectMapper.createObjectNode();
        metadata.put("canonicalUrl", clean(canonicalUrl));
        metadata.put("coverUrl", clean(coverUrl));
        metadata.put("publishedAt", clean(publishedAt));
        metadata.put("author", clean(author));
        metadata.put("language", clean(language));
        metadata.put("contentDigest", clean(contentDigest));
        return metadata.toString();
    }

    private String enrichEvidenceJson(
            String mode,
            String extractStatus,
            String failureReason,
            String fetchedAt,
            int excerptCount,
            int riskTipCount,
            double extractConfidence
    ) {
        var evidence = objectMapper.createObjectNode();
        evidence.put("mode", clean(mode));
        evidence.put("extractStatus", HotspotArticleExtractStatusEnum.normalizeOrDefault(
                extractStatus,
                HotspotArticleExtractStatusEnum.UNKNOWN.getValue()
        ));
        evidence.put("failureReason", clean(failureReason));
        evidence.put("fetchedAt", clean(fetchedAt));
        evidence.put("excerptCount", Math.max(excerptCount, 0));
        evidence.put("riskTipCount", Math.max(riskTipCount, 0));
        evidence.put("extractConfidence", decimal(extractConfidence));
        return evidence.toString();
    }

    private String iso(LocalDateTime value) {
        return HotspotUtcTimeCodec.format(value);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(clean(value).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "default";
        }
    }

    private String firstNotBlank(Object... values) {
        if (values == null) {
            return "";
        }
        for (Object value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private record ArticleRequest(
            Long itemId,
            String hotspotKey,
            String channelKey,
            String platformKey,
            String url,
            boolean workspaceScoped
    ) {
    }

    record ArticleExtraction(
            String requestUrl,
            String finalUrl,
            String canonicalUrl,
            String title,
            String author,
            LocalDateTime publishedAt,
            LocalDateTime fetchedAt,
            String contentHash,
            String summary,
            List<String> excerpts,
            List<String> riskTips,
            String extractStatus,
            double extractConfidence
    ) {
    }

    /**
     * 原文短缓存载荷。只保存引用摘要和少量摘录，不保存完整正文。
     */
    public record ArticlePreviewCachePayload(
            Long itemId,
            String hotspotKey,
            String channelKey,
            String platformKey,
            String url,
            String finalUrl,
            String canonicalUrl,
            String title,
            String author,
            String publishedAt,
            String fetchedAt,
            String contentHash,
            String summary,
            List<String> excerpts,
            List<String> riskTips,
            String extractStatus,
            double extractConfidence,
            String metadataJson,
            String enrichEvidenceJson
    ) {
        public ArticlePreviewCachePayload(
                Long itemId,
                String hotspotKey,
                String channelKey,
                String platformKey,
                String url,
                String finalUrl,
                String canonicalUrl,
                String title,
                String author,
                String publishedAt,
                String fetchedAt,
                String contentHash,
                String summary,
                List<String> excerpts,
                List<String> riskTips,
                String extractStatus,
                double extractConfidence
        ) {
            this(
                    itemId,
                    hotspotKey,
                    channelKey,
                    platformKey,
                    url,
                    finalUrl,
                    canonicalUrl,
                    title,
                    author,
                    publishedAt,
                    fetchedAt,
                    contentHash,
                    summary,
                    excerpts,
                    riskTips,
                    extractStatus,
                    extractConfidence,
                    "{}",
                    "{}"
            );
        }
    }
}
