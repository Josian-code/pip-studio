package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务 SSE 入口错误响应。
 */
@Value
@Builder
@Schema(name = "JobTaskEventErrorVO", description = "Job 任务 SSE 入口错误响应")
public class JobTaskEventErrorVO {

    @Schema(description = "错误标识")
    String error;

    @Schema(description = "业务错误码")
    Integer code;

    @Schema(description = "错误提示")
    String message;
}
