package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台归一化热点查询行。
 */
@Data
public class InspirationAdminHotspotRow {

    private Long hotspotId;
    private String hotspotKey;
    private String title;
    private String summary;
    private Long primaryChannelItemId;
    private String sourceChannelItemIdsJson;
    private BigDecimal heatScore;
    private BigDecimal heatChange;
    private LocalDateTime heatScoreTime;
    private Integer channelCoverageCount;
    private Integer platformCoverageCount;
    private String trendStatus;
    private LocalDateTime firstSeenTime;
    private LocalDateTime lastSeenTime;
    private String displayStatus;
    private String suppressionReason;
    private String mergeEvidenceJson;
    private LocalDateTime updateTime;
}
