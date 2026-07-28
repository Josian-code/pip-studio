package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 质量检测块。
 */
@Value
@Builder
@Schema(name = "AigcQualityBlockVO", description = "AIGC 质量检测块")
public class AigcQualityBlockVO {

    @Schema(description = "块序号")
    Integer index;

    @Schema(description = "标题")
    String heading;

    @Schema(description = "风险等级")
    String level;

    @Schema(description = "展示标签")
    String label;

    @Schema(description = "原因")
    String reason;

    @Schema(description = "分数")
    Double score;

    @Schema(description = "来源")
    String source;

    @Schema(description = "文本摘录")
    String excerpt;
}
