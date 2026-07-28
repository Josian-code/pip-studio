package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 一次采集记录真实命中的渠道条目。
 */
@Value
@Builder
@Schema(name = "InspirationCollectRecordItemVO", description = "灵感采集记录命中条目")
public class InspirationCollectRecordItemVO {

    @Schema(description = "观测记录 ID")
    Long observationId;

    @Schema(description = "采集记录 ID")
    Long collectRecordId;

    @Schema(description = "渠道条目 ID")
    Long channelItemId;

    @Schema(description = "归一化热点 ID，普通订阅为空")
    Long hotspotItemId;

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "渠道稳定 key")
    String channelKey;

    @Schema(description = "渠道名称")
    String channelName;

    @Schema(description = "真实来源类型：rss/json/html/custom")
    String sourceKind;

    @Schema(description = "是否具备热榜能力")
    Boolean hotlistEnabled;

    @Schema(description = "是否具备订阅能力")
    Boolean subscriptionEnabled;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "平台名称")
    String platformName;

    @Schema(description = "标题")
    String title;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "作者")
    String author;

    @Schema(description = "内容语言")
    String contentLanguage;

    @Schema(description = "来源链接")
    String sourceUrl;

    @Schema(description = "规范链接")
    String canonicalUrl;

    @Schema(description = "封面访问地址")
    String coverUrl;

    @Schema(description = "封面对象存储 key")
    String coverStorageKey;

    @Schema(description = "发布时间")
    LocalDateTime publishedTime;

    @Schema(description = "稳定时间流时间")
    LocalDateTime feedTime;

    @Schema(description = "本批观测时间")
    LocalDateTime capturedTime;

    @Schema(description = "本批排名，普通订阅为空")
    Integer rankNo;

    @Schema(description = "本批原始热度文本，普通订阅为空")
    String rawHeatText;

    @Schema(description = "本批原始热度数值，普通订阅为空")
    BigDecimal rawHeatValue;

    @Schema(description = "本批统一热度分，普通订阅为空")
    BigDecimal heatScore;
}
