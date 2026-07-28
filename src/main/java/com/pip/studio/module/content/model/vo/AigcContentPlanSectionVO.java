package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 内容计划章节。
 */
@Value
@Builder
@Schema(name = "AigcContentPlanSectionVO", description = "AIGC 内容计划章节")
public class AigcContentPlanSectionVO {

    @Schema(description = "规划章节 ID")
    String planSectionId;

    @Schema(description = "规划章节序号")
    Integer planSectionIndex;

    @Schema(description = "标题")
    String heading;

    @Schema(description = "目标")
    String goal;

    @Schema(description = "证据锚点")
    String evidenceAnchor;

    @Schema(description = "建议元素")
    String suggestedElement;

    @Schema(description = "槽位原因")
    String slotReason;
}
