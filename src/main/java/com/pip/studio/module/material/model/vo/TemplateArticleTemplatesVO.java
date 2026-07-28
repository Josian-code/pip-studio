package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 文章模板分组响应。
 */
@Value
@Builder
@Schema(name = "TemplateArticleTemplatesVO", description = "文章模板分组响应")
public class TemplateArticleTemplatesVO {

    @Schema(description = "是否可用")
    Boolean available;

    @Schema(description = "模板分类")
    List<TemplateCategoryVO> categories;

    @Schema(description = "模板项")
    List<TemplateItemVO> items;
}
