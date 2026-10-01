package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 多份来源对同一事实键给出不同值时形成的待用户决策冲突。 */
public record CreativeSourceConflictDTO(
        @Schema(description = "稳定冲突键") String conflictKey,
        @Schema(description = "事实类别") String factType,
        @Schema(description = "事实比较键") String factKey,
        @Schema(description = "不同来源的候选值") List<Alternative> alternatives) {
    public CreativeSourceConflictDTO {
        alternatives = alternatives == null ? List.of() : List.copyOf(alternatives);
    }

    public record Alternative(
            @Schema(description = "来源序号") int sourceOrdinal,
            @Schema(description = "原文事实值") String value,
            @Schema(description = "解析文本起始偏移") int start,
            @Schema(description = "解析文本结束偏移") int end,
            @Schema(description = "实际证据片段") String evidenceText) {
    }
}
