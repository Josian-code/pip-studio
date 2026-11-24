package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点趋势快照。
 */
@Value
@Builder
@Schema(name = "HotspotTrendSnapshotVO", description = "热点趋势快照")
public class HotspotTrendSnapshotVO {

    @Schema(description = "采集时间")
    String capturedAt;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "该采样时刻统一热度分在当前查询范围内的排名")
    Integer heatRankNo;

    @Schema(description = "原始热度数值")
    Double rawHeatValue;

    @Schema(description = "原始热度文本")
    String rawHeatText;

    @Schema(description = "来源指标 JSON")
    String metricJson;

    @Schema(description = "统一热度分，全网事件范围 0-215")
    Double heatScore;

    @Schema(description = "热度变化")
    Double heatDelta;

    @Schema(description = "排名变化")
    Integer rankDelta;

    @Schema(description = "趋势状态")
    String trendStatus;

    @Schema(description = "观察状态：observed、off_board、stale、expired、deleted、retracted")
    String observationStatus;

    @Schema(description = "观察状态原因")
    String observationReason;

    @Schema(description = "连续缺失次数")
    Integer missCount;

    @Schema(description = "是否骤升")
    Boolean surge;

    @Schema(description = "骤升原因")
    String surgeReason;

    @Schema(description = "热度计算版本")
    String heatVersion;
}
