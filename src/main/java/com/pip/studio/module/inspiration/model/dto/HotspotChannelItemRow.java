package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 热榜渠道当前事实分页查询行。
 */
@Data
public class HotspotChannelItemRow {

    private Long hotspotItemId;
    private Long channelItemId;
    private String rawHeatText;
    private BigDecimal rawHeatValue;
    private BigDecimal heatScore;
    private Integer scopeRankNo;
    private Integer channelCount;
    private LocalDateTime snapshotTime;
}
