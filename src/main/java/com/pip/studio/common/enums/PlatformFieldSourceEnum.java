package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发布字段的声明式取值来源，不解释表达式。 */
@Getter
@RequiredArgsConstructor
public enum PlatformFieldSourceEnum {
    CONTENT("content", "作品"),
    ACCOUNT("account", "账号"),
    MATERIAL("material", "素材"),
    USER("user", "用户填写");

    /** 接口协议值。 */
    @JsonValue private final String value;
    /** 中文来源说明。 */
    private final String desc;
}
