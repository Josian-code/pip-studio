package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 文章响应。
 */
@Value
@Builder
@Schema(name = "AigcArticleVO", description = "AIGC 文章响应")
public class AigcArticleVO {

    @Schema(description = "文章 ID")
    Long id;

    @Schema(description = "标题")
    String title;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "状态")
    String status;

    @Schema(description = "状态展示名")
    String statusLabel;

    @Schema(description = "更新时间")
    String updatedAt;

    @Schema(description = "Markdown 正文")
    String markdownContent;

    @Schema(description = "HTML 正文")
    String htmlContent;

    @Schema(description = "封面图片路径")
    String coverImagePath;

    @Schema(description = "内容计划")
    AigcContentPlanVO contentPlan;

    @Schema(description = "最近任务 ID")
    Long lastTaskId;

    @Schema(description = "内容来源类型")
    String sourceType;

    @Schema(description = "内容来源类型展示名")
    String sourceTypeLabel;

    @Schema(description = "主题名称")
    String themeName;

    @Schema(description = "文章来源参数")
    AigcArticleSourcePayloadVO sourcePayload;

    @Schema(description = "质量检测结果")
    AigcQualityVO quality;
}
