package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;

import java.util.List;

/**
 * 订阅发现临时预览缓存快照，只保留列表展示需要的轻量字段，不缓存正文。
 *
 * @param fetchedAt 抓取时间
 * @param items     预览条目
 */
public record InspirationDiscoveryPreviewSnapshot(
        String fetchedAt,
        List<Item> items
) {

    /**
     * 临时预览条目。
     *
     * @param title                 标题
     * @param summary               摘要
     * @param author                作者
     * @param contentLanguage       内容语言
     * @param sourceUrl             来源链接
     * @param canonicalUrl          规范化链接
     * @param coverSourceUrl        封面来源链接
     * @param coverSource           封面提取方式
     * @param publishedAt           发布时间
     * @param sourceUpdatedAt       来源更新时间
     * @param capturedAt            采集时间
     * @param publishedTimeReliable 发布时间是否可信
     * @param rawHeatText           原始热度文本
     * @param rawHeatValue          原始热度数值
     * @param metricJson            原始指标 JSON
     * @param contentAvailable      Feed 是否携带正文
     * @param media                 有界媒体列表
     */
    public record Item(
            String title,
            String summary,
            String author,
            String contentLanguage,
            String sourceUrl,
            String canonicalUrl,
            String coverSourceUrl,
            String coverSource,
            String publishedAt,
            String sourceUpdatedAt,
            String capturedAt,
            boolean publishedTimeReliable,
            String rawHeatText,
            double rawHeatValue,
            String metricJson,
            boolean contentAvailable,
            List<HotspotSourceMediaDTO> media,
            List<SocialPostLink> postLinks
    ) {
    }
}
