package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务动作响应。
 */
@Value
@Builder
@Schema(name = "JobTaskActionVO", description = "Job 任务动作响应")
public class JobTaskActionVO {

    @Schema(description = "动作是否成功")
    Boolean ok;

    @Schema(description = "提示消息")
    String message;

    @Schema(description = "动作后的任务")
    JobTaskVO task;
}
