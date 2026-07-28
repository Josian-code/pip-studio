package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 订阅频道未读数量查询行。
 */
@Data
public class InspirationUnreadCountRow {

    private Long channelId;
    private Long unreadCount;
}
