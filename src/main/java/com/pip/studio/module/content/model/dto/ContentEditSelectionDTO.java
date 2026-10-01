package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 一次图文编辑选区请求，所有基线均来自用户当时看到的精确工作稿。 */
public record ContentEditSelectionDTO(
        Long contentItemId,
        Long contentBodyId,
        Long expectedItemVersion,
        Long expectedBodyVersion,
        String expectedBodyHash,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Integer> path,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer startOffset,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer endOffset,
        String selectedText,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer selectionVersion,
        @JsonInclude(JsonInclude.Include.NON_NULL) ContentEditTextRangeDTO range) {

    /** 原单节点调用与请求摘要保持字段和整数编码不变。 */
    public ContentEditSelectionDTO(Long contentItemId, Long contentBodyId, Long expectedItemVersion,
            Long expectedBodyVersion, String expectedBodyHash, List<Integer> path, int startOffset,
            int endOffset, String selectedText) {
        this(contentItemId, contentBodyId, expectedItemVersion, expectedBodyVersion, expectedBodyHash,
                path, startOffset, endOffset, selectedText, null, null);
    }

    public ContentEditSelectionDTO {
        path = path == null ? null : Collections.unmodifiableList(new ArrayList<>(path));
        if (Integer.valueOf(1).equals(selectionVersion)) selectionVersion = null;
    }
}
