package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板项响应。
 */
@Value
@Builder
@Schema(name = "TemplateItemVO", description = "模板项响应")
public class TemplateItemVO {

    @Schema(description = "模板 ID")
    String id;

    @Schema(description = "模板名称")
    String name;

    @Schema(description = "展示名称")
    String label;

    @Schema(description = "模板描述")
    String description;

    @Schema(description = "分类")
    String category;

    @Schema(description = "说明")
    String notes;

    @Schema(description = "引擎")
    String engine;

    @Schema(description = "来源值")
    String sourceValue;

    @Schema(description = "主题 key")
    String themeKey;

    @Schema(description = "预览类型")
    String previewKind;

    @Schema(description = "预览 key")
    String previewKey;
}
