package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 中立作品图片角色，不代表平台字段或平台媒体类型。 */
@Getter
@RequiredArgsConstructor
public enum ContentMediaRoleEnum {
    INLINE("inline", "正文插图"),
    COVER("cover", "作品封面"),
    GALLERY("gallery", "图片作品原图");

    /** JSON 与持久化稳定值。 */
    @JsonValue private final String value;
    /** 中文角色名称。 */
    private final String desc;

    /** 只接受明确字符串值，拒绝数字序号和其他隐式转换。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ContentMediaRoleEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var role : values()) {
                if (role.value.equals(node.textValue())) return role;
            }
        }
        throw new IllegalArgumentException("媒体角色必须使用约定的字符串值");
    }
}
