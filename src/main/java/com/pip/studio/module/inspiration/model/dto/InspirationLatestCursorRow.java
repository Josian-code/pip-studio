package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 订阅频道最新稳定游标查询行。
 */
@Data
public class InspirationLatestCursorRow {

    private Long channelId;
    private Long channelItemId;
    private LocalDateTime feedTime;
}
