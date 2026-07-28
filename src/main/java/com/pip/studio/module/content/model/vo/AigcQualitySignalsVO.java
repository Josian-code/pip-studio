package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 质量信号摘要。
 */
@Value
@Builder
@Schema(name = "AigcQualitySignalsVO", description = "AIGC 质量信号摘要")
public class AigcQualitySignalsVO {

    @Schema(description = "信号来源")
    String source;
}
