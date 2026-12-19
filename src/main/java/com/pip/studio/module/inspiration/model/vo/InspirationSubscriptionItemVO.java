package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import com.pip.studio.module.inspiration.model.dto.SocialPostLink;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 订阅时间流条目。
 */
@Value
@Builder
@Schema(name = "InspirationSubscriptionItemVO", description = "订阅时间流条目")
public class InspirationSubscriptionItemVO {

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
    String author;
    String contentLanguage;
    String sourceUrl;
    String canonicalUrl;
    String coverSourceUrl;
    String coverStorageKey;
    List<InspirationMediaVO> mediaPreview;
    Integer mediaCount;
    Boolean hasMoreMedia;
    String contentStatus;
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
    Boolean archived;
}
