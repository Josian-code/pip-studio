package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 账号受控任务类型及其确认归属，不按供应商复制执行体系。 */
@Getter
@RequiredArgsConstructor
public enum AccountJobTypeEnum {
    CONNECTION("account_connection", "账号连接检查", AccountCommandTypeEnum.CONNECTION);

    /** 持久化任务类型。 */
    private final String value;
    /** 任务中文名称。 */
    private final String desc;
    /** 允许驱动此任务的 Owner 意图类型。 */
    private final AccountCommandTypeEnum commandType;

    public static boolean isAccountJob(String value) {
        return CONNECTION.value.equals(value);
    }
}
