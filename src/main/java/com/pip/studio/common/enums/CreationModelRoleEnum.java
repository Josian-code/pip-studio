package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 创作所需模型角色，与成品形式、灵感来源分别建模。 */
@Getter
@RequiredArgsConstructor
public enum CreationModelRoleEnum {
    STRATEGY("strategy", "创作规划文本模型", false),
    EXECUTOR("executor", "正文生成文本模型", false),
    IMAGE("image", "图片生成模型", true);

    /** 持久化和接口标识。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
    /** 是否需要真实图片协议，文本模型不能代替。 */
    private final boolean image;

    /** 只接受稳定角色字符串，不接受枚举序号或自动猜测。 */
    @JsonCreator
    public static CreationModelRoleEnum fromValue(String raw) {
        for (var role : values()) {
            if (role.value.equals(raw)) {
                return role;
            }
        }
        throw new IllegalArgumentException("模型角色必须使用约定的字符串值");
    }
}
