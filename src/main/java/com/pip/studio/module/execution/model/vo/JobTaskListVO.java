package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 任务列表响应。
 */
@Value
@Builder
@Schema(name = "JobTaskListVO", description = "Job 任务列表响应")
public class JobTaskListVO {

    @Schema(description = "任务列表")
    List<JobTaskSummaryVO> tasks;
}
