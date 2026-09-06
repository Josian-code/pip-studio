package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 灵感关注菜单项。
 */
@Value
@Builder
@Schema(name = "InspirationFollowVO", description = "灵感关注菜单项")
public class InspirationFollowVO {

    Long followId;
    String followScene;
    String targetType;
    Long targetId;
    Long platformId;
    Long channelId;
    String key;
    String name;
    String customTitle;
    String category;
    Boolean isPrivate;
    Boolean hideFromTimeline;
    String sourceUrl;
    String sourceKind;
    String description;
    String iconSourceUrl;
    String iconStorageKey;
    String platformKey;
    String platformName;
    String platformLogoSourceUrl;
    String platformLogoStorageKey;
    String inspirationType;
    String sourceScope;
    Boolean customSource;
    Boolean pinned;
    Integer sortWeight;
    Long unreadCount;
    LocalDateTime followedTime;
}
