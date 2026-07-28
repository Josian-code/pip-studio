package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 热点全网排名和统一热度查询行。
 */
@Data
public class HotspotHeatRankRow {

    private Long hotspotItemId;
    private Integer heatRankNo;
    private BigDecimal heatScore;
}
