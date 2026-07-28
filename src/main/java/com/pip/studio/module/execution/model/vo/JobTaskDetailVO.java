package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务详情响应。
 */
@Value
@Builder
@Schema(name = "JobTaskDetailVO", description = "Job 任务详情响应")
public class JobTaskDetailVO {

    @Schema(description = "任务")
    JobTaskVO task;

    @Schema(description = "关联文章")
    JobTaskArticleVO article;

    @Schema(description = "Job 事实")
    JobTaskFactsVO job;

    @Schema(description = "任务关联账号")
    JobTaskAccountVO taskAccount;

    @Schema(description = "是否可查看完整任务数据")
    Boolean canViewTaskData;

    @Schema(description = "完整任务数据")
    JobTaskDataVO taskData;
}
