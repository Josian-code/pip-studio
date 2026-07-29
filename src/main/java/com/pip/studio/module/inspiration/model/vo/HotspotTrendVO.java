package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点短窗口趋势响应。
 */
@Value
@Builder
@Schema(name = "HotspotTrendVO", description = "热点短窗口趋势响应")
public class HotspotTrendVO {

    @Schema(description = "热点稳定 key")
    String hotspotKey;

    @Schema(description = "时间范围，6h/24h/7d")
    String timeRange;

    @Schema(description = "排名范围，global=全网排名、channel=当前平台热榜排名")
    String rankScope;

    @Schema(description = "趋势状态")
    String trendStatus;

    @Schema(description = "是否骤升")
    Boolean surge;

    @Schema(description = "骤升原因")
    String surgeReason;

    @Schema(description = "热度计算版本")
    String heatVersion;

    @Schema(description = "缓存状态，fresh/fallback/empty")
    String cacheStatus;

    @Schema(description = "是否为空")
    Boolean empty;

    @Schema(description = "趋势点")
    List<HotspotTrendSnapshotVO> points;
}
