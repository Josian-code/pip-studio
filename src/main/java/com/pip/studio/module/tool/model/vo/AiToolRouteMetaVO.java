package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AI 工具路由元数据响应。
 */
@Value
@Builder
@Schema(name = "AiToolRouteMetaVO", description = "AI 工具路由元数据响应")
public class AiToolRouteMetaVO {

    @Schema(description = "页面标题")
    String title;

    @Schema(description = "页面说明")
    String description;

    @Schema(description = "页面标签")
    List<AiToolTagVO> tagLabels;
}
