package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 批次聚合状态，不代表平台公开结果。 */
@Getter
@RequiredArgsConstructor
public enum PublishPlanStatusEnum {
    PREPARING("preparing", "准备中"),
    AWAITING_CONFIRMATION("awaitingConfirmation", "待确认"),
    RUNNING("running", "执行中"),
    PARTIAL("partial", "部分完成"),
    COMPLETED("completed", "交付完成"),
    NEEDS_ATTENTION("needsAttention", "需要处理");

    /** 稳定持久化及协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;
}
