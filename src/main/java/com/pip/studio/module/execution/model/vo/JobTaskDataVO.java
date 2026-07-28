package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务完整数据响应。
 */
@Value
@Builder
@Schema(name = "JobTaskDataVO", description = "Job 任务完整数据响应")
public class JobTaskDataVO {

    @Schema(description = "输入 JSON")
    String inputJson;

    @Schema(description = "输出 JSON")
    String outputJson;
}
