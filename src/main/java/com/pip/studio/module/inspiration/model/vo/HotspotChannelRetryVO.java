package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点失败渠道重试任务提交响应。
 */
@Value
@Builder
@Schema(name = "HotspotChannelRetryVO", description = "热点失败渠道重试任务提交响应")
public class HotspotChannelRetryVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "符合失败重试条件的渠道数量")
    Integer channelCount;

    @Schema(description = "已提交的重试任务数量")
    Integer submittedCount;

    @Schema(description = "跳过的可采集渠道数量，包含健康渠道和超过本次上限的失败渠道")
    Integer skippedCount;

    @Schema(description = "本次重试提交上限")
    Integer limit;

    @Schema(description = "已提交的渠道级重试 Job 列表")
    List<RetryJob> jobs;

    /**
     * 单个失败渠道重试任务引用。
     */
    @Value
    @Builder
    @Schema(name = "HotspotChannelRetryJobVO", description = "单个失败渠道重试任务引用")
    public static class RetryJob {

        @Schema(description = "渠道 key")
        String channelKey;

        @Schema(description = "渠道名称")
        String channelName;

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
}
