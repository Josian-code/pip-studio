package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 订阅时间流查询参数。
 */
@Data
@Schema(name = "InspirationSubscriptionListForm", description = "订阅时间流查询参数")
public class InspirationSubscriptionListForm {

    @Schema(description = "灵感类型：article、social、image、audio、video")
    private String inspirationType = "";

    @Schema(description = "指定订阅频道 ID")
    private Long channelId;

    @Schema(description = "指定订阅平台 ID，查询该平台下当前用户已订阅频道的混合时间流")
    private Long platformId;

    private boolean unreadOnly;

    @Schema(description = "个人资料库，取值 starred、later 或 notes")
    private String savedView;

    @Schema(description = "关键词")
    private String keyword = "";

    @Schema(description = "游标 feed_time")
    private String cursorFeedTime = "";

    @Schema(description = "游标条目 ID")
    private Long cursorItemId;

    @Schema(description = "返回数量")
    private Integer limit = 30;
}
