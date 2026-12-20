package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 助手历史轮次。
 */
@Value
@Builder(toBuilder = true)
@Schema(name = "AssistantHistoryItemVO", description = "助手历史轮次")
public class AssistantHistoryItemVO {

    @Schema(description = "轮次 ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
    Long id;

    @Schema(description = "原会话 ID，供首轮断线恢复")
    String sessionId;

    @Schema(description = "按请求恢复或停止时返回当前会话版本与偏好")
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    AssistantSessionVO session;

    @Schema(description = "会话内轮次序号")
    Long turnSeq;
    @Schema(description = "客户端原请求键")
    String requestId;
    @Schema(description = "本轮由平台直接查询的快捷操作")
    String shortcut;
    @Schema(description = "本轮执行目标")
    com.pip.studio.module.agent.model.dto.AssistantTarget target;
    @Schema(description = "本轮设备名称")
    String deviceName;
    @Schema(description = "平台本轮实际选择的文本模型及来源")
    String modelLabel;
    @Schema(description = "已核实的平台额度使用情况")
    String usage;
    @Schema(description = "关联任务 ID")
    String jobId;
    @Schema(description = "本轮已引用资料名称")
    List<String> references;

    @Schema(description = "用户 ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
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
