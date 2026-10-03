package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发布 Owner 动作类型；必须由发布计划确认服务创建，通用 Command 接口不能代建。 */
@Getter
@RequiredArgsConstructor
public enum PublishCommandTypeEnum {
    PLAN_EXECUTE("publish.plan.execute", "执行已确认的发布计划"),
    MANUAL_RECONCILE("publish.attempt.manual_reconcile", "人工核对未知发布结果"),
    LEGACY_JOB_RETIRE("publish.legacy.job.retire", "停用未开始的历史发送任务"),
    LEGACY_RECORD_RESOLVE("publish.legacy.record.resolve", "确认历史发布记录核对结论");

    /** 持久化动作标识。 */
    private final String value;
    /** 动作中文名称。 */
    private final String desc;

    /** 判断是否属于发布 Owner 动作。 */
    public static boolean isOwnerAction(String value) {
        return java.util.Arrays.stream(values()).anyMatch(type -> type.value.equals(value));
    }
}
