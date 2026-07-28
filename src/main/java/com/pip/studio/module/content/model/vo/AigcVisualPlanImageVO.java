package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 视觉规划图片项。
 */
@Value
@Builder
@Schema(name = "AigcVisualPlanImageVO", description = "AIGC 视觉规划图片项")
public class AigcVisualPlanImageVO {

    @Schema(description = "图片 ID")
    String imageId;

    @Schema(description = "图片提示词")
    String prompt;

    @Schema(description = "展示宽度百分比")
    Integer widthPercent;

    @Schema(description = "规划章节 ID")
    String planSectionId;

    @Schema(description = "章节标题")
    String sectionHeading;

    @Schema(description = "章节锚点")
    String sectionAnchor;

    @Schema(description = "章节序号")
    Integer sectionIndex;

    @Schema(description = "段落序号")
    Integer paragraphIndex;
}
