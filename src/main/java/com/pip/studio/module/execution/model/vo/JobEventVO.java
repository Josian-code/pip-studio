package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * Job 事件响应。
 */
@Value
@Builder
@Schema(name = "JobEventVO", description = "Job 事件响应")
public class JobEventVO {

    @Schema(description = "事件 ID")
    Long eventId;

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "事件序号")
    Long eventSeq;

    @Schema(description = "事件类型")
    String type;

    @Schema(description = "执行阶段")
    String stage;

    @Schema(description = "事件状态")
    String status;

    @Schema(description = "事件消息")
    String message;

    @Schema(description = "Payload")
    JsonNode payload;

    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createdAt;

    @Schema(description = "可见性")
    String visibility;

    @Schema(description = "追踪 ID")
    String traceId;
}
