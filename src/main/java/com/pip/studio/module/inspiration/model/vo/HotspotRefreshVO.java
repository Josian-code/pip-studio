package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Map;

/**
 * 热点刷新响应。
 */
@Value
@Builder(toBuilder = true)
@Schema(name = "HotspotRefreshVO", description = "热点刷新响应")
public class HotspotRefreshVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "同步数量")
    Integer count;

    @Schema(description = "刷新数量")
    Integer refreshedCount;

    @Schema(description = "渠道数量")
    Integer channelCount;

    @Schema(description = "失败来源数量")
    Integer failedCount;

    @Schema(description = "跳过来源数量")
    Integer skippedCount;

    @Schema(description = "刷新间隔冷却中的来源数量")
    Integer cooldownCount;

    @Schema(description = "批次 ID")
    String batchId;

    @Schema(description = "触发方式")
    String triggerType;

    @Schema(description = "全局调度预算")
    Map<String, Object> globalBudget;

    @Schema(description = "批次 envelope")
    Map<String, Object> batchEnvelope;

    @Schema(description = "计划渠道数量")
    Integer plannedChannelCount;

    @Schema(description = "实际执行渠道数量")
    Integer executedChannelCount;

    @Schema(description = "部分成功或未完整执行渠道数量")
    Integer partialChannelCount;

    @Schema(description = "暂停或降级渠道数量")
    Integer degradedChannelCount;

    @Schema(description = "写入的来源质量快照数量")
    Integer qualitySnapshotCount;

    @Schema(description = "本次更新的 Redis 缓存数量")
    Integer cacheUpdatedCount;

    @Schema(description = "本次追加的 Redis 趋势点数量")
    Integer trendPointCount;

    @Schema(description = "是否部分成功")
    Boolean partial;

    @Schema(description = "本次渠道采集是否被取消")
    Boolean canceled;

    @Schema(description = "失败渠道摘要")
    List<Map<String, Object>> failedChannels;

    @Schema(description = "限流或冷却渠道摘要")
    List<Map<String, Object>> rateLimitedChannels;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "Job 状态")
    String jobStatus;

    @Schema(description = "Trace ID")
    String traceId;
}
