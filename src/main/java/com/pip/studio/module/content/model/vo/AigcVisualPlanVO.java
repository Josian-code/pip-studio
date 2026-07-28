package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AIGC 视觉规划。
 */
@Value
@Builder
@Schema(name = "AigcVisualPlanVO", description = "AIGC 视觉规划")
public class AigcVisualPlanVO {

    @Schema(description = "是否启用")
    Boolean enabled;

    @Schema(description = "数量")
    Integer count;

    @Schema(description = "决策原因")
    String decisionReason;

    @Schema(description = "跳过原因")
    String skipReason;

    @Schema(description = "图片项")
    List<AigcVisualPlanImageVO> images;
}
