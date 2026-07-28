package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板分类响应。
 */
@Value
@Builder
@Schema(name = "TemplateCategoryVO", description = "模板分类响应")
public class TemplateCategoryVO {

    @Schema(description = "分类名称")
    String name;

    @Schema(description = "模板数量")
    Integer count;
}
