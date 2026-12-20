package com.pip.studio.module.operation.model.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 复盘查询结果，空值表示对应的快照或口径缺失。 */
@Data
public class AnalyticsRowDTO {
    private Long groupId;
    private Long contentItemId;
    private Long accountId;
    private Long postId;
    private Long version;
    private String title;
    private String viewKind;
    private String contentType;
    private String category;
    private Integer groupCount;
    private String originalUrl;
    private String externalId;
    private LocalDate publishedOn;
    private LocalDate observedOn;
    private LocalDate baseOn;
    private LocalDate endOn;
    private Long sourceId;
    private Long baseSourceId;
    private Long endSourceId;
    private String sourceType;
    private Long views;
    private Long likes;
    private Long comments;
    private Long shares;
    private Long favorites;
    private Long followers;
    private Long reads;
    private Long watches;
    private Long plays;
    private Integer readCount;
    private Integer watchCount;
    private Integer playCount;
    private Integer readPosts;
    private Integer watchPosts;
    private Integer playPosts;
    private LocalDate fansDate;
    private Long latestViews;
    private Long latestLikes;
    private Long latestComments;
    private Long latestShares;
    private Long latestFavorites;
    private Integer postCount;
    private Integer viewCount;
    private Integer likeCount;
    private Integer commentCount;
    private Integer shareCount;
    private Integer favoriteCount;
    private Integer newCount;
    private Long noteId;
    private String note;
    private String period;
    private String status;
    private LocalDateTime createdAt;
    private Long totalCount;
}
