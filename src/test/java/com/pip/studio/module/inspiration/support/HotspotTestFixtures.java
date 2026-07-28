package com.pip.studio.module.inspiration.support;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;

import java.util.List;

/**
 * 热点业务 DTO 测试夹具。
 */
public final class HotspotTestFixtures {

    private HotspotTestFixtures() {
    }

    public static HotspotFetchedItem sourceItem(
            String title,
            String source,
            String url,
            String imageUrl,
            double hot,
            String description,
            String publishedAt,
            boolean queryMatched,
            String externalId,
            int rankNo,
            String rawHeatText,
            String metricJson,
            String author,
            String mobileUrl,
            String rawPayloadDigest
    ) {
        double rawHeatValue = hasMetric(hot, rawHeatText, metricJson) ? hot : 0D;
        String heatSignalType = rawHeatValue > 0D
                ? HotspotFetchedItem.HEAT_SIGNAL_REAL_METRIC
                : rankNo > 0 && hot > 0D
                ? HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK
                : HotspotFetchedItem.HEAT_SIGNAL_MISSING_METRIC;
        double normalizedHot = HotspotFetchedItem.HEAT_SIGNAL_MISSING_METRIC.equals(heatSignalType) ? 0D : hot;
        double heatConfidence = switch (heatSignalType) {
            case HotspotFetchedItem.HEAT_SIGNAL_REAL_METRIC -> 1D;
            case HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK -> 0.35D;
            default -> 0D;
        };
        return sourceItem(
                title,
                source,
                url,
                imageUrl,
                normalizedHot,
                rawHeatValue,
                heatSignalType,
                heatConfidence,
                description,
                publishedAt,
                queryMatched,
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
            boolean queryMatched,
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
                "",
                "",
                "",
                HotspotFetchedItem.COLLECTION_MODE_HOT_LIST,
                "",
                "",
                "",
                "",
                "",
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
                HotspotFetchedItem.TIME_PRECISION_UNKNOWN,
                JsonPayloads.valueOrEmpty(publishedAt).isBlank() ? 0D : 0.5D,
                "",
                "",
                "",
                queryMatched,
                externalId,
                rankNo,
                rankNo > 0 ? 1D : 0D,
                0,
                rawHeatText,
                rawHeatValue > 0D || hasMetric(hot, rawHeatText, metricJson)
                        ? "unknownMetric"
                        : HotspotFetchedItem.METRIC_TYPE_UNKNOWN,
                "",
                rawHeatValue > 0D ? 1D : 0D,
                metricJson,
                author,
                mobileUrl,
                "{}",
                "{}",
                rawPayloadDigest,
                HotspotFetchedItem.CONTENT_FORMAT_NONE,
                "",
                "",
                JsonPayloads.valueOrEmpty(author).isBlank()
                        ? List.of()
                        : List.of(new HotspotSourceAuthorDTO(author, "", "")),
                JsonPayloads.valueOrEmpty(imageUrl).isBlank()
                        ? List.of()
                        : List.of(new HotspotSourceMediaDTO(
                        "image",
                        imageUrl,
                        "",
                        "",
                        "",
                        0L,
                        0L,
                        0,
                        0
                )),
                HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE
        );
    }

    private static boolean hasMetric(double hot, String rawHeatText, String metricJson) {
        String metric = JsonPayloads.valueOrEmpty(metricJson).strip();
        return hot > 0D
                && (!JsonPayloads.valueOrEmpty(rawHeatText).strip().isBlank()
                || (!metric.isBlank() && !"{}".equals(metric)));
    }
}
