package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.util.JsonPayloads;

import java.time.LocalDateTime;

/**
 * 热点发现层提交后的稳定逻辑事件契约。
 *
 * @param discoveryId        发现结果幂等标识
 * @param channelItemId      渠道事实 ID
 * @param hotspotId          跨渠道归一化热点 ID，普通订阅可为空
 * @param platformId         来源平台 ID
 * @param channelId          来源渠道 ID
 * @param collectRecordId    采集记录 ID
 * @param observationId      本次热榜或变化观测 ID，未写观测时为空
 * @param title              当前标题
 * @param summary            当前摘要
 * @param sourceUrl          来源原始地址
 * @param canonicalUrl       规范地址
 * @param publishedAt        来源发布时间
 * @param discoveredAt       本次发现时间
 * @param sourceUpdatedAt    来源声明的内容更新时间
 * @param changeType         变化类型：created / updated / deleted
 * @param contentChanged     本次规范内容事实是否变化
 * @param contentDigest      当前规范内容摘要指纹
 * @param mediaMetadata      媒体元数据 JSON
 * @param provenance         解析器、配置和追踪证据 JSON
 * @param contentAvailability 内容可用性：none / feed-summary / feed-content
 */
public record HotspotDiscoveredDTO(
        String discoveryId,
        Long channelItemId,
        Long hotspotId,
        Long platformId,
        Long channelId,
        Long collectRecordId,
        Long observationId,
        String title,
        String summary,
        String sourceUrl,
        String canonicalUrl,
        LocalDateTime publishedAt,
        LocalDateTime discoveredAt,
        LocalDateTime sourceUpdatedAt,
        String changeType,
        boolean contentChanged,
        String contentDigest,
        String mediaMetadata,
        String provenance,
        String contentAvailability
) {

    public HotspotDiscoveredDTO {
        discoveryId = JsonPayloads.valueOrEmpty(discoveryId);
        title = JsonPayloads.valueOrEmpty(title);
        summary = JsonPayloads.valueOrEmpty(summary);
        sourceUrl = JsonPayloads.valueOrEmpty(sourceUrl);
        canonicalUrl = JsonPayloads.valueOrEmpty(canonicalUrl);
        changeType = JsonPayloads.blankDefault(changeType, "updated");
        contentDigest = JsonPayloads.valueOrEmpty(contentDigest);
        mediaMetadata = JsonPayloads.blankDefault(mediaMetadata, "[]");
        provenance = JsonPayloads.blankDefault(provenance, "{}");
        contentAvailability = JsonPayloads.blankDefault(contentAvailability, "none");
    }
}
