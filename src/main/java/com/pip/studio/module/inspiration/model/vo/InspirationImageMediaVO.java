package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 图片订阅工作区的单个媒体单元。
 */
@Value
@Builder
public class InspirationImageMediaVO {

    Long itemId;
    Long channelId;
    String channelKey;
    String channelName;
    String platformKey;
    String platformName;
    String platformLogoSourceUrl;
    String title;
    String summary;
    String author;
    String sourceUrl;
    String canonicalUrl;
    LocalDateTime publishedTime;
    LocalDateTime feedTime;
    Boolean unread;
    Boolean starred;
    Boolean readLater;
    String note;
    Integer sameItemMediaCount;
    Integer mediaPosition;
    InspirationMediaVO media;
}
