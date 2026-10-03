package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 人工核对证据来源；都属于人工证据，不冒充供应商回调或查询。 */
@Getter
@RequiredArgsConstructor
public enum PublishManualEvidenceSourceEnum {
    PLATFORM_CONSOLE("platformConsole", "平台管理后台核对"),
    PLATFORM_SUPPORT("platformSupport", "平台客服或工单核对"),
    OTHER_MANUAL("otherManual", "其他人工证据");

    @JsonValue private final String value;
    private final String desc;
}
