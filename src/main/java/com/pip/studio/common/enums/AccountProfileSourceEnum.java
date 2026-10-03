package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 画像来源，旧数据不伪造新的用户确认事实。 */
@Getter
@RequiredArgsConstructor
public enum AccountProfileSourceEnum {
    LEGACY("legacy", "历史配置"),
    USER_CONFIRMED("userConfirmed", "用户保存");

    /** 数据库和 HTTP 协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
