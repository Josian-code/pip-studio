package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台身份与已部署协议的绑定模式，不表示连接或发布已经获得授权。 */
@Getter
@RequiredArgsConstructor
public enum PlatformProtocolIdentityModeEnum {
    FIXED("fixed", "代码固定平台身份"),
    CONFIGURED("configured", "规则受控绑定协议");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 模式中文说明。 */
    private final String desc;
}
