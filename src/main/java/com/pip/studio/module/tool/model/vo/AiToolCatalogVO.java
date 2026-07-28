package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Map;

/**
 * AI 工具目录响应。
 */
@Value
@Builder
@Schema(name = "AiToolCatalogVO", description = "AI 工具目录响应")
public class AiToolCatalogVO {

    @Schema(description = "工具菜单，字段名沿用 categories 以兼容前端")
    List<AiToolCategoryVO> categories;

    @Schema(description = "工具场景")
    List<AiToolSceneVO> scenes;

    @Schema(description = "左侧菜单分组")
    List<AiToolMenuSectionVO> menuSections;

    @Schema(description = "路由元数据，Key 格式为 source:category")
    Map<String, AiToolRouteMetaVO> routeMeta;

    @Schema(description = "工具卡片列表")
    List<AiToolItemVO> tools;

    @Schema(description = "最近使用工具 ID")
    List<String> recentToolIds;
}
