package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 助手历史轮次。
 */
@Value
@Builder
@Schema(name = "AssistantHistoryItemVO", description = "助手历史轮次")
public class AssistantHistoryItemVO {

    @Schema(description = "轮次 ID")
    Long id;

    @Schema(description = "用户 ID")
    Long userId;

    @Schema(description = "用户消息")
    String userMessage;

    @Schema(description = "助手回复")
    String assistantText;

    @Schema(description = "状态")
    String status;

    @Schema(description = "创建时间")
    String createdAt;

    @Schema(description = "更新时间")
    String updatedAt;

    @Schema(description = "助手卡片")
    List<AssistantCardVO> cards;
}
