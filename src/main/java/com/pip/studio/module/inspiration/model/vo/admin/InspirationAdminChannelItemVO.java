package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台渠道内容响应。
 */
@Value
@Builder(toBuilder = true)
public class InspirationAdminChannelItemVO {

    Long itemId;
    Long channelId;
    Long workspaceId;
    String channelItemKey;
    String externalId;
    String title;
    String summary;
    String author;
    String contentLanguage;
    String sourceUrl;
    String canonicalUrl;
    String coverUrl;
    String contentFormat;
    String contentText;
    String contentPreviewStatus;
    java.util.List<com.pip.studio.module.inspiration.model.vo.InspirationMediaVO> media;
    Long contentSizeBytes;
    String mediaJson;
    LocalDateTime publishedTime;
    LocalDateTime sourceUpdatedTime;
    LocalDateTime feedTime;
    Integer currentRankNo;
    Boolean heatAvailable;
    String currentRawHeatText;
    BigDecimal currentRawHeatValue;
    BigDecimal heatScore;
    Long hotspotId;
    BigDecimal globalHeatScore;
    BigDecimal heatChange;
    String trendStatus;
    Integer channelCoverageCount;
    Integer platformCoverageCount;
    String metricJson;
    String complianceStatus;
    String rightsStatus;
    LocalDateTime firstSeenTime;
    LocalDateTime lastSeenTime;
    LocalDateTime contentChangedTime;
    String presenceStatus;
    LocalDateTime updateTime;
}
