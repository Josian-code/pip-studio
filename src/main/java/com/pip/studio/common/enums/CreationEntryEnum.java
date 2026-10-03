package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 用户界面入口标记，不作为鉴权来源或已采用灵感的证据。 */
@Getter
@RequiredArgsConstructor
public enum CreationEntryEnum {
    CREATION("creation", "创作入口"),
    INSPIRATION("inspiration", "灵感入口");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;

    /** JSON 入口标记只接受稳定字符串，不作为执行请求身份。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreationEntryEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var value : values()) {
                if (value.value.equals(node.textValue())) {
                    return value;
                }
            }
        }
        throw new IllegalArgumentException("创作入口必须使用约定的字符串值");
    }
}
