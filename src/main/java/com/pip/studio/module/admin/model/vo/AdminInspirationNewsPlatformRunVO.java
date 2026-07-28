package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 灵感管理资讯选题平台采集记录响应。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsPlatformRunVO", description = "灵感管理资讯选题平台采集记录响应")
public class AdminInspirationNewsPlatformRunVO {

    @Schema(description = "采集运行 ID")
    Long runId;

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "触发方式")
    String triggerType;

    @Schema(description = "批次 ID")
    String batchId;

    @Schema(description = "运行状态")
    String status;

    @Schema(description = "开始时间")
    LocalDateTime startedTime;

    @Schema(description = "结束时间")
    LocalDateTime finishedTime;

    @Schema(description = "抓取数量")
    Integer fetchedCount;

    @Schema(description = "新增数量")
    Integer insertedCount;

    @Schema(description = "更新数量")
    Integer updatedCount;

    @Schema(description = "失败数量")
    Integer failedCount;

    @Schema(description = "错误码")
    String errorCode;

    @Schema(description = "错误信息")
    String errorMessage;

    @Schema(description = "耗时毫秒")
    Long latencyMillis;

    @Schema(description = "操作用户 ID")
    Long operatorUserId;
}
