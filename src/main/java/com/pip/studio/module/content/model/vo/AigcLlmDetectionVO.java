package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 大模型检测摘要。
 */
@Value
@Builder
@Schema(name = "AigcLlmDetectionVO", description = "AIGC 大模型检测摘要")
public class AigcLlmDetectionVO {

    @Schema(description = "诊断来源")
    String diagnosisSource;

    @Schema(description = "检测模式")
    String mode;
}
