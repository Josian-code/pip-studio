package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 账号连接操作；本地断开不代表供应商已撤销授权。 */
@Getter
@RequiredArgsConstructor
public enum AccountConnectionOperationEnum {
    VERIFY("verify", "验证已保存凭据"),
    REFRESH("refresh", "重新核实连接"),
    DISCONNECT("disconnect", "断开 Pip Studio 连接");

    @JsonValue private final String value;
    private final String desc;
}
