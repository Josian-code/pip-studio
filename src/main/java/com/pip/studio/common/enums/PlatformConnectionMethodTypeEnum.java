package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 账号参数表单的连接类别；声明类别不代表已经部署授权或检测协议。 */
@Getter
@RequiredArgsConstructor
public enum PlatformConnectionMethodTypeEnum {
    TOKEN("token", "令牌"),
    APP_CREDENTIALS("appCredentials", "应用凭据"),
    OAUTH("oauth", "平台授权"),
    QR_CODE("qrcode", "扫码授权"),
    LOCAL_SESSION("localSession", "本地登录"),
    NONE("none", "仅建档");

    @JsonValue private final String value;
    private final String desc;
}
