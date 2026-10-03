package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 客户端观察到的调用终态；返回不代表平台受理、作品有效或收费确定。 */
@Getter
@RequiredArgsConstructor
public enum ModelCallObservationStatusEnum {
    NOT_STARTED("notStarted", "尚未进入模型订阅"),
    RETURNED("returned", "模型订阅正常返回"),
    INTERRUPTED("interrupted", "模型订阅异常或消费中断");

    /** 稳定序列化值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
