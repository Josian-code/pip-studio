package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台队列配置响应。
 */
@Value
@Builder
@Schema(name = "AdminQueueSettingsVO", description = "管理后台队列配置响应")
public class AdminQueueSettingsVO {

    @Schema(description = "是否允许队列调度")
    Boolean dispatchEnabled;

    @Schema(description = "最大并发数")
    Integer maxConcurrency;

    @Schema(description = "为热点刷新任务保留的集群并发百分比")
    Integer hotspotReservedPercent;

    @Schema(description = "为非热点刷新任务保留的集群并发百分比")
    Integer generalReservedPercent;

    @Schema(description = "Redis 队列阻塞等待秒数")
    Integer pollIntervalSeconds;

    @Schema(description = "默认超时秒数")
    Integer defaultTimeoutSeconds;

    @Schema(description = "取消宽限秒数")
    Integer graceTimeoutSeconds;
}
