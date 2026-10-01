package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** 有明确类型的报价步骤；不是已确认预算或执行结果。 */
public record ContentProductionStepsDTO(
        @Schema(description = "原文本步骤") List<CreativeFrozenInputDTO.TextStep> textSteps,
        @Schema(description = "原逐图步骤") List<CreativeFrozenInputDTO.ImageStep> imageSteps,
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "报价上限总和，quotaUnit") BigDecimal maximumQuotaUnits) {
    public ContentProductionStepsDTO {
        textSteps = List.copyOf(textSteps);
        imageSteps = List.copyOf(imageSteps);
    }
}
