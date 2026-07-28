package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.util.List;

/**
 * 热点原文按需预览响应。只返回摘要和少量摘录，不返回完整正文。
 */
@Value
@Builder
@Schema(name = "HotspotArticlePreviewVO", description = "热点原文按需预览响应，只返回摘要和少量摘录，不返回完整正文")
public class HotspotArticlePreviewVO {

    @Schema(description = "热点条目 ID")
    Long itemId;

    @Schema(description = "热点稳定 key")
    String hotspotKey;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "请求 URL")
    String url;

    @Schema(description = "最终访问 URL")
    String finalUrl;

    @Schema(description = "规范化 URL")
    String canonicalUrl;

    @Schema(description = "标题")
    String title;

    @Schema(description = "作者")
    String author;

    @Schema(description = "原文发布时间，ISO 字符串")
    String publishedAt;

    @Schema(description = "抓取时间，ISO 字符串")
    String fetchedAt;

    @Schema(description = "内容 hash")
    String contentHash;

    @Schema(description = "原文 metadata JSON，仅包含 canonicalUrl、coverUrl、publishedAt、author、language、contentDigest 等轻量证据")
    String metadataJson;

    @Schema(description = "原文补全证据 JSON，记录 metadata_only、字段来源和失败原因，不包含完整正文")
    String enrichEvidenceJson;

    @Schema(description = "引用摘要")
    String summary;

    @Schema(description = "少量可引用摘录")
    List<String> excerpts;

    @Schema(description = "风险提示")
    List<String> riskTips;

    @Schema(description = "抽取状态")
    String extractStatus;

    @Schema(description = "抽取置信度")
    BigDecimal extractConfidence;

    @Schema(description = "缓存状态，hit/miss/saved/rate_limited")
    String cacheStatus;

    @Schema(description = "缓存 key，便于排查短缓存")
    String cacheKey;

    @Schema(description = "引用快照 ID；仅保存后返回")
    Long snapshotId;

    @Schema(description = "是否已保存为引用快照")
    Boolean saved;

    @Schema(description = "是否命中限流")
    Boolean rateLimited;

    @Schema(description = "限流冷却剩余秒数")
    Integer cooldownSeconds;

    @Schema(description = "建议重试时间，ISO 字符串")
    String retryAfterAt;
}
