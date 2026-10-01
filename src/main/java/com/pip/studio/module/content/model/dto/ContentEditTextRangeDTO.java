package com.pip.studio.module.content.model.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 同一段落内的连续文本范围；偏移量使用 Java 与浏览器一致的 UTF-16 单元。 */
public record ContentEditTextRangeDTO(
        @NotEmpty @Size(max = 32) List<@NotNull @PositiveOrZero Integer> blockPath,
        @NotNull @PositiveOrZero Integer startChildIndex,
        @NotNull @PositiveOrZero Integer startOffset,
        @NotNull @PositiveOrZero Integer endChildIndex,
        @NotNull @PositiveOrZero Integer endOffset) {
    public ContentEditTextRangeDTO {
        blockPath = blockPath == null ? null : Collections.unmodifiableList(new ArrayList<>(blockPath));
    }
}
