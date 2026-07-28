package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AI 工具菜单项响应。
 */
@Value
@Builder
@Schema(name = "AiToolMenuItemVO", description = "AI 工具菜单项响应")
public class AiToolMenuItemVO {

    @Schema(description = "菜单项 Key")
    String key;

    @Schema(description = "菜单项名称")
    String label;

    @Schema(description = "图标 Key，由前端映射为 lucide 图标")
    String iconKey;

    @Schema(description = "跳转路径")
    String path;

    @Schema(description = "工具来源：external 或 internal")
    String source;

    @Schema(description = "工具分类 Key")
    String category;

    @Schema(description = "视图类型：tools 或 favorites")
    String view;
}
