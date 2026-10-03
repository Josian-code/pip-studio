package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 用量证据完整度，不代表结算许可、请求成功或供应商已扣费。 */
@Getter
@RequiredArgsConstructor
public enum ModelUsageEvidenceStatusEnum {
    REPORTED("reported", "已观察到输入和输出计数"),
    PARTIAL("partial", "仅观察到部分计数"),
    MISSING("missing", "未收到用量"),
    UNAVAILABLE("unavailable", "当前协议链路未提供可追溯用量"),
    INVALID("invalid", "用量或响应证据格式异常"),
    CONFLICTING("conflicting", "同次调用的响应证据不一致");

    /** 稳定序列化值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
