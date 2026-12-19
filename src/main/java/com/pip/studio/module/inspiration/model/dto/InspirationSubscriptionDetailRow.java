package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 订阅阅读详情查询行。
 */
@Data
public class InspirationSubscriptionDetailRow {

    private Long itemId;
    private Long itemWorkspaceId;
    private Long channelId;
    private String channelKey;
    private String channelName;
    private String sourceKind;
    private String collectMode;
    private String inspirationType;
    private String platformKey;
    private String platformName;
    private String platformLogoSourceUrl;
    private String platformLogoStorageKey;
    private String title;
    private String summary;
    private String contentFormat;
    private String contentBody;
    private String contentStorageKey;
    private Long contentSizeBytes;
    private String author;
    private String contentLanguage;
    private String sourceUrl;
    private String canonicalUrl;
    private String coverSourceUrl;
    private String coverStorageKey;
    private String mediaJson;
    private String metaJson;
    private String industryJson;
    private Boolean heatAvailable;
    private String rawHeatText;
    private java.math.BigDecimal rawHeatValue;
    private String metricJson;
    private LocalDateTime publishedTime;
    private LocalDateTime sourceUpdatedTime;
    private Boolean publishedTimeReliable;
    private LocalDateTime feedTime;
    private LocalDateTime lastSeenTime;
    private Boolean unread;
    private Boolean starred;
    private Boolean readLater;
    private String note;
}
