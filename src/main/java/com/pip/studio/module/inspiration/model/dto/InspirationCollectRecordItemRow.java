package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 采集记录命中条目轻量查询行，不包含大正文。
 */
@Data
public class InspirationCollectRecordItemRow {

    private Long observationId;
    private Long collectRecordId;
    private Long channelItemId;
    private Long itemWorkspaceId;
    private Long hotspotItemId;
    private Long channelId;
    private String channelKey;
    private String channelName;
    private String sourceKind;
    private Boolean hotlistEnabled;
    private Boolean subscriptionEnabled;
    private String platformKey;
    private String platformName;
    private String title;
    private String summary;
    private String author;
    private String contentLanguage;
    private String sourceUrl;
    private String canonicalUrl;
    private String coverSourceUrl;
    private String coverStorageKey;
    private LocalDateTime publishedTime;
    private LocalDateTime feedTime;
    private LocalDateTime capturedTime;
    private Integer rankNo;
    private String rawHeatText;
    private BigDecimal rawHeatValue;
    private BigDecimal heatScore;
}
