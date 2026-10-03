package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 账号连接事实；已填写凭据和当前授权有效是不同状态。 */
@Getter
@RequiredArgsConstructor
public enum AccountAuthorizationStatusEnum {
    UNCONFIGURED("unconfigured", "未配置"),
    MISSING_SECRET("missing_secret", "缺少凭据"),
    CONFIGURED("configured", "已配置待验证"),
    CREDENTIAL_VERIFIED("credential_verified", "凭据已验证，接口权限待核实"),
    AUTHORIZED("authorized", "授权已验证"),
    EXPIRED("expired", "授权已过期"),
    REVOKED("revoked", "授权已撤销");

    /** 数据库存储及 HTTP 协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
