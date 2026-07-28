package com.pip.studio.module.agent.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 助手流式请求中的历史消息。
 */
@Data
@Schema(name = "AssistantHistoryEntryForm", description = "助手流式请求中的历史消息")
public class AssistantHistoryEntryForm {

    @Schema(description = "消息角色")
    private String role;

    @Schema(description = "消息内容")
    private String content;
}
