package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 授权维护明确动作审计，不从请求地址、表单内容或异常消息推断。 */
@Getter
@RequiredArgsConstructor
public enum AdminPermissionActionEnum {
    PREPARE("admin.permission.prepare", "准备授权变更", "prepare"),
    CONFIRM("admin.permission.confirm", "确认授权变更", "confirm"),
    CANCEL("admin.permission.cancel", "取消授权变更", "cancel");

    /** 稳定审计动作。 */
    private final String value;
    /** 中文说明。 */
    private final String desc;
    /** Owner 上的确切方法名。 */
    private final String methodName;
}
