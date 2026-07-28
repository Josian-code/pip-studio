package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AIGC 内容计划。
 */
@Value
@Builder
@Schema(name = "AigcContentPlanVO", description = "AIGC 内容计划")
public class AigcContentPlanVO {

    @Schema(description = "核心论点")
    String coreThesis;

    @Schema(description = "读者收益")
    String readerPayoff;

    @Schema(description = "规避表达")
    String avoidPattern;

    @Schema(description = "内容张力")
    String contentTension;

    @Schema(description = "组件原则")
    String componentPrinciple;

    @Schema(description = "开头角度")
    String leadAngle;

    @Schema(description = "总结要点")
    List<String> summaryPoints;

    @Schema(description = "章节计划")
    List<AigcContentPlanSectionVO> sections;

    @Schema(description = "视觉规划")
    AigcVisualPlanVO visualPlan;

    @Schema(description = "组件规划")
    AigcComponentPlanVO componentPlan;
}
