package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 文章来源参数。
 */
@Value
@Builder
@Schema(name = "AigcArticleSourcePayloadVO", description = "AIGC 文章来源参数")
public class AigcArticleSourcePayloadVO {

    @Schema(description = "内容格式")
    String contentFormat;

    @Schema(description = "内容计划")
    AigcContentPlanVO contentPlan;

    @Schema(description = "是否启用关注尾部")
    Boolean followEnabled;

    @Schema(description = "关注尾部文本")
    String followText;

    @Schema(description = "风险提示模式")
    String riskMode;

    @Schema(description = "风险提示文本")
    String riskText;

    @Schema(description = "是否生成后检测 AI 味")
    Boolean runQualityCheck;

    @Schema(description = "模板 key")
    String templateKey;

    @Schema(description = "模板类型")
    String templateKind;

    @Schema(description = "模板展示名")
    String templateLabel;

    @Schema(description = "模板名称")
    String templateName;

    @Schema(description = "模板范围")
    String templateScope;

    @Schema(description = "主题名称")
    String themeName;

    @Schema(description = "字数范围")
    String wordCountRange;
}
