package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 内容计划组件项。
 */
@Value
@Builder
@Schema(name = "AigcComponentPlanItemVO", description = "AIGC 内容计划组件项")
public class AigcComponentPlanItemVO {

    @Schema(description = "组件 ID")
    String componentId;

    @Schema(description = "组件类型")
    String componentType;

    @Schema(description = "标题")
    String title;

    @Schema(description = "内容目标")
    String contentGoal;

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

    @Schema(description = "匹配模板组件类型")
    String templateComponentType;

    @Schema(description = "匹配模板组件名称")
    String templateComponentName;

    @Schema(description = "组件匹配原因")
    String componentMatchReason;
}
