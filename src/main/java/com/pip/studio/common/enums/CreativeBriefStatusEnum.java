package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 草稿头状态；输入填写完整不代表已冻结、已生成或可发送。 */
@Getter
@RequiredArgsConstructor
public enum CreativeBriefStatusEnum {
    INCOMPLETE("incomplete", "待完成创作准备"),
    READY("ready", "已完成生成前准备"),
    ARCHIVED("archived", "已归档");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;
}
