package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AI 工具菜单分组响应。
 */
@Value
@Builder
@Schema(name = "AiToolMenuSectionVO", description = "AI 工具菜单分组响应")
public class AiToolMenuSectionVO {

    @Schema(description = "菜单分组 Key")
    String key;

    @Schema(description = "菜单分组名称")
    String label;

    @Schema(description = "菜单项")
    List<AiToolMenuItemVO> items;
}
