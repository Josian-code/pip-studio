package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 用户指定的资料用途，不代表事实已经核验或具有版权授权。 */
@Getter
@RequiredArgsConstructor
public enum CreativeSourceRoleEnum {
    REQUIRED_FACT("requiredFact", "必须依据的事实"),
    REFERENCE_CASE("referenceCase", "参考案例"),
    BRAND_ATTACHMENT("brandAttachment", "品牌附件"),
    VISUAL_REFERENCE("visualReference", "仅作视觉参考");

    /** 持久化与 HTTP 使用的稳定字符串。 */
    @JsonValue private final String value;
    /** 用户可见用途名称。 */
    private final String desc;

    /** 不接受枚举序号、任意字符串或对象代替资料用途。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreativeSourceRoleEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var role : values()) {
                if (role.value.equals(node.textValue())) return role;
            }
        }
        throw new IllegalArgumentException("资料角色必须使用约定的字符串值");
    }
}
