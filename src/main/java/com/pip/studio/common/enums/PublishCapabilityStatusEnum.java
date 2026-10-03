package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** ready 仅表示本次只读检查通过，不代替执行时复核。 */
@Getter
@RequiredArgsConstructor
public enum PublishCapabilityStatusEnum {
    READY("ready", "本地检查通过"),
    CONDITIONAL("conditional", "有前置条件待完成"),
    BLOCKED("blocked", "当前不可用");

    /** HTTP 稳定值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
