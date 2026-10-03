package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 步骤用量状态；已经 dispatch 的步骤不能因超时或租约丢失直接释放。 */
@Getter
@RequiredArgsConstructor
public enum QuotaStepStatusEnum {
    PREPARED("prepared", "步骤额度已分配"),
    DISPATCHED("dispatched", "已允许一次外部调用"),
    UNKNOWN("unknown", "外部调用结果未知"),
    SETTLED("settled", "实际用量已结算"),
    RELEASED("released", "未调用步骤已释放"),
    RECONCILIATION_REQUIRED("reconciliationRequired", "用量超过步骤上限，待核对");

    /** 持久化和接口协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
