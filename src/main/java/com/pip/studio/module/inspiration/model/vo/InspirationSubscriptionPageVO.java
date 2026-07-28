package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 订阅时间流游标分页。
 */
@Value
@Builder
@Schema(name = "InspirationSubscriptionPageVO", description = "订阅时间流游标分页")
public class InspirationSubscriptionPageVO {

    @Builder.Default
    List<InspirationSubscriptionItemVO> items = List.of();
    Boolean hasMore;
    String nextCursorFeedTime;
    Long nextCursorItemId;
}
