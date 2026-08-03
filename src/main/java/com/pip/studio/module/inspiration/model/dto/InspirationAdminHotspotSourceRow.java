package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台归一化热点来源查询行。
 */
@Data
public class InspirationAdminHotspotSourceRow {

    private Long itemId;
    private Long channelId;
    private String channelKey;
    private String channelName;
    private Long platformId;
    private String platformKey;
    private String platformName;
    private String title;
    private String sourceUrl;
    private String canonicalUrl;
    private Integer currentRankNo;
    private String currentRawHeatText;
    private BigDecimal currentRawHeatValue;
    private BigDecimal heatScore;
    private String metricJson;
    private LocalDateTime publishedTime;
    private LocalDateTime lastSeenTime;
    private String presenceStatus;
}
