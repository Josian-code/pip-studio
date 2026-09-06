package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台渠道内容查询行。
 */
@Data
public class InspirationAdminChannelItemRow {

    private Long itemId;
    private Long channelId;
    private Long workspaceId;
    private String channelItemKey;
    private String externalId;
    private String title;
    private String summary;
    private String author;
    private String contentLanguage;
    private String sourceUrl;
    private String canonicalUrl;
    private String coverSourceUrl;
    private String coverStorageKey;
    private String contentFormat;
    private String contentBody;
    private String contentStorageKey;
    private Long contentSizeBytes;
    private String mediaJson;
    private LocalDateTime publishedTime;
    private LocalDateTime sourceUpdatedTime;
    private LocalDateTime feedTime;
    private Integer currentRankNo;
    private Boolean heatAvailable;
    private String currentRawHeatText;
    private BigDecimal currentRawHeatValue;
    private BigDecimal heatScore;
    private Long hotspotId;
    private BigDecimal globalHeatScore;
    private BigDecimal heatChange;
    private String trendStatus;
    private Integer channelCoverageCount;
    private Integer platformCoverageCount;
    private String metricJson;
    private String complianceStatus;
    private String rightsStatus;
    private LocalDateTime firstSeenTime;
    private LocalDateTime lastSeenTime;
    private LocalDateTime contentChangedTime;
    private String presenceStatus;
    private LocalDateTime updateTime;
}
