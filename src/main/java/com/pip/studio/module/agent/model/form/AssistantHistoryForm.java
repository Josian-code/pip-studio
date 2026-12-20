package com.pip.studio.module.agent.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 助手历史查询参数。
 */
@Data
@Schema(name = "AssistantHistoryForm", description = "助手历史查询参数")
public class AssistantHistoryForm {

    @Schema(description = "工作空间")
    private Long workspaceId;
    @Schema(description = "会话标识")
    private Long sessionId;
    @Schema(description = "向前翻页的轮次序号，不含该条")
    private Long beforeSeq;

    @Schema(description = "返回数量")
    private Integer limit;
}
