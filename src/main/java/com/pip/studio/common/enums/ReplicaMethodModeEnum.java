package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 复刻方法采用来源；跳过表示未做 AI 分析，不得展示为已分析。 */
@Getter
@RequiredArgsConstructor
public enum ReplicaMethodModeEnum {
    USER("user", "用户自拟方法"),
    SKIP("skip", "跳过方法分析"),
    AI("ai", "已审阅的 AI 分析方法");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文含义。 */
    private final String desc;

    /** 严格接受明确的状态值，不从数字推断。 */
    @JsonCreator
    public static ReplicaMethodModeEnum fromJson(String value) {
        for (var mode : values()) {
            if (mode.value.equals(value)) return mode;
        }
        throw new IllegalArgumentException("无效的复刻方法状态");
    }
}
