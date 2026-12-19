package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import com.pip.studio.module.inspiration.model.dto.SocialPostLink;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;

/**
 * 订阅内容阅读详情。
 */
@Value
@Builder
@Schema(name = "InspirationSubscriptionDetailVO", description = "订阅内容阅读详情")
public class InspirationSubscriptionDetailVO {

    Long itemId;
    Long channelId;
    String channelKey;
    String channelName;
    String inspirationType;
    String platformKey;
    String platformName;
    String platformLogoSourceUrl;
    String platformLogoStorageKey;
    String title;
    String summary;
    List<SocialPostLink> postLinks;
    String contentFormat;
    String contentBody;
    Long contentSizeBytes;
    String contentStatus;
    String contentSource;
    BigDecimal contentQuality;
    LocalDateTime contentFetchedTime;
    String author;
    String contentLanguage;
    String sourceUrl;
    String canonicalUrl;
    String coverSourceUrl;
    String coverStorageKey;
    List<InspirationMediaVO> media;
    InspirationSocialContextVO socialContext;
    String industryJson;
    Boolean heatAvailable;
    String rawHeatText;
    java.math.BigDecimal rawHeatValue;
    String metricJson;
    LocalDateTime publishedTime;
    LocalDateTime sourceUpdatedTime;
    Boolean publishedTimeReliable;
    LocalDateTime feedTime;
    LocalDateTime lastSeenTime;
    Boolean unread;
    Boolean starred;
    Boolean readLater;
    String note;
}
