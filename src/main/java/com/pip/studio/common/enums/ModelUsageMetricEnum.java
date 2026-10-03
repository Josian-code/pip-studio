package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 文本用量维度；子项通常属于总项，禁止直接相加计费。 */
@Getter
@RequiredArgsConstructor
public enum ModelUsageMetricEnum {
    INPUT("input", "输入 token 数"),
    OUTPUT("output", "输出 token 数"),
    TOTAL("total", "供应商报告的总 token 数"),
    CACHED_INPUT("cachedInput", "输入中的缓存 token 数"),
    AUDIO_INPUT("audioInput", "输入中的音频 token 数"),
    REASONING_OUTPUT("reasoningOutput", "输出中的推理 token 数"),
    AUDIO_OUTPUT("audioOutput", "输出中的音频 token 数"),
    ACCEPTED_PREDICTION("acceptedPrediction", "接受的预测 token 数"),
    REJECTED_PREDICTION("rejectedPrediction", "拒绝的预测 token 数");

    /** 稳定序列化值，审计中不使用会与凭据脱敏规则冲突的字段名。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
