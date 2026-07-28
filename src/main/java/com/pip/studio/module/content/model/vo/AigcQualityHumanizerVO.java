package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AIGC 人味摘要。
 */
@Value
@Builder
@Schema(name = "AigcQualityHumanizerVO", description = "AIGC 人味摘要")
public class AigcQualityHumanizerVO {

    @Schema(description = "质量分数")
    Double score;

    @Schema(description = "风险标签")
    List<String> labels;

    @Schema(description = "示例")
    List<String> examples;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "信号摘要")
    AigcQualitySignalsVO signals;
}
