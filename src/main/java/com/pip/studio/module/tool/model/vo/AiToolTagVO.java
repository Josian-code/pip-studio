package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AI 工具标签响应。
 */
@Value
@Builder
@Schema(name = "AiToolTagVO", description = "AI 工具标签响应")
public class AiToolTagVO {

    @Schema(description = "标签文字")
    String label;

    @Schema(description = "标签色调：default、blue、green、orange、purple、red")
    String tone;
}
