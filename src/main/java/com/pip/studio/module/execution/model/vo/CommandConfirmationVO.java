package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * Command 确认响应。
 */
@Value
@Builder
@Schema(name = "CommandConfirmationVO", description = "Command 确认响应")
public class CommandConfirmationVO {

    @Schema(description = "确认记录 ID")
    Long confirmationId;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "确认类型")
    String confirmationType;

    @Schema(description = "确认状态")
    String status;

    @Schema(description = "提示 JSON")
    String promptJson;

    @Schema(description = "决策 JSON")
    String decisionJson;

    @Schema(description = "确认用户 ID")
    Long confirmUserId;

    @Schema(description = "确认时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime confirmTime;
}
