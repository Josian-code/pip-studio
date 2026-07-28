package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板统计响应。
 */
@Value
@Builder
@Schema(name = "TemplateStatsVO", description = "模板统计响应")
public class TemplateStatsVO {

    @Schema(description = "文章模板数量")
    Integer articleTemplateCount;

    @Schema(description = "文章模板分类数量")
    Integer articleTemplateCategoryCount;

    @Schema(description = "内置主题数量")
    Integer builtInThemeCount;

    @Schema(description = "学习样式数量")
    Integer learnedStyleCount;

    @Schema(description = "模板资产包数量")
    Integer templateAssetPackCount;

    @Schema(description = "模板资产组件数量")
    Integer templateAssetComponentCount;
}
