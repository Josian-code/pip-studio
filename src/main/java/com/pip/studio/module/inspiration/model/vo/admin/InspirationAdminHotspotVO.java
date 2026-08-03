package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资讯选题后台归一化热点详情。
 */
@Value
@Builder
public class InspirationAdminHotspotVO {

    Long hotspotId;
    String hotspotKey;
    String title;
    String summary;
    Long primaryChannelItemId;
    Integer sourceCount;
    BigDecimal heatScore;
    BigDecimal heatChange;
    LocalDateTime heatScoreTime;
    Integer channelCoverageCount;
    Integer platformCoverageCount;
    String trendStatus;
    LocalDateTime firstSeenTime;
    LocalDateTime lastSeenTime;
    String displayStatus;
    String suppressionReason;
    String mergeEvidenceSummary;
    LocalDateTime updateTime;
    LocalDateTime asOfTime;
}
