package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 诊断流水线信息。
 */
@Value
@Builder
@Schema(name = "AigcDiagnosisPipelineVO", description = "AIGC 诊断流水线信息")
public class AigcDiagnosisPipelineVO {

    @Schema(description = "流水线模式")
    String mode;
}
