package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 人工核对只能确认目标效果存在或不存在，不能表达平台已验证。 */
@Getter
@RequiredArgsConstructor
public enum PublishManualOutcomeEnum {
    EFFECT_CONFIRMED("effectConfirmed", "已人工确认平台存在目标效果"),
    NO_EFFECT_CONFIRMED("noEffectConfirmed", "已人工确认平台不存在目标效果");

    @JsonValue private final String value;
    private final String desc;
}
