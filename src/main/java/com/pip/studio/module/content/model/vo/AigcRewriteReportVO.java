package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 改写指导报告。
 */
@Value
@Builder
@Schema(name = "AigcRewriteReportVO", description = "AIGC 改写指导报告")
public class AigcRewriteReportVO {

    @Schema(description = "检测模式")
    String detectionMode;

    @Schema(description = "诊断流水线")
    AigcDiagnosisPipelineVO diagnosisPipeline;
}
