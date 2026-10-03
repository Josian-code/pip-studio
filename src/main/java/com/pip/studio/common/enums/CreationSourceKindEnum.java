package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 输入引用种类，不等同于灵感媒体类型或输出形式。 */
@Getter
@RequiredArgsConstructor
public enum CreationSourceKindEnum {
    INSPIRATION("inspiration", "灵感内容引用"),
    LINK("link", "原文链接"),
    MATERIAL("material", "空间素材引用"),
    TEXT("text", "用户提供文字"),
    LEGACY_CONTENT("legacyContent", "经审阅的历史作品正文");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;

    /** JSON 引用类型仅接受稳定字符串，不接受枚举数字序号。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreationSourceKindEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var value : values()) {
                if (value.value.equals(node.textValue())) {
                    return value;
                }
            }
        }
        throw new IllegalArgumentException("来源类型必须使用约定的字符串值");
    }
}
