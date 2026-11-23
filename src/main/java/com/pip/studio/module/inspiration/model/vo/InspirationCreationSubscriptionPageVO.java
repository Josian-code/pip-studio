package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.time.LocalDateTime;

/** 创作选择器的轻量投影；不改变旧订阅流数值 ID 或媒体响应契约。 */
public record InspirationCreationSubscriptionPageVO(
        @Schema(description = "当前游标页的来源摘要，不含完整正文和媒体") List<ItemVO> items,
        @Schema(description = "是否还有下一页") boolean hasMore,
        @Schema(description = "下一页时间游标，可空") String nextCursorFeedTime,
        @Schema(description = "下一页条目游标，十进制字符串，可空") String nextCursorItemId) {

    /** 复用灵感 Owner 已完成权限过滤和物理分页的查询结果，ID 无损转为字符串。 */
    public static InspirationCreationSubscriptionPageVO from(InspirationSubscriptionPageVO page) {
        return new InspirationCreationSubscriptionPageVO(
                page.getItems().stream().map(item -> new ItemVO(item.getItemId().toString(),
                        item.getChannelName(), item.getInspirationType(), item.getTitle(), item.getSummary(),
                        item.getCoverSourceUrl(), item.getPlatformLogoSourceUrl(),
                        item.getPublishedTime() == null ? item.getFeedTime() : item.getPublishedTime())).toList(),
                Boolean.TRUE.equals(page.getHasMore()), page.getNextCursorFeedTime(),
                page.getNextCursorItemId() == null ? null : page.getNextCursorItemId().toString());
    }

    /** 来源类型仅供展示，不能作为输出内容形式白名单。 */
    public record ItemVO(
            @Schema(description = "灵感条目 ID，十进制字符串") String itemId,
            @Schema(description = "所属订阅频道名称") String channelName,
            @Schema(description = "来源形式，不限制目标创作形式") String inspirationType,
            @Schema(description = "来源标题，不代表已读取全文") String title,
            @Schema(description = "来源摘要") String summary,
            @Schema(description = "列表封面") String coverUrl,
            @Schema(description = "来源平台 Logo") String platformLogoUrl,
            @Schema(description = "发布时间，缺失时为收录时间") LocalDateTime publishedTime) {
    }
}
