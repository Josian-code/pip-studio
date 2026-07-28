package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 质量分布。
 */
@Value
@Builder
@Schema(name = "AigcQualityDistributionVO", description = "AIGC 质量分布")
public class AigcQualityDistributionVO {

    @Schema(description = "真人感占比")
    Double human;

    @Schema(description = "疑似 AI 占比")
    Double suspect;

    @Schema(description = "AI 味占比")
    Double ai;
}
