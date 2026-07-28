package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;

import java.util.List;

/**
 * 灵感模块完成业务上下文补全后的热点采集条目。
 *
 * @param title            标题
 * @param source           来源名称
 * @param platformKey      平台 key
 * @param sourceKey        渠道 key
 * @param boardKey         榜单 key
 * @param collectionMode   采集模式
 * @param timeWindow       榜单时间窗
 * @param region           区域
 * @param language         语言
 * @param mediaType        内容形态
 * @param sourceItemKey    来源内稳定条目 key
 * @param url              原文链接
 * @param canonicalUrl     规范化原文链接
 * @param finalUrl         最终跳转链接
 * @param clickUrl         前端点击链接
 * @param imageUrl         图片链接
 * @param coverSource      封面来源
 * @param coverConfidence  封面可信度，0 到 1
 * @param coverFallbackReason 封面兜底原因
 * @param hot              原始热度
 * @param rawHeatValue     平台原始数值热度，缺失时为 0
 * @param heatSignalType   热度信号类型，realMetric / rankFallback / missingMetric
 * @param heatConfidence   热度可信度，0 到 1
 * @param description      摘要
 * @param publishedAt      发布时间
 * @param publishedAtRawText 原始发布时间文本
 * @param publishedAtPrecision 发布时间精度
 * @param publishedAtConfidence 发布时间可信度，0 到 1
 * @param observedAt       榜单观测时间
 * @param capturedAt       系统采集时间
 * @param sourceTimezone   渠道时区
 * @param queryMatched     是否搜索命中
 * @param externalId       来源侧条目 ID
 * @param rankNo           来源内排名
 * @param rankConfidence   排名可信度，0 到 1
 * @param sourceTopN       渠道榜单 TopN
 * @param rawHeatText      原始热度文本
 * @param metricType       指标类型
 * @param metricUnit       指标单位
 * @param metricConfidence 指标可信度，0 到 1
 * @param metricJson       原始指标 JSON
 * @param author           作者
 * @param mobileUrl        移动端链接
 * @param extractPathJson  字段抽取路径证据 JSON
 * @param fieldCoverageJson 字段覆盖率 JSON
 * @param rawPayloadDigest 原始载荷摘要指纹
 * @param contentFormat    正文格式，none / text / html / markdown
 * @param contentBody      清洗后的 RSS 全文、社交正文或导入说明
 * @param sourceUpdatedAt  来源侧内容更新时间
 * @param authors          来源完整作者列表
 * @param media            来源完整媒体和附件列表
 * @param sourceLifecycle  来源明确生命周期：active / deleted / retracted
 */
public record HotspotFetchedItem(
        String title,
        String source,
        String platformKey,
        String sourceKey,
        String boardKey,
        String collectionMode,
        String timeWindow,
        String region,
        String language,
        String mediaType,
        String sourceItemKey,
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
        String observedAt,
        String capturedAt,
        String sourceTimezone,
        boolean queryMatched,
        String externalId,
        int rankNo,
        double rankConfidence,
        int sourceTopN,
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

    /**
     * 来自平台真实指标的热度信号。
     */
    public static final String HEAT_SIGNAL_REAL_METRIC = "realMetric";
    /**
     * 平台未给出热度时，基于排名生成的弱信号。
     */
    public static final String HEAT_SIGNAL_RANK_FALLBACK = "rankFallback";
    /**
     * 平台未给出可用热度或排名信号。
     */
    public static final String HEAT_SIGNAL_MISSING_METRIC = "missingMetric";
    /**
     * 默认热点采集模式。
     */
    public static final String COLLECTION_MODE_HOT_LIST = "hot_list";
    /**
     * 默认发布时间精度。
     */
    public static final String TIME_PRECISION_UNKNOWN = "unknown";
    /**
     * 默认指标类型。
     */
    public static final String METRIC_TYPE_UNKNOWN = "unknown";
    /**
     * 无正文。
     */
    public static final String CONTENT_FORMAT_NONE = "none";
    /**
     * 来源条目正常存在。
     */
    public static final String SOURCE_LIFECYCLE_ACTIVE = "active";
    /**
     * 来源明确删除条目。
     */
    public static final String SOURCE_LIFECYCLE_DELETED = "deleted";
    /**
     * 来源明确撤回条目。
     */
    public static final String SOURCE_LIFECYCLE_RETRACTED = "retracted";

    public HotspotFetchedItem {
        title = JsonPayloads.valueOrEmpty(title);
        source = JsonPayloads.valueOrEmpty(source);
        platformKey = JsonPayloads.valueOrEmpty(platformKey);
        sourceKey = JsonPayloads.valueOrEmpty(sourceKey);
        boardKey = JsonPayloads.valueOrEmpty(boardKey);
        collectionMode = JsonPayloads.blankDefault(collectionMode, COLLECTION_MODE_HOT_LIST);
        timeWindow = JsonPayloads.valueOrEmpty(timeWindow);
        region = JsonPayloads.valueOrEmpty(region);
        language = JsonPayloads.valueOrEmpty(language);
        mediaType = JsonPayloads.valueOrEmpty(mediaType);
        sourceItemKey = JsonPayloads.valueOrEmpty(sourceItemKey);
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
        observedAt = JsonPayloads.valueOrEmpty(observedAt);
        capturedAt = JsonPayloads.valueOrEmpty(capturedAt);
        sourceTimezone = JsonPayloads.valueOrEmpty(sourceTimezone);
        externalId = JsonPayloads.valueOrEmpty(externalId);
        rankNo = Math.max(rankNo, 0);
        rankConfidence = boundedConfidence(rankConfidence);
        sourceTopN = Math.max(sourceTopN, 0);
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
        sourceUpdatedAt = JsonPayloads.valueOrEmpty(sourceUpdatedAt);
        sourceLifecycle = normalizeSourceLifecycle(sourceLifecycle);
        if (contentBody.isBlank()) {
            contentFormat = CONTENT_FORMAT_NONE;
        }
        authors = authors == null
                ? List.of()
                : authors.stream().filter(value -> value != null).distinct().toList();
        media = media == null
                ? List.of()
                : media.stream().filter(value -> value != null).distinct().toList();
    }

    /**
     * 返回替换完整作者和媒体元数据后的统一采集条目。
     *
     * @param sourceAuthors 来源完整作者列表
     * @param sourceMedia   来源完整媒体列表
     * @return 更新元数据后的采集条目
     */
    public HotspotFetchedItem withSourceMetadata(
            List<HotspotSourceAuthorDTO> sourceAuthors,
            List<HotspotSourceMediaDTO> sourceMedia
    ) {
        return new HotspotFetchedItem(
                title,
                source,
                platformKey,
                sourceKey,
                boardKey,
                collectionMode,
                timeWindow,
                region,
                language,
                mediaType,
                sourceItemKey,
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
                observedAt,
                capturedAt,
                sourceTimezone,
                queryMatched,
                externalId,
                rankNo,
                rankConfidence,
                sourceTopN,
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
                sourceAuthors,
                sourceMedia,
                sourceLifecycle
        );
    }

    public boolean sourceRemoval() {
        return SOURCE_LIFECYCLE_DELETED.equals(sourceLifecycle)
                || SOURCE_LIFECYCLE_RETRACTED.equals(sourceLifecycle);
    }

    public HotspotFetchedItem withSourceLifecycle(String lifecycle) {
        return new HotspotFetchedItem(
                title,
                source,
                platformKey,
                sourceKey,
                boardKey,
                collectionMode,
                timeWindow,
                region,
                language,
                mediaType,
                sourceItemKey,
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
                observedAt,
                capturedAt,
                sourceTimezone,
                queryMatched,
                externalId,
                rankNo,
                rankConfidence,
                sourceTopN,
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

    private static String normalizeHeatSignalType(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        return switch (text) {
            case HEAT_SIGNAL_REAL_METRIC, HEAT_SIGNAL_RANK_FALLBACK, HEAT_SIGNAL_MISSING_METRIC -> text;
            default -> HEAT_SIGNAL_MISSING_METRIC;
        };
    }

    private static String normalizeSourceLifecycle(String value) {
        String lifecycle = JsonPayloads.valueOrEmpty(value).strip().toLowerCase();
        return switch (lifecycle) {
            case SOURCE_LIFECYCLE_DELETED, SOURCE_LIFECYCLE_RETRACTED -> lifecycle;
            default -> SOURCE_LIFECYCLE_ACTIVE;
        };
    }

    private static double boundedConfidence(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0D;
        }
        return Math.max(0D, Math.min(value, 1D));
    }
}
