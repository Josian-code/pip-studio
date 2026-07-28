package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 助手卡片操作。
 */
@Value
@Builder
@Schema(name = "AssistantActionVO", description = "助手卡片操作")
public class AssistantActionVO {

    @Schema(description = "操作文案")
    String label;

    @Schema(description = "是否主操作")
    Boolean primary;

    @Schema(description = "动作类型")
    String actionKey;

    @Schema(description = "外部 URL")
    String url;

    @Schema(description = "文章 ID")
    Long articleId;

    @Schema(description = "标题")
    String title;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "继续发送给助手的命令")
    String command;
}
