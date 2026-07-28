package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 助手表格列。
 */
@Value
@Builder
@Schema(name = "AssistantColumnVO", description = "助手表格列")
public class AssistantColumnVO {

    @Schema(description = "列 key")
    String key;

    @Schema(description = "列展示名称")
    String label;
}
