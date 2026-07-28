package com.pip.studio.module.agent.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 助手历史查询参数。
 */
@Data
@Schema(name = "AssistantHistoryForm", description = "助手历史查询参数")
public class AssistantHistoryForm {

    @Schema(description = "返回数量")
    private Integer limit;
}
