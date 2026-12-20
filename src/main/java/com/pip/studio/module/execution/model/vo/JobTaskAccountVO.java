package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务关联账号响应。
 */
@Value
@Builder
@Schema(name = "JobTaskAccountVO", description = "Job 任务关联账号响应")
public class JobTaskAccountVO {

    @Schema(description = "账号 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long id;

    @Schema(description = "账号名称")
    String name;
}
