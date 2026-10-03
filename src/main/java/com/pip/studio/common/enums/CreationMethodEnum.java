package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 方式只决定主要输入组织，不限制补充资料或输出形式。 */
@Getter
@RequiredArgsConstructor
public enum CreationMethodEnum {
    INSPIRATION("inspiration", "灵感创作"),
    REPLICA("replica", "爆款复刻"),
    MATERIAL("material", "内容创作"),
    INDEPENDENT("independent", "独立创作");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;

    /** JSON 只接受四方式的稳定字符串值，不从数字序号推断。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreationMethodEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var value : values()) {
                if (value.value.equals(node.textValue())) {
                    return value;
                }
            }
        }
        throw new IllegalArgumentException("创作方式必须使用约定的字符串值");
    }
}
