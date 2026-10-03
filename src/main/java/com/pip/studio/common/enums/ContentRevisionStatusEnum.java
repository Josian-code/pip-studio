package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 中立正文生命周期，与旧 active/draft 和平台发布状态独立。 */
@Getter
@RequiredArgsConstructor
public enum ContentRevisionStatusEnum {
    WORKING("working", "工作副本"),
    FROZEN("frozen", "不可变正文"),
    CANDIDATE("candidate", "待采用生成候选"),
    SUPERSEDED("superseded", "已替换的工作副本");

    /** 稳定持久化与 HTTP 值。 */
    @JsonValue private final String value;
    /** 用户可读名称。 */
    private final String desc;
}
