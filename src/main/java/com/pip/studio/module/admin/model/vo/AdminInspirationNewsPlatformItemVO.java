package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 灵感管理资讯选题平台热点数据响应。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsPlatformItemVO", description = "灵感管理资讯选题平台热点数据响应")
public class AdminInspirationNewsPlatformItemVO {

    @Schema(description = "渠道热点事实 ID")
    Long channelItemId;

    @Schema(description = "热点条目 ID")
    Long itemId;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "标题")
    String title;

    @Schema(description = "作者或发布主体")
    String author;

    @Schema(description = "原文 URL")
    String sourceUrl;

    @Schema(description = "封面 URL")
    String coverUrl;

    @Schema(description = "最新排名")
    Integer latestRank;

    @Schema(description = "渠道原始热度文本")
    String latestRawHotText;

    @Schema(description = "渠道原始热度数值")
    BigDecimal latestRawHotValue;

    @Schema(description = "统一热度分")
    BigDecimal heatScore;

    @Schema(description = "来源指标类型")
    String metricType;

    @Schema(description = "来源指标单位")
    String metricUnit;

    @Schema(description = "热度算法版本")
    String heatVersion;

    @Schema(description = "热度计算依据")
    String heatReason;

    @Schema(description = "平台发布时间文本")
    String publishedAt;

    @Schema(description = "平台发布时间")
    LocalDateTime publishedTime;

    @Schema(description = "首次出现时间")
    LocalDateTime firstSeenTime;

    @Schema(description = "最近出现时间")
    LocalDateTime lastSeenTime;
}
