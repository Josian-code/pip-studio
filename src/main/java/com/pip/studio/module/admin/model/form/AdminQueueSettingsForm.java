package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 管理后台队列配置请求。
 */
@Data
@Schema(name = "AdminQueueSettingsForm", description = "管理后台队列配置请求")
public class AdminQueueSettingsForm {

    @Schema(description = "是否允许队列调度")
    private Boolean dispatchEnabled = true;

    @Min(value = 1)
    @Max(value = 64)
    @Schema(description = "集群最大并发数")
    private Integer maxConcurrency = 16;

    @Min(value = 0)
    @Max(value = 50)
    @Schema(description = "为热点刷新任务保留的集群并发百分比")
    private Integer hotspotReservedPercent = 25;

    @Min(value = 0)
    @Max(value = 50)
    @Schema(description = "为非热点刷新任务保留的集群并发百分比")
    private Integer generalReservedPercent = 25;

    @Min(value = 1)
    @Max(value = 30)
    @Schema(description = "Redis 队列阻塞等待秒数")
    private Integer pollIntervalSeconds = 1;

    @Min(value = 30)
    @Max(value = 3600)
    @Schema(description = "默认超时秒数")
    private Integer defaultTimeoutSeconds = 300;

    @Min(value = 3)
    @Max(value = 60)
    @Schema(description = "取消宽限秒数")
    private Integer graceTimeoutSeconds = 10;
}
