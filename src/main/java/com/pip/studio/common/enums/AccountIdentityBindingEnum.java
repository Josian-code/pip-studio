package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台账号身份的证据级别，用户填报不能升级为平台验证。 */
@Getter
@RequiredArgsConstructor
public enum AccountIdentityBindingEnum {
    UNKNOWN("unknown", "身份未知"),
    USER_REPORTED("userReported", "用户填报"),
    PROVIDER_VERIFIED("providerVerified", "平台验证");

    /** 数据库和 HTTP 协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
