package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 有效创作条件的来源，不允许客户端伪造平台硬约束。 */
@Getter
@RequiredArgsConstructor
public enum CreativeRequirementOriginEnum {
    USER("user", "本次明确要求"),
    ACCOUNT("account", "账号画像"),
    PLATFORM("platform", "平台建议"),
    DEFAULT("default", "中性默认"),
    COMBINED("combined", "合并来源");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;
}
