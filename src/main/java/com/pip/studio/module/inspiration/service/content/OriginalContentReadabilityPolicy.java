package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 统一判断一条来源是否真的具备可阅读正文，避免摘要、热度指标和历史整页壳冒充正文。
 */
public final class OriginalContentReadabilityPolicy {

    /** 当前 Jsoup 规则版本；旧版本正文需要重新抽取后才能再次展示。 */
    public static final String CURRENT_JSOUP_EXTRACTOR_VERSION = "7";
    public static final String USER_STATUS_READY = "ready";
    public static final String USER_STATUS_FETCHING = "fetching";
    public static final String USER_STATUS_UNAVAILABLE = "unavailable";

    private OriginalContentReadabilityPolicy() {
    }

    /**
     * 判断数据库中已有的正文或对象存储正文是否可以直接阅读。
     *
     * @param contentBody 正文内联内容
     * @param contentStorageKey 正文对象存储 key
     * @param title 条目标题
     * @param metaJson 原文证据元数据
     * @return 是否存在可信正文
     */
    public static boolean hasReadableContent(
            String contentBody,
            String contentStorageKey,
            String title,
            String summary,
            String author,
            String metaJson
    ) {
        String status = evidenceStatus(metaJson);
        if (!statusAllowsReadability(status) || isLegacyJsoupEvidence(metaJson)) {
            return false;
        }
        if (HotspotTextSanitizer.hasMeaningfulBody(
                sanitizedBody(contentBody, title, summary, author),
                title,
                summary,
                author,
                allowsSummaryEquivalent(metaJson)
        )) {
            return true;
        }
        return !clean(contentStorageKey).isBlank()
                && "ready".equals(status)
                && evidenceQuality(metaJson).signum() > 0;
    }

    /**
     * 判断已经加载到内存中的正文是否可以展示；对象存储读取失败时必须走这个方法。
     *
     * @param contentBody 已加载正文
     * @param title 条目标题
     * @param metaJson 原文证据元数据
     * @return 是否存在可信正文
     */
    public static boolean hasReadableBody(
            String contentBody,
            String title,
            String summary,
            String author,
            String metaJson
    ) {
        String status = evidenceStatus(metaJson);
        return statusAllowsReadability(status)
                && !isLegacyJsoupEvidence(metaJson)
                && HotspotTextSanitizer.hasMeaningfulBody(
                        sanitizedBody(contentBody, title, summary, author),
                        title,
                        summary,
                        author,
                        allowsSummaryEquivalent(metaJson)
                );
    }

    /**
     * 判断轻量列表查询返回的“存在正文”标记是否可以直接展示。
     *
     * @param contentAvailable 数据库是否存在正文 body 或 storage key
     * @param metaJson 原文证据元数据
     * @return 是否存在可信正文
     */
    public static boolean hasReadableStoredContent(boolean contentAvailable, String metaJson) {
        return contentAvailable
                && statusAllowsReadability(evidenceStatus(metaJson))
                && !isLegacyJsoupEvidence(metaJson);
    }

    /**
     * 判断媒体事实本身是否可以作为正文阅读内容。
     * 封面图、海报图和平台 Logo 不属于正文；视频和音频媒体可以独立作为正文。
     */
    public static boolean hasReadableMedia(List<InspirationMediaDTO> media) {
        return hasReadableMedia(media, "", "");
    }

    /**
     * 判断来源媒体是否是正文，并排除当前条目的封面、平台 Logo 和视频海报。
     */
    public static boolean hasReadableMedia(
            List<InspirationMediaDTO> media,
            String coverUrl,
            String inspirationType
    ) {
        return media != null && media.stream().anyMatch(value -> isReadableMedia(value, coverUrl, inspirationType));
    }

    /**
     * 发现预览使用采集层媒体 DTO 时的同一套媒体正文判定。
     */
    public static boolean hasReadableSourceMedia(
            List<HotspotSourceMediaDTO> media,
            String coverUrl,
            String inspirationType
    ) {
        if (media == null || media.isEmpty()) {
            return false;
        }
        return media.stream().anyMatch(value -> value != null && isReadableMedia(
                value.type(),
                value.sourceUrl(),
                value.source(),
                coverUrl,
                inspirationType
        ));
    }

    /**
     * 社交媒体条目的摘要字段可以承载帖子正文；文章、图片、音频和视频摘要仍只作为元数据。
     */
    public static boolean hasReadableSocialText(
            String inspirationType,
            String summary,
            String title,
            String author
    ) {
        if (!"social".equals(clean(inspirationType).toLowerCase(Locale.ROOT))) {
            return false;
        }
        return HotspotTextSanitizer.hasMeaningfulBody(
                summary,
                title,
                "",
                author,
                true
        );
    }

    /**
     * 内联媒体或平台明确提供的正文不依赖原文补齐任务的失败状态。
     */
    public static String userStatus(String internalStatus, boolean readable, boolean trustedInlineContent) {
        if (trustedInlineContent && readable) {
            return USER_STATUS_READY;
        }
        return userStatus(internalStatus, readable);
    }

    /**
     * 把内部抽取状态收敛为用户可理解的三态，详细失败原因只留在后台证据中。
     */
    public static String userStatus(String internalStatus, boolean readable) {
        String status = clean(internalStatus);
        if ("fetching".equals(status)) {
            return USER_STATUS_FETCHING;
        }
        if (!statusAllowsReadability(status)) {
            return USER_STATUS_UNAVAILABLE;
        }
        return readable ? USER_STATUS_READY : USER_STATUS_UNAVAILABLE;
    }

    /**
     * 旧版 Jsoup 会把 main 页面壳保存为正文，版本升级后必须重新抽取。
     *
     * @param metaJson 原文证据元数据
     * @return 是否为旧版 Jsoup 未验证正文
     */
    public static boolean isLegacyJsoupEvidence(String metaJson) {
        JsonNode evidence = evidence(metaJson);
        String source = clean(JsonPayloads.textField(evidence, "source"));
        String extractor = clean(JsonPayloads.textField(evidence, "extractor"));
        String version = clean(JsonPayloads.textField(evidence, "extractorVersion"));
        boolean jsoup = "page-jsoup".equals(source) || extractor.startsWith("jsoup-");
        return jsoup && !version.startsWith(CURRENT_JSOUP_EXTRACTOR_VERSION);
    }

    /**
     * 可信正文抽取器允许短快讯正文与页面摘要一致；通用 article 回退仍禁止摘要冒充正文。
     */
    public static boolean extractorAllowsSummaryEquivalent(String extractor) {
        String value = clean(extractor).toLowerCase(Locale.ROOT);
        return value.startsWith("mozilla-readability")
                || value.startsWith("trafilatura")
                || value.startsWith("playwright")
                || value.startsWith("content-fallback-worker")
                || value.startsWith("jsoup-body-selector")
                || value.startsWith("jsoup-inline-state")
                || value.startsWith("jsoup-inline-assignment")
                || value.startsWith("jsoup-structured-data")
                || value.startsWith("jsoup-application-state");
    }

    private static boolean statusAllowsReadability(String status) {
        String value = clean(status);
        return value.isBlank() || "ready".equals(value);
    }

    private static String evidenceStatus(String metaJson) {
        return clean(JsonPayloads.textField(evidence(metaJson), "status"));
    }

    private static JsonNode evidence(String metaJson) {
        JsonNode root = JsonPayloads.parseJson(clean(metaJson).isBlank() ? "{}" : metaJson);
        return root == null ? null : root.path("contentEvidence");
    }

    private static BigDecimal evidenceQuality(String metaJson) {
        JsonNode evidence = evidence(metaJson);
        JsonNode value = evidence == null ? null : evidence.get("quality");
        if (value == null || value.isNull() || value.isMissingNode()) {
            return BigDecimal.ZERO;
        }
        try {
            return value.isNumber() ? value.decimalValue() : new BigDecimal(value.asText());
        } catch (Exception ignored) {
            return BigDecimal.ZERO;
        }
    }

    private static boolean allowsSummaryEquivalent(String metaJson) {
        return extractorAllowsSummaryEquivalent(JsonPayloads.textField(evidence(metaJson), "extractor"));
    }

    /**
     * 轻量状态查询也必须经过同一套正文清洗，不能把历史搜索结果页外壳当成正文。
     * 这里不依赖具体平台；对纯文本输入按 HTML 片段处理不会改变可读文本判定。
     */
    private static String sanitizedBody(
            String contentBody,
            String title,
            String summary,
            String author
    ) {
        return HotspotTextSanitizer.sanitizeStoredOriginalBody(
                contentBody,
                "html",
                "",
                title,
                summary,
                author,
                ""
        ).body();
    }

    private static boolean isReadableMedia(
            InspirationMediaDTO media,
            String coverUrl,
            String inspirationType
    ) {
        if (media == null) {
            return false;
        }
        return isReadableMedia(
                media.type(),
                media.sourceUrl(),
                media.source(),
                coverUrl,
                inspirationType
        );
    }

    private static boolean isReadableMedia(
            String rawType,
            String rawSourceUrl,
            String rawSource,
            String coverUrl,
            String inspirationType
    ) {
        String sourceUrl = clean(rawSourceUrl);
        if (!isHttpUrl(sourceUrl) || sameMediaUrl(sourceUrl, coverUrl)) {
            return false;
        }
        String type = clean(rawType).toLowerCase(Locale.ROOT);
        String source = clean(rawSource).toLowerCase(Locale.ROOT);
        if (COVER_MEDIA_SOURCES.contains(source)) {
            return false;
        }
        if ("video".equals(type) || "audio".equals(type)) {
            return true;
        }
        if (!"image".equals(type)) {
            return false;
        }
        if (CONTENT_IMAGE_SOURCES.contains(source)) {
            return true;
        }
        return clean(inspirationType).equalsIgnoreCase("image")
                || clean(inspirationType).equalsIgnoreCase("social") && !source.isBlank();
    }

    private static final Set<String> COVER_MEDIA_SOURCES = Set.of(
            "feed_cover",
            "json_feed_cover",
            "platform_cover",
            "source_cover",
            "platform_logo",
            "source_logo",
            "feed_html_video_poster",
            "page_cover",
            "album_cover",
            "book_cover"
    );

    private static final Set<String> CONTENT_IMAGE_SOURCES = Set.of(
            "feed_content",
            "feed_enclosure",
            "json_feed_attachment",
            "page_readability",
            "page_trafilatura",
            "page_browser",
            "page_jsoup",
            "social_media",
            "adapter_media",
            "entry_media"
    );

    private static boolean isHttpUrl(String value) {
        String text = clean(value).toLowerCase(Locale.ROOT);
        return text.startsWith("https://") || text.startsWith("http://");
    }

    private static boolean sameMediaUrl(String first, String second) {
        String left = normalizedMediaUrl(first);
        String right = normalizedMediaUrl(second);
        return !left.isBlank() && left.equals(right);
    }

    private static String normalizedMediaUrl(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(text);
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            String path = clean(uri.getPath());
            return host.isBlank() ? text : host + path;
        } catch (Exception ignored) {
            return text;
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
