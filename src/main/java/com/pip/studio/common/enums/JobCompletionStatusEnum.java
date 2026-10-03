package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 持有执行租约的任务可提交的终态。 */
@Getter
@RequiredArgsConstructor
public enum JobCompletionStatusEnum {
    COMPLETED("completed", "已完成"),
    FAILED("failed", "执行失败"),
    CANCELED("canceled", "已取消");

    @JsonValue private final String value;
    private final String desc;
}
