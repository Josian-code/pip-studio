package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 从已实际读取的来源文字中抽取的可定位事实候选；不是事实核验或版权证明。 */
public record CreativeSourceFactDTO(
        @Schema(description = "来源序号") int sourceOrdinal,
        @Schema(description = "事实类别：number/date/amount/ratio") String factType,
        @Schema(description = "由事实附近文字归一化得到的比较键") String factKey,
        @Schema(description = "原文中的事实值") String value,
        @Schema(description = "用于比较的归一化值") String normalizedValue,
        @Schema(description = "解析文本起始偏移，包含") int start,
        @Schema(description = "解析文本结束偏移，不包含") int end,
        @Schema(description = "包含事实的实际证据片段") String evidenceText) {
}
