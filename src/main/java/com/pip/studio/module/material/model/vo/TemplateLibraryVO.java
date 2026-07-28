package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 模板库响应。
 */
@Value
@Builder
@Schema(name = "TemplateLibraryVO", description = "模板库响应")
public class TemplateLibraryVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "会话摘要")
    TemplateSessionVO session;

    @Schema(description = "当前账号摘要")
    TemplateAccountVO account;

    @Schema(description = "模板统计")
    TemplateStatsVO stats;

    @Schema(description = "内置主题")
    List<TemplateItemVO> builtInThemes;

    @Schema(description = "学习样式")
    List<TemplateItemVO> learnedStyles;

    @Schema(description = "文章模板")
    TemplateArticleTemplatesVO articleTemplates;

    @Schema(description = "资产注册表摘要")
    TemplateAssetRegistryVO assetRegistry;
}
