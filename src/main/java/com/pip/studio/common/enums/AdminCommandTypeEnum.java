package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 只能由管理 Owner 创建和确认的全局动作，不能通过租户 Command 入口伪造。 */
@Getter
@RequiredArgsConstructor
public enum AdminCommandTypeEnum {
    PERMISSION_CHANGE("admin.permission.change", "变更社交平台管理职责");

    /** 持久化动作类型。 */
    private final String value;
    /** 中文动作说明。 */
    private final String desc;

    /** 保留整个管理授权动作命名空间，未知动作同样不能从通用入口创建。 */
    public static boolean isOwnerAction(String value) {
        return value != null && value.startsWith("admin.permission.");
    }
}
