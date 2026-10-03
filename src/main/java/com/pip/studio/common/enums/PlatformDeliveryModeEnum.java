package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台交付通道，不代表公开发布结果。 */
@Getter
@RequiredArgsConstructor
public enum PlatformDeliveryModeEnum {
    SERVER_API("serverApi", "服务端接口"),
    CLIENT_HANDOFF("clientHandoff", "客户端接力"),
    EXPORT("export", "材料导出");

    /** 稳定通道代码。 */
    @JsonValue private final String value;
    /** 通道中文说明。 */
    private final String desc;
}
