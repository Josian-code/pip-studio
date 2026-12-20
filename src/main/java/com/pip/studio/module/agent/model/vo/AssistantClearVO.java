package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 助手历史清空响应。
 */
@Value
@Builder
@Schema(name = "AssistantClearVO", description = "助手历史清空响应")
public class AssistantClearVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "删除数量")
    Integer deleted;

    @Schema(description = "Command ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "Trace ID")
    String traceId;
}
