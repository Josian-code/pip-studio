package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台归一化热点来源响应。
 */
@Value
@Builder
public class InspirationAdminHotspotSourceVO {

    Long itemId;
    Long channelId;
    String channelKey;
    String channelName;
    Long platformId;
    String platformKey;
    String platformName;
    String title;
    String sourceUrl;
    String canonicalUrl;
    Integer currentRankNo;
    String currentRawHeatText;
    BigDecimal currentRawHeatValue;
    BigDecimal heatScore;
    String metricJson;
    LocalDateTime publishedTime;
    LocalDateTime lastSeenTime;
    String presenceStatus;
}
