package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AI 工具场景响应。
 */
@Value
@Builder
@Schema(name = "AiToolSceneVO", description = "AI 工具场景响应")
public class AiToolSceneVO {

    @Schema(description = "工具来源：external 或 internal")
    String source;

    @Schema(description = "主挂载菜单 Key，用于兼容旧前端字段")
    String category;

    @Schema(description = "挂载菜单 Key 列表")
    List<String> menuKeys;

    @Schema(description = "场景 Key")
    String key;

    @Schema(description = "场景名称")
    String label;

    @Schema(description = "隐藏媒体类型：text、image、video、audio")
    List<String> mediaTypes;
}
