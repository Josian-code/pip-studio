package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 统一创作预算状态，不与旧 commandEstimate 状态混用。 */
@Getter
@RequiredArgsConstructor
public enum QuotaBudgetStatusEnum {
    RESERVED("reserved", "预算已预占"),
    CLOSED("closed", "预算已关闭"),
    RECONCILIATION_REQUIRED("reconciliationRequired", "需要核对超出步骤上限的用量");

    /** 持久化和接口协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
