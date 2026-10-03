package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 创作上下文，与创作方式和成品形式独立。 */
@Getter
@RequiredArgsConstructor
public enum CreationModeEnum {
    SOCIAL("social", "社交媒体创作"),
    GENERAL("general", "通用创作");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;

    /** JSON 只接受 social/general，不把数字或未知值解释成默认模式。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreationModeEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var value : values()) {
                if (value.value.equals(node.textValue())) {
                    return value;
                }
            }
        }
        throw new IllegalArgumentException("创作模式必须使用约定的字符串值");
    }
}
