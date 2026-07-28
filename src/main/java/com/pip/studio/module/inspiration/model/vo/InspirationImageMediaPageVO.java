package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 图片订阅媒体单元游标分页。
 */
@Value
@Builder
public class InspirationImageMediaPageVO {

    List<InspirationImageMediaVO> items;
    String nextCursorFeedTime;
    Long nextCursorItemId;
    String nextCursorMediaKey;
    Boolean hasMore;
}
