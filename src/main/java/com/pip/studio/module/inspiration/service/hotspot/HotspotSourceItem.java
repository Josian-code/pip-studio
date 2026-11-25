package com.pip.studio.module.inspiration.service.hotspot;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 热点来源项，存储单个渠道对热点的报道信息。
 */
public class HotspotSourceItem {
    private Long channelItemId;
    private Long platformId;
    private String platformName;
    private Long channelId;
    private String channelName;
    private String title;
    private BigDecimal heatScore;
    private Integer rank;
    private LocalDateTime lastSeenTime;

    public HotspotSourceItem() {
    }

    public HotspotSourceItem(
            Long channelItemId,
            Long platformId,
            String platformName,
            Long channelId,
            String channelName,
            String title,
            BigDecimal heatScore,
            Integer rank,
            LocalDateTime lastSeenTime
    ) {
        this.channelItemId = channelItemId;
        this.platformId = platformId;
        this.platformName = platformName;
        this.channelId = channelId;
        this.channelName = channelName;
        this.title = title;
        this.heatScore = heatScore;
        this.rank = rank;
        this.lastSeenTime = lastSeenTime;
    }

    public Long getChannelItemId() {
        return channelItemId;
    }

    public void setChannelItemId(Long channelItemId) {
        this.channelItemId = channelItemId;
    }

    public Long getPlatformId() {
        return platformId;
    }

    public void setPlatformId(Long platformId) {
        this.platformId = platformId;
    }

    public String getPlatformName() {
        return platformName;
    }

    public void setPlatformName(String platformName) {
        this.platformName = platformName;
    }

    public Long getChannelId() {
        return channelId;
    }

    public void setChannelId(Long channelId) {
        this.channelId = channelId;
    }

    public String getChannelName() {
        return channelName;
    }

    public void setChannelName(String channelName) {
        this.channelName = channelName;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public BigDecimal getHeatScore() {
        return heatScore;
    }

    public void setHeatScore(BigDecimal heatScore) {
        this.heatScore = heatScore;
    }

    public Integer getRank() {
        return rank;
    }

    public void setRank(Integer rank) {
        this.rank = rank;
    }

    public LocalDateTime getLastSeenTime() {
        return lastSeenTime;
    }

    public void setLastSeenTime(LocalDateTime lastSeenTime) {
        this.lastSeenTime = lastSeenTime;
    }
}
