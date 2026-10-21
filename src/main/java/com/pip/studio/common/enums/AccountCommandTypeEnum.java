package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/** 只能由账号 Owner 冻结输入的受控动作，通用 HTTP 创建接口不能代建。 */
@Getter
@RequiredArgsConstructor
public enum AccountCommandTypeEnum {
    CONNECTION("account.connection", "账号连接检查或本地断开"),
    CREDENTIAL_REPLACE("account.credential.replace", "配置或更换账号秘密"),
    PARAMETERS_SAVE("account.parameters.save", "保存账号对接参数与受控秘密"),
    CREDENTIAL_MAINTENANCE("account.credential.maintain", "凭据存储维护");

    /** 持久化动作标识。 */
    private final String value;
    /** 动作中文说明。 */
    private final String desc;

    public static boolean isOwnerAction(String value) {
        return Arrays.stream(values()).anyMatch(type -> type.value.equals(value));
    }
}
