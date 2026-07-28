package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AIGC 内容计划组件规划。
 */
@Value
@Builder
@Schema(name = "AigcComponentPlanVO", description = "AIGC 内容计划组件规划")
public class AigcComponentPlanVO {

    @Schema(description = "是否启用")
    Boolean enabled;

    @Schema(description = "数量")
    Integer count;

    @Schema(description = "决策原因")
    String decisionReason;

    @Schema(description = "跳过原因")
    String skipReason;

    @Schema(description = "组件项")
    List<AigcComponentPlanItemVO> items;
}
