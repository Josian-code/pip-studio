package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 创作画布默认值的单位；比例必须在生成时解析为实际模型规格。 */
@Getter
@RequiredArgsConstructor
public enum AccountCanvasModeEnum {
    RATIO("ratio", "宽高比例"),
    PIXELS("pixels", "像素尺寸");

    /** 稳定接口值。 */
    @JsonValue private final String value;
    /** 中文单位说明。 */
    private final String desc;
}
