package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 模型回执能否按已冻结价格核算，不表示作品生成成功或已实际扣费。 */
@Getter
@RequiredArgsConstructor
public enum ModelMeteringReasonEnum {
    CALCULABLE("calculable", "可按冻结策略核算"),
    PRICE_UNAVAILABLE("priceUnavailable", "未登记适用价格"),
    UNSUPPORTED_EVIDENCE("unsupportedEvidence", "不支持此证据格式"),
    INTERRUPTED("interrupted", "调用中断，需核对"),
    INCOMPLETE_RESPONSE("incompleteResponse", "缺少完整响应证据"),
    MISSING_USAGE("missingUsage", "用量缺失或不完整"),
    MODEL_MISMATCH("modelMismatch", "响应型号不在冻结价格范围"),
    MISSING_COUNTERS("missingCounters", "缺少价格所需计数"),
    INVALID_COUNTERS("invalidCounters", "用量关系异常"),
    UNSUPPORTED_MEDIA("unsupportedMedia", "包含本价格未覆盖的媒体用量"),
    AMOUNT_OUT_OF_RANGE("amountOutOfRange", "结果超出账本数值范围");

    /** 稳定序列化值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
