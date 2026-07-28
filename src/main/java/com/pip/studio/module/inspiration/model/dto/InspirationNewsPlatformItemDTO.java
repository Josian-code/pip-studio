package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台平台热点数据行，用于展示某平台渠道事实中的热点命中。
 */
@Value
@Builder
public class InspirationNewsPlatformItemDTO {

    Long channelItemId;
    Long itemId;
    String platformKey;
    String channelKey;
    String title;
    String author;
    String sourceUrl;
    String coverUrl;
    Integer latestRank;
    String latestRawHotText;
    BigDecimal latestRawHotValue;
    BigDecimal heatScore;
    String metricType;
    String metricUnit;
    String heatVersion;
    String heatReason;
    String publishedAt;
    LocalDateTime publishedTime;
    LocalDateTime firstSeenTime;
    LocalDateTime lastSeenTime;
}
