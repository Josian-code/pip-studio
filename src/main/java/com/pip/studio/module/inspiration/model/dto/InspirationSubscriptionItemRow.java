package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 订阅时间流轻量查询行，不包含大正文。
 */
@Data
public class InspirationSubscriptionItemRow {

    private Long itemId;
    private Long itemWorkspaceId;
    private Long channelId;
    private String channelKey;
    private String channelName;
    private String inspirationType;
    private String platformKey;
    private String platformName;
    private String platformLogoSourceUrl;
    private String platformLogoStorageKey;
    private String title;
    private String summary;
    private String xSummaryBody;
    private java.util.List<SocialPostLink> postLinks;
    /** 数据库中是否存在已写入的正文 body 或对象存储正文。 */
    private Boolean contentAvailable;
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
    private String rightsStatus;
    private String licenseCode;
    private String attributionText;
    private LocalDateTime publishedTime;
    private LocalDateTime sourceUpdatedTime;
    private Boolean publishedTimeReliable;
    private LocalDateTime feedTime;
    private LocalDateTime lastSeenTime;
    private Boolean unread;
    private Boolean starred;
    private Boolean readLater;
    private String note;
    private Boolean archived;
}
