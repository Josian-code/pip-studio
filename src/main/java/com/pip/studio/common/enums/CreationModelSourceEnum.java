package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 新创作只允许明确的模型来源，不在失败后静默改变费用或数据去向。 */
@Getter
@RequiredArgsConstructor
public enum CreationModelSourceEnum {
    MANAGED("managed", "系统托管模型"),
    WORKSPACE("workspace", "当前空间自带模型");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;

    /** 明确来源，不把错误值转换为托管或自带默认。 */
    @JsonCreator
    public static CreationModelSourceEnum fromValue(String raw) {
        for (var source : values()) {
            if (source.value.equals(raw)) {
                return source;
            }
        }
        throw new IllegalArgumentException("模型来源必须使用约定的字符串值");
    }
}
