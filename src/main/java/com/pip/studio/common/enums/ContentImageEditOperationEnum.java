package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 单图候选的精确采用位置，不决定模型或发布平台。 */
@Getter
@RequiredArgsConstructor
public enum ContentImageEditOperationEnum {
    APPEND_GALLERY("appendGallery"),
    REPLACE_GALLERY("replaceGallery"),
    SET_COVER("setCover"),
    INSERT_INLINE("insertInline"),
    REPLACE_INLINE("replaceInline"),
    CROP("crop");

    @JsonValue
    private final String value;

    /** HTTP及冻结载荷只接受明确字符串，不使用枚举序号或隐式转换。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ContentImageEditOperationEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var operation : values()) {
                if (operation.value.equals(node.textValue())) return operation;
            }
        }
        throw new IllegalArgumentException("图片位置必须使用约定的操作类型");
    }
}
