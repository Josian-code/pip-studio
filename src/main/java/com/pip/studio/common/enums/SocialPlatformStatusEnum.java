package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发布平台目录状态，与是否已接通发布能力分开。 */
@Getter
@RequiredArgsConstructor
public enum SocialPlatformStatusEnum {
    ACTIVE("active", "正常"),
    DISABLED("disabled", "停用");

    /** 数据库与接口协议值。 */
    @JsonValue private final String value;
    /** 用户可见中文说明。 */
    private final String desc;
}
