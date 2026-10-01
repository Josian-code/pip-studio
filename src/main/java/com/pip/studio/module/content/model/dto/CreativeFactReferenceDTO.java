package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 生成正文到精确已读文字的定位；引文出现不等于事实解释或现实真实性已核验。 */
public record CreativeFactReferenceDTO(
        @PositiveOrZero @Max(19) @Schema(description = "原冻结来源序号，从零开始") int sourceOrdinal,
        @PositiveOrZero @Max(20000) @Schema(description = "本次解析文本中的 UTF-16 起始偏移，包含") int start,
        @PositiveOrZero @Max(20000) @Schema(description = "本次解析文本中的 UTF-16 结束偏移，不包含") int end,
        @NotBlank @Size(max = 1000) @Schema(description = "实际读到的短引文；必须逐字匹配原冻结证据") String excerpt,
        @NotBlank @Size(max = 1000) @Schema(description = "生成正文中对应的文字；必须实际出现在候选 Markdown") String claim) {
}
