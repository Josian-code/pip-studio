package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点详情渠道命中。
 */
@Value
@Builder
@Schema(name = "HotspotDetailChannelOccurrenceVO", description = "热点详情渠道命中")
public class HotspotDetailChannelOccurrenceVO {

    @Schema(description = "渠道命中 ID")
    Long id;

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "渠道名称")
    String channelName;

    @Schema(description = "该来源上的热点标题")
    String title;

    @Schema(description = "该来源上的热点摘要")
    String summary;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "平台名称")
    String platformName;

    @Schema(description = "平台 Logo 地址")
    String platformLogoUrl;

    @Schema(description = "渠道内稳定条目 key")
    String channelItemKey;

    @Schema(description = "外部条目 ID")
    String externalId;

    @Schema(description = "渠道原文 URL")
    String channelUrl;

    @Schema(description = "是否已有可站内阅读的正文")
    Boolean contentAvailable;

    @Schema(description = "用户侧原文状态：ready、fetching、unavailable")
    String contentStatus;

    @Schema(description = "最近排名")
    Integer latestRank;

    @Schema(description = "最近原始热度文本")
    String latestRawHotText;

    @Schema(description = "最近原始热度")
    Double latestRawHotValue;

    @Schema(description = "当前统一热度分")
    Double heatScore;

    @Schema(description = "首次出现时间")
    String firstSeenAt;

    @Schema(description = "最近出现时间")
    String lastSeenAt;
}
