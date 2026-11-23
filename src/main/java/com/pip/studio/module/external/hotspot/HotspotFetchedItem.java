package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第三方热点协议解析出的标准条目，不承载平台、渠道、榜单或持久化业务上下文。
 */
public record HotspotFetchedItem(
        String title,
        String source,
        String url,
        String canonicalUrl,
        String finalUrl,
        String clickUrl,
        String imageUrl,
        String coverSource,
        double coverConfidence,
        String coverFallbackReason,
        double hot,
        double rawHeatValue,
        String heatSignalType,
        double heatConfidence,
        String description,
        String publishedAt,
        String publishedAtRawText,
        String publishedAtSource,
        String publishedAtPrecision,
        double publishedAtConfidence,
        String externalId,
        int rankNo,
        double rankConfidence,
        String rawHeatText,
        String metricType,
        String metricUnit,
        double metricConfidence,
        String metricJson,
        String author,
        String mobileUrl,
        String extractPathJson,
        String fieldCoverageJson,
        String rawPayloadDigest,
        String contentFormat,
        String contentBody,
        String sourceUpdatedAt,
        List<HotspotSourceAuthorDTO> authors,
        List<HotspotSourceMediaDTO> media,
        String sourceLifecycle
) {

    public static final String HEAT_SIGNAL_REAL_METRIC = "realMetric";
    public static final String HEAT_SIGNAL_RANK_FALLBACK = "rankFallback";
    public static final String HEAT_SIGNAL_MISSING_METRIC = "missingMetric";
    public static final String TIME_PRECISION_UNKNOWN = "unknown";
    public static final String METRIC_TYPE_UNKNOWN = "unknown";
    public static final String CONTENT_FORMAT_NONE = "none";
    public static final String SOURCE_LIFECYCLE_ACTIVE = "active";
    public static final String SOURCE_LIFECYCLE_DELETED = "deleted";
    public static final String SOURCE_LIFECYCLE_RETRACTED = "retracted";

    public static HotspotFetchedItem sourceItem(
            String title,
            String source,
            String url,
            String imageUrl,
            double hot,
            String description,
            String publishedAt,
            String externalId,
            int rankNo,
            String rawHeatText,
            String metricJson,
            String author,
            String mobileUrl,
            String rawPayloadDigest
    ) {
        double rawHeatValue = inferRawHeatValue(hot, rawHeatText, metricJson);
        String heatSignalType = inferHeatSignalType(hot, rawHeatText, metricJson, rankNo);
        double normalizedHot = HEAT_SIGNAL_MISSING_METRIC.equals(heatSignalType) ? 0D : hot;
        return sourceItem(
                title,
                source,
                url,
                imageUrl,
                normalizedHot,
                rawHeatValue,
                heatSignalType,
                inferHeatConfidence(hot, rawHeatText, metricJson, rankNo),
                description,
                publishedAt,
                externalId,
                rankNo,
                rawHeatText,
                metricJson,
                author,
                mobileUrl,
                rawPayloadDigest
        );
    }

    public static HotspotFetchedItem sourceItem(
            String title,
            String source,
            String url,
            String imageUrl,
            double hot,
            double rawHeatValue,
            String heatSignalType,
            double heatConfidence,
            String description,
            String publishedAt,
            String externalId,
            int rankNo,
            String rawHeatText,
            String metricJson,
            String author,
            String mobileUrl,
            String rawPayloadDigest
    ) {
        return new HotspotFetchedItem(
                title,
                source,
                url,
                url,
                "",
                url,
                imageUrl,
                "",
                0D,
                "",
                hot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                publishedAt,
                "",
                TIME_PRECISION_UNKNOWN,
                JsonPayloads.valueOrEmpty(publishedAt).isBlank() ? 0D : 0.5D,
                externalId,
                rankNo,
                rankNo > 0 ? 1D : 0D,
                rawHeatText,
                inferMetricType(rawHeatText, metricJson),
                "",
                rawHeatValue > 0D ? 1D : 0D,
                metricJson,
                author,
                mobileUrl,
                "{}",
                "{}",
                rawPayloadDigest,
                CONTENT_FORMAT_NONE,
                "",
                "",
                defaultAuthors(author),
                defaultMedia(imageUrl, ""),
                SOURCE_LIFECYCLE_ACTIVE
        );
    }

    public HotspotFetchedItem(
            String title,
            String source,
            String url,
            String canonicalUrl,
            String finalUrl,
            String clickUrl,
            String imageUrl,
            String coverSource,
            double coverConfidence,
            String coverFallbackReason,
            double hot,
            double rawHeatValue,
            String heatSignalType,
            double heatConfidence,
            String description,
            String publishedAt,
            String publishedAtRawText,
            String publishedAtSource,
            String publishedAtPrecision,
            double publishedAtConfidence,
            String externalId,
            int rankNo,
            double rankConfidence,
            String rawHeatText,
            String metricType,
            String metricUnit,
            double metricConfidence,
            String metricJson,
            String author,
            String mobileUrl,
            String extractPathJson,
            String fieldCoverageJson,
            String rawPayloadDigest,
            String contentFormat,
            String contentBody,
            String sourceUpdatedAt
    ) {
        this(
                title,
                source,
                url,
                canonicalUrl,
                finalUrl,
                clickUrl,
                imageUrl,
                coverSource,
                coverConfidence,
                coverFallbackReason,
                hot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                publishedAtRawText,
                publishedAtSource,
                publishedAtPrecision,
                publishedAtConfidence,
                externalId,
                rankNo,
                rankConfidence,
                rawHeatText,
                metricType,
                metricUnit,
                metricConfidence,
                metricJson,
                author,
                mobileUrl,
                extractPathJson,
                fieldCoverageJson,
                rawPayloadDigest,
                contentFormat,
                contentBody,
                sourceUpdatedAt,
                defaultAuthors(author),
                defaultMedia(imageUrl, coverSource),
                SOURCE_LIFECYCLE_ACTIVE
        );
    }

    public HotspotFetchedItem {
        title = JsonPayloads.valueOrEmpty(title);
        source = JsonPayloads.valueOrEmpty(source);
        url = JsonPayloads.valueOrEmpty(url);
        canonicalUrl = JsonPayloads.valueOrEmpty(canonicalUrl);
        finalUrl = JsonPayloads.valueOrEmpty(finalUrl);
        clickUrl = JsonPayloads.valueOrEmpty(clickUrl);
        imageUrl = JsonPayloads.valueOrEmpty(imageUrl);
        coverSource = JsonPayloads.valueOrEmpty(coverSource);
        coverConfidence = boundedConfidence(coverConfidence);
        coverFallbackReason = JsonPayloads.valueOrEmpty(coverFallbackReason);
        hot = Math.max(hot, 0D);
        rawHeatValue = Math.max(rawHeatValue, 0D);
        heatSignalType = normalizeHeatSignalType(heatSignalType);
        heatConfidence = boundedConfidence(heatConfidence);
        description = JsonPayloads.valueOrEmpty(description);
        publishedAt = JsonPayloads.valueOrEmpty(publishedAt);
        publishedAtRawText = JsonPayloads.valueOrEmpty(publishedAtRawText);
        publishedAtSource = JsonPayloads.valueOrEmpty(publishedAtSource);
        publishedAtPrecision = JsonPayloads.blankDefault(publishedAtPrecision, TIME_PRECISION_UNKNOWN);
        publishedAtConfidence = boundedConfidence(publishedAtConfidence);
        externalId = JsonPayloads.valueOrEmpty(externalId);
        rankNo = Math.max(rankNo, 0);
        rankConfidence = boundedConfidence(rankConfidence);
        rawHeatText = JsonPayloads.valueOrEmpty(rawHeatText);
        metricType = JsonPayloads.blankDefault(metricType, METRIC_TYPE_UNKNOWN);
        metricUnit = JsonPayloads.valueOrEmpty(metricUnit);
        metricConfidence = boundedConfidence(metricConfidence);
        metricJson = JsonPayloads.blankDefault(metricJson, "{}");
        author = JsonPayloads.valueOrEmpty(author);
        mobileUrl = JsonPayloads.valueOrEmpty(mobileUrl);
        extractPathJson = JsonPayloads.blankDefault(extractPathJson, "{}");
        fieldCoverageJson = JsonPayloads.blankDefault(fieldCoverageJson, "{}");
        rawPayloadDigest = JsonPayloads.valueOrEmpty(rawPayloadDigest);
        contentFormat = JsonPayloads.blankDefault(contentFormat, CONTENT_FORMAT_NONE).toLowerCase();
        contentBody = JsonPayloads.valueOrEmpty(contentBody);
        description = HotspotFeedContentPolicy.displaySummary(url, description, contentBody);
        sourceUpdatedAt = JsonPayloads.valueOrEmpty(sourceUpdatedAt);
        sourceLifecycle = normalizeSourceLifecycle(sourceLifecycle);
        if (contentBody.isBlank()) {
            contentFormat = CONTENT_FORMAT_NONE;
        }
        authors = normalizeAuthors(authors, author);
        media = normalizeMedia(media, imageUrl, coverSource);
    }

    HotspotFetchedItem withContent(String format, String body, String sourceUpdatedAt) {
        return new HotspotFetchedItem(
                title,
                source,
                url,
                canonicalUrl,
                finalUrl,
                clickUrl,
                imageUrl,
                coverSource,
                coverConfidence,
                coverFallbackReason,
                hot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                publishedAtRawText,
                publishedAtSource,
                publishedAtPrecision,
                publishedAtConfidence,
                externalId,
                rankNo,
                rankConfidence,
                rawHeatText,
                metricType,
                metricUnit,
                metricConfidence,
                metricJson,
                author,
                mobileUrl,
                extractPathJson,
                fieldCoverageJson,
                rawPayloadDigest,
                format,
                body,
                sourceUpdatedAt,
                authors,
                media,
                sourceLifecycle
        );
    }

    HotspotFetchedItem withContentSource(String source) {
        ObjectNode extractPath = JsonPayloads.objectNode();
        var existing = JsonPayloads.parseJson(extractPathJson);
        if (existing != null && existing.isObject()) {
            extractPath.setAll((ObjectNode) existing);
        }
        extractPath.put("contentSource", JsonPayloads.valueOrEmpty(source));
        return new HotspotFetchedItem(
                title,
                this.source,
                url,
                canonicalUrl,
                finalUrl,
                clickUrl,
                imageUrl,
                coverSource,
                coverConfidence,
                coverFallbackReason,
                hot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                publishedAtRawText,
                publishedAtSource,
                publishedAtPrecision,
                publishedAtConfidence,
                externalId,
                rankNo,
                rankConfidence,
                rawHeatText,
                metricType,
                metricUnit,
                metricConfidence,
                metricJson,
                author,
                mobileUrl,
                JsonPayloads.toJsonString(extractPath),
                fieldCoverageJson,
                rawPayloadDigest,
                contentFormat,
                contentBody,
                sourceUpdatedAt,
                authors,
                media,
                sourceLifecycle
        );
    }

    HotspotFetchedItem withSourceMetadata(
            List<HotspotSourceAuthorDTO> sourceAuthors,
            List<HotspotSourceMediaDTO> sourceMedia
    ) {
        List<HotspotSourceAuthorDTO> mergedAuthors = mergeAuthors(authors, sourceAuthors);
        List<HotspotSourceMediaDTO> mergedMedia = mergeMedia(media, sourceMedia);
        String primaryAuthor = mergedAuthors.stream()
                .map(HotspotSourceAuthorDTO::name)
                .filter(value -> !JsonPayloads.valueOrEmpty(value).isBlank())
                .findFirst()
                .orElse(author);
        String primaryImage = mergedMedia.stream()
                .filter(item -> "image".equals(item.type()))
                .map(HotspotSourceMediaDTO::sourceUrl)
                .filter(value -> !JsonPayloads.valueOrEmpty(value).isBlank())
                .findFirst()
                .orElse(imageUrl);
        return new HotspotFetchedItem(
                title,
                source,
                url,
                canonicalUrl,
                finalUrl,
                clickUrl,
                primaryImage,
                coverSource,
                coverConfidence,
                coverFallbackReason,
                hot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                publishedAtRawText,
                publishedAtSource,
                publishedAtPrecision,
                publishedAtConfidence,
                externalId,
                rankNo,
                rankConfidence,
                rawHeatText,
                metricType,
                metricUnit,
                metricConfidence,
                metricJson,
                primaryAuthor,
                mobileUrl,
                extractPathJson,
                fieldCoverageJson,
                rawPayloadDigest,
                contentFormat,
                contentBody,
                sourceUpdatedAt,
                mergedAuthors,
                mergedMedia,
                sourceLifecycle
        );
    }

    HotspotFetchedItem withSourceLifecycle(String lifecycle) {
        return new HotspotFetchedItem(
                title,
                source,
                url,
                canonicalUrl,
                finalUrl,
                clickUrl,
                imageUrl,
                coverSource,
                coverConfidence,
                coverFallbackReason,
                hot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                publishedAtRawText,
                publishedAtSource,
                publishedAtPrecision,
                publishedAtConfidence,
                externalId,
                rankNo,
                rankConfidence,
                rawHeatText,
                metricType,
                metricUnit,
                metricConfidence,
                metricJson,
                author,
                mobileUrl,
                extractPathJson,
                fieldCoverageJson,
                rawPayloadDigest,
                contentFormat,
                contentBody,
                sourceUpdatedAt,
                authors,
                media,
                lifecycle
        );
    }

    public boolean sourceRemoval() {
        return SOURCE_LIFECYCLE_DELETED.equals(sourceLifecycle)
                || SOURCE_LIFECYCLE_RETRACTED.equals(sourceLifecycle);
    }

    private static String normalizeSourceLifecycle(String value) {
        String lifecycle = JsonPayloads.valueOrEmpty(value).strip().toLowerCase();
        return switch (lifecycle) {
            case SOURCE_LIFECYCLE_DELETED, SOURCE_LIFECYCLE_RETRACTED -> lifecycle;
            default -> SOURCE_LIFECYCLE_ACTIVE;
        };
    }

    private static List<HotspotSourceAuthorDTO> normalizeAuthors(
            List<HotspotSourceAuthorDTO> values,
            String fallbackAuthor
    ) {
        return mergeAuthors(defaultAuthors(fallbackAuthor), values);
    }

    private static List<HotspotSourceMediaDTO> normalizeMedia(
            List<HotspotSourceMediaDTO> values,
            String fallbackImage,
            String coverSource
    ) {
        return mergeMedia(defaultMedia(fallbackImage, coverSource), values);
    }

    private static List<HotspotSourceAuthorDTO> defaultAuthors(String author) {
        String name = JsonPayloads.valueOrEmpty(author).strip();
        return name.isBlank()
                ? List.of()
                : List.of(new HotspotSourceAuthorDTO(name, "", ""));
    }

    private static List<HotspotSourceMediaDTO> defaultMedia(String imageUrl, String coverSource) {
        String url = JsonPayloads.valueOrEmpty(imageUrl).strip();
        return url.isBlank()
                ? List.of()
                : List.of(new HotspotSourceMediaDTO(
                "image",
                url,
                coverSource,
                "",
                "",
                0L,
                0L,
                0,
                0
        ));
    }

    private static List<HotspotSourceAuthorDTO> mergeAuthors(
            List<HotspotSourceAuthorDTO> first,
            List<HotspotSourceAuthorDTO> second
    ) {
        Map<String, HotspotSourceAuthorDTO> unique = new LinkedHashMap<>();
        for (HotspotSourceAuthorDTO author : joined(first, second)) {
            if (author == null) {
                continue;
            }
            String name = JsonPayloads.valueOrEmpty(author.name()).strip().toLowerCase();
            String key = !name.isBlank()
                    ? "name:" + name
                    : "profile:" + author.url() + "\n" + author.avatarUrl();
            if (!key.isBlank()) {
                HotspotSourceAuthorDTO existing = unique.get(key);
                if (existing == null
                        || metadataRichness(author) > metadataRichness(existing)) {
                    unique.put(key, author);
                }
            }
        }
        return List.copyOf(unique.values());
    }

    private static int metadataRichness(HotspotSourceAuthorDTO author) {
        int score = JsonPayloads.valueOrEmpty(author.name()).isBlank() ? 0 : 1;
        score += JsonPayloads.valueOrEmpty(author.url()).isBlank() ? 0 : 1;
        score += JsonPayloads.valueOrEmpty(author.avatarUrl()).isBlank() ? 0 : 1;
        return score;
    }

    private static List<HotspotSourceMediaDTO> mergeMedia(
            List<HotspotSourceMediaDTO> first,
            List<HotspotSourceMediaDTO> second
    ) {
        Map<String, HotspotSourceMediaDTO> unique = new LinkedHashMap<>();
        for (HotspotSourceMediaDTO media : joined(first, second)) {
            if (media == null || JsonPayloads.valueOrEmpty(media.sourceUrl()).isBlank()) {
                continue;
            }
            String key = media.type() + "\n" + media.sourceUrl();
            unique.putIfAbsent(key, media);
        }
        return List.copyOf(unique.values());
    }

    private static <T> List<T> joined(List<T> first, List<T> second) {
        ArrayList<T> values = new ArrayList<>();
        if (first != null) {
            values.addAll(first);
        }
        if (second != null) {
            values.addAll(second);
        }
        return values;
    }

    private static double inferRawHeatValue(double hot, String rawHeatText, String metricJson) {
        if (hot <= 0D) {
            return 0D;
        }
        return !JsonPayloads.valueOrEmpty(rawHeatText).strip().isBlank() || hasMetricJson(metricJson) ? hot : 0D;
    }

    private static String inferHeatSignalType(double hot, String rawHeatText, String metricJson, int rankNo) {
        if (inferRawHeatValue(hot, rawHeatText, metricJson) > 0D) {
            return HEAT_SIGNAL_REAL_METRIC;
        }
        return rankNo > 0 && hot > 0D ? HEAT_SIGNAL_RANK_FALLBACK : HEAT_SIGNAL_MISSING_METRIC;
    }

    private static double inferHeatConfidence(double hot, String rawHeatText, String metricJson, int rankNo) {
        return switch (inferHeatSignalType(hot, rawHeatText, metricJson, rankNo)) {
            case HEAT_SIGNAL_REAL_METRIC -> 1D;
            case HEAT_SIGNAL_RANK_FALLBACK -> 0.35D;
            default -> 0D;
        };
    }

    private static boolean hasMetricJson(String metricJson) {
        String text = JsonPayloads.valueOrEmpty(metricJson).strip();
        return !text.isBlank() && !"{}".equals(text);
    }

    private static String inferMetricType(String rawHeatText, String metricJson) {
        return !JsonPayloads.valueOrEmpty(rawHeatText).strip().isBlank() || hasMetricJson(metricJson)
                ? "unknownMetric"
                : METRIC_TYPE_UNKNOWN;
    }

    private static String normalizeHeatSignalType(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        return switch (text) {
            case HEAT_SIGNAL_REAL_METRIC, HEAT_SIGNAL_RANK_FALLBACK, HEAT_SIGNAL_MISSING_METRIC -> text;
            default -> HEAT_SIGNAL_MISSING_METRIC;
        };
    }

    private static double boundedConfidence(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0D;
        }
        return Math.max(0D, Math.min(value, 1D));
    }
}
