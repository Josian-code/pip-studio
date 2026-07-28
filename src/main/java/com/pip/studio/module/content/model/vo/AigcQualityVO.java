package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AIGC 质量响应。
 */
@Value
@Builder
@Schema(name = "AigcQualityVO", description = "AIGC 质量响应")
public class AigcQualityVO {

    @Schema(description = "综合分")
    Double compositeScore;

    @Schema(description = "检测来源")
    String detectionSource;

    @Schema(description = "质量标签")
    String label;

    @Schema(description = "分数来源")
    String scoreSource;

    @Schema(description = "质量分布")
    AigcQualityDistributionVO distribution;

    @Schema(description = "人味摘要")
    AigcQualityHumanizerVO humanizer;

    @Schema(description = "大模型检测摘要")
    AigcLlmDetectionVO llmDetection;

    @Schema(description = "改写指导报告")
    AigcRewriteReportVO rewriteReport;

    @Schema(description = "段落检测块")
    List<AigcQualityBlockVO> paragraphs;

    @Schema(description = "章节检测块")
    List<AigcQualityBlockVO> sections;
}
