package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AI 工具菜单响应。
 */
@Value
@Builder
@Schema(name = "AiToolCategoryVO", description = "AI 工具菜单响应")
public class AiToolCategoryVO {

    @Schema(description = "菜单 Key")
    String key;

    @Schema(description = "菜单名称")
    String label;

    @Schema(description = "菜单说明")
    String description;

    @Schema(description = "图标 Key，由前端映射为 lucide 图标")
    String iconKey;

    @Schema(description = "工具来源：external 或 internal")
    String source;
}
