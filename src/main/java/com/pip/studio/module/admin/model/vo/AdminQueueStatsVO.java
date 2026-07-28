package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台队列状态统计。
 */
@Value
@Builder
@Schema(name = "AdminQueueStatsVO", description = "管理后台队列状态统计")
public class AdminQueueStatsVO {

    @Schema(description = "排队中任务数")
    Long queued;

    @Schema(description = "执行中任务数")
    Long running;

    @Schema(description = "失败任务数")
    Long failed;

    @Schema(description = "已取消任务数")
    Long canceled;

    @Schema(description = "已完成任务数")
    Long completed;
}
