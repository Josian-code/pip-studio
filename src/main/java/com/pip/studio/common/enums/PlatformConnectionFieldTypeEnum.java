package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 有界账号参数控件类型，不允许配置可执行脚本或请求模板。 */
@Getter
@RequiredArgsConstructor
public enum PlatformConnectionFieldTypeEnum {
    TEXT("text", "文本"),
    PASSWORD("password", "秘密"),
    SELECT("select", "选项");

    @JsonValue private final String value;
    private final String desc;
}
