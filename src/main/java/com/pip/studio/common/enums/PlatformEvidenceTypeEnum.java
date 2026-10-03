package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 可人工登记的配置来源，不能冒充真实账号联调结果。 */
@Getter
@RequiredArgsConstructor
public enum PlatformEvidenceTypeEnum {
    OFFICIAL_DOCUMENT("officialDocument", "官方资料"),
    SOURCE_CODE("sourceCode", "现有代码");

    /** 接口和持久化值。 */
    @JsonValue private final String value;
    /** 中文证据类型。 */
    private final String desc;
}
